import React, { useEffect, useMemo, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, HelpCircle, Sparkles, User as UserIcon } from 'lucide-react';
import {
  CARROM_BASELINE_MAX_X,
  CARROM_BASELINE_MIN_X,
  CARROM_BOARD_SIZE,
  CARROM_COIN_RADIUS,
  CARROM_MAX_SHOT_SPEED,
  CARROM_POCKETS,
  CARROM_STRIKER_RADIUS,
  findNearestFreeStrikerX,
  getBaselineY,
  isStrikerSpotFree,
  raycastCarromAim,
  simulateCarromShot,
  type CarromCoin,
  type CarromCoinColor,
  type CarromSimResult,
} from '../../lib/carromPhysics';
import { playCarromHitFx, playCarromPocketFx } from '../../lib/gameAudio';
import { PlatoGameState } from '../../types';

interface CarromBoardProps {
  game: PlatoGameState;
  currentUid: string;
  onAction: (action: Record<string, unknown>) => void;
}

interface CarromGameData {
  coins?: CarromCoin[];
  preShotCoins?: CarromCoin[] | null;
  lastShot?: {
    seq: number;
    seat: number;
    strikerX: number;
    vx: number;
    vy: number;
  } | null;
  queenOwner?: number | null;
  queenPendingSeat?: number | null;
  pocketedCounts?: [number, number];
  strikerX?: number;
}

interface RenderedBody {
  id: string;
  color: CarromCoinColor;
  x: number;
  y: number;
  pocketed: boolean;
  sinkScale?: number;
}

const COMPASS_ANGLES = [0, 45, 90, 135, 180, 225, 270, 315];

// 4 corner diagonals matching the Classic Carrom reference layout
const DIAGONAL_ARROWS = [
  { x1: 294, y1: 294, x2: 158, y2: 158, cx: 292, cy: 292, pocketAngle: 225 },
  { x1: 706, y1: 294, x2: 842, y2: 158, cx: 708, cy: 292, pocketAngle: 315 },
  { x1: 294, y1: 706, x2: 158, y2: 842, cx: 292, cy: 708, pocketAngle: 135 },
  { x1: 706, y1: 706, x2: 842, y2: 842, cx: 708, cy: 708, pocketAngle: 45 },
];

// Twin intersection rings sitting symmetrically along the diagonals between adjacent baselines
const BASELINE_CORNER_RINGS = [
  { x: 207, y: 219 },
  { x: 219, y: 207 },
  { x: 781, y: 207 },
  { x: 793, y: 219 },
  { x: 207, y: 781 },
  { x: 219, y: 793 },
  { x: 781, y: 793 },
  { x: 793, y: 781 },
];

function CoinIcon({
  color,
  size = 'md',
}: {
  color: 'white' | 'black' | 'queen';
  size?: 'sm' | 'md';
}) {
  const dims = size === 'sm' ? 'w-3 h-3' : 'w-4 h-4';
  const inner = size === 'sm' ? 'w-1.5 h-1.5' : 'w-2 h-2';
  const bg =
    color === 'white'
      ? 'bg-gradient-to-br from-[#FFFDF8] to-[#CFBFAA] border-[#B2A18A]'
      : color === 'black'
        ? 'bg-gradient-to-br from-[#3C404A] to-[#0D0E12] border-[#5B606E]'
        : 'bg-gradient-to-br from-[#FF6B65] to-[#A61717] border-[#FF9B95]';
  return (
    <span
      className={`inline-flex items-center justify-center ${dims} rounded-full border ${bg} shadow-sm shrink-0`}
      aria-hidden="true"
    >
      <span className={`${inner} rounded-full border border-white/25`} />
    </span>
  );
}

export const CarromBoard: React.FC<CarromBoardProps> = ({
  game,
  currentUid,
  onAction,
}) => {
  const data = (game.data || {}) as CarromGameData;
  const serverCoins = data.coins || [];
  const mySeat = game.players.findIndex((p) => p.uid === currentUid);
  const viewerSeat = mySeat === 1 ? 1 : 0; // Seat 1 views board rotated 180deg so their baseline sits at bottom
  const flipped = viewerSeat === 1;
  const isMyTurn = game.status === 'playing' && mySeat === game.turnIndex;

  const [strikerX, setStrikerX] = useState<number>(data.strikerX ?? 500);
  const [animBodies, setAnimBodies] = useState<RenderedBody[] | null>(null);
  const [isAnimating, setIsAnimating] = useState(false);
  const [helpOpen, setHelpOpen] = useState(false);
  const [callout, setCallout] = useState<string | null>(null);
  const [dragAim, setDragAim] = useState<{
    dx: number;
    dy: number;
    power: number;
  } | null>(null);

  const svgRef = useRef<SVGSVGElement | null>(null);
  const draggingRef = useRef<'aim' | 'slide' | null>(null);
  const animTimerRef = useRef<number | null>(null);
  const lastSeqRef = useRef<number>(data.lastShot?.seq ?? 0);
  const localOptimisticSeqRef = useRef<number>(0);
  const lastEventRef = useRef<string>(game.lastEvent);

  // Sync striker baseline position when turn changes or server coins update
  useEffect(() => {
    if (isAnimating) return;
    const activeSeat = game.turnIndex;
    const preferred = typeof data.strikerX === 'number' ? data.strikerX : 500;
    setStrikerX(findNearestFreeStrikerX(serverCoins, preferred, activeSeat));
  }, [game.turnIndex, data.strikerX, serverCoins.length, isAnimating]);

  // Show brief shot callout for notable events (Queen, foul, multi-sink, win)
  useEffect(() => {
    if (!game.lastEvent || game.lastEvent === lastEventRef.current) return;
    lastEventRef.current = game.lastEvent;
    const msg = game.lastEvent;
    if (/queen|foul|pocketed|cleared|won/i.test(msg)) {
      setCallout(msg);
      const t = window.setTimeout(() => setCallout(null), 2400);
      return () => window.clearTimeout(t);
    }
  }, [game.lastEvent]);

  const playFrames = (sim: CarromSimResult, onDone?: () => void) => {
    if (animTimerRef.current) {
      cancelAnimationFrame(animTimerRef.current);
      animTimerRef.current = null;
    }
    if (!sim.frames.length) {
      onDone?.();
      return;
    }

    setIsAnimating(true);
    let idx = 0;
    let prevPocketed = sim.frames[0].filter((b) => b.pocketed).length;
    let lastHitAudioAt = 0;

    const tick = () => {
      if (idx >= sim.frames.length) {
        setAnimBodies(null);
        setIsAnimating(false);
        animTimerRef.current = null;
        onDone?.();
        return;
      }
      const frame = sim.frames[idx];
      const nowPocketed = frame.filter((b) => b.pocketed).length;
      if (nowPocketed > prevPocketed) {
        playCarromPocketFx();
        prevPocketed = nowPocketed;
      }

      const hitPower = sim.frameHits[idx] || 0;
      const nowMs = performance.now();
      if (hitPower > 0.08 && nowMs - lastHitAudioAt >= 42) {
        playCarromHitFx(hitPower);
        lastHitAudioAt = nowMs;
      }

      setAnimBodies(frame);
      idx += 1;
      animTimerRef.current = requestAnimationFrame(tick);
    };

    animTimerRef.current = requestAnimationFrame(tick);
  };

  // Play remote/bot shots when lastShot.seq advances
  useEffect(() => {
    const seq = data.lastShot?.seq ?? 0;
    if (seq > lastSeqRef.current) {
      lastSeqRef.current = seq;
      if (localOptimisticSeqRef.current > 0) {
        localOptimisticSeqRef.current -= 1;
        return;
      }
      if (data.lastShot && data.preShotCoins) {
        const sim = simulateCarromShot(
          data.preShotCoins,
          data.lastShot.seat,
          {
            strikerX: data.lastShot.strikerX,
            vx: data.lastShot.vx,
            vy: data.lastShot.vy,
          },
          true
        );
        playFrames(sim);
      }
    }
  }, [data.lastShot?.seq]);

  useEffect(() => {
    return () => {
      if (animTimerRef.current) cancelAnimationFrame(animTimerRef.current);
    };
  }, []);

  const toView = (x: number, y: number): { x: number; y: number } =>
    flipped ? { x: CARROM_BOARD_SIZE - x, y: CARROM_BOARD_SIZE - y } : { x, y };

  const toCanonical = (vx: number, vy: number): { x: number; y: number } =>
    flipped ? { x: CARROM_BOARD_SIZE - vx, y: CARROM_BOARD_SIZE - vy } : { x: vx, y: vy };

  const clientToCanonicalSvg = (clientX: number, clientY: number) => {
    const svg = svgRef.current;
    if (!svg) return null;
    const rect = svg.getBoundingClientRect();
    if (!rect.width || !rect.height) return null;
    const vx = ((clientX - rect.left) / rect.width) * CARROM_BOARD_SIZE;
    const vy = ((clientY - rect.top) / rect.height) * CARROM_BOARD_SIZE;
    return toCanonical(vx, vy);
  };

  const activeSeat = game.turnIndex;
  const activeBaselineY = getBaselineY(activeSeat);
  const spotFree = isStrikerSpotFree(serverCoins, strikerX, activeSeat);

  const visibleCoins: RenderedBody[] = useMemo(() => {
    if (animBodies) return animBodies;
    const list: RenderedBody[] = serverCoins.map((c) => ({
      id: c.id,
      color: c.color,
      x: c.x,
      y: c.y,
      pocketed: c.pocketed,
    }));
    if (game.status === 'playing') {
      list.push({
        id: 'striker',
        color: 'striker',
        x: strikerX,
        y: activeBaselineY,
        pocketed: false,
      });
    }
    return list;
  }, [animBodies, serverCoins, game.status, strikerX, activeBaselineY]);

  const handlePointerDown = (e: React.PointerEvent<SVGSVGElement>) => {
    if (!isMyTurn || isAnimating || game.status !== 'playing') return;
    const pt = clientToCanonicalSvg(e.clientX, e.clientY);
    if (!pt) return;

    const distToStriker = Math.hypot(pt.x - strikerX, pt.y - activeBaselineY);
    if (distToStriker <= CARROM_STRIKER_RADIUS * 3.2) {
      e.currentTarget.setPointerCapture(e.pointerId);
      draggingRef.current = 'aim';
      setDragAim({ dx: 0, dy: 0, power: 0 });
    } else if (Math.abs(pt.y - activeBaselineY) <= 64) {
      e.currentTarget.setPointerCapture(e.pointerId);
      draggingRef.current = 'slide';
      const nextX = findNearestFreeStrikerX(serverCoins, pt.x, activeSeat);
      setStrikerX(nextX);
    }
  };

  const handlePointerMove = (e: React.PointerEvent<SVGSVGElement>) => {
    if (!draggingRef.current) return;
    const pt = clientToCanonicalSvg(e.clientX, e.clientY);
    if (!pt) return;

    if (draggingRef.current === 'slide') {
      const clamped = Math.max(CARROM_BASELINE_MIN_X, Math.min(CARROM_BASELINE_MAX_X, pt.x));
      setStrikerX(clamped);
      return;
    }

    if (draggingRef.current === 'aim') {
      const rawDx = pt.x - strikerX;
      const rawDy = pt.y - activeBaselineY;
      const maxPull = 175;
      const dist = Math.hypot(rawDx, rawDy);
      const clampedDist = Math.min(maxPull, dist);
      const scale = dist > 0 ? clampedDist / dist : 0;
      setDragAim({
        dx: rawDx * scale,
        dy: rawDy * scale,
        power: clampedDist / maxPull,
      });
    }
  };

  const handlePointerUp = (e: React.PointerEvent<SVGSVGElement>) => {
    if (!draggingRef.current) return;
    const mode = draggingRef.current;
    draggingRef.current = null;
    try {
      e.currentTarget.releasePointerCapture(e.pointerId);
    } catch {
      // ignore if not captured
    }

    if (mode === 'slide') {
      setStrikerX((prev) => findNearestFreeStrikerX(serverCoins, prev, activeSeat));
      return;
    }

    if (mode === 'aim' && dragAim) {
      const pullDist = Math.hypot(dragAim.dx, dragAim.dy);
      setDragAim(null);
      if (pullDist < 16) return;

      const power = Math.min(1, pullDist / 175);
      const speed = 6.5 + power * (CARROM_MAX_SHOT_SPEED - 6.5);
      const ux = -dragAim.dx / pullDist;
      const uy = -dragAim.dy / pullDist;
      const vx = Number((ux * speed).toFixed(2));
      const vy = Number((uy * speed).toFixed(2));
      const shotX = findNearestFreeStrikerX(serverCoins, strikerX, activeSeat);

      playCarromHitFx(0.35 + power * 0.45);
      localOptimisticSeqRef.current += 1;
      const sim = simulateCarromShot(serverCoins, activeSeat, { strikerX: shotX, vx, vy }, true);
      playFrames(sim);
      onAction({
        kind: 'shoot',
        strikerX: shotX,
        vx,
        vy,
      });
    }
  };

  const counts = data.pocketedCounts || [0, 0];
  const topSeat = flipped ? 0 : 1;
  const bottomSeat = flipped ? 1 : 0;
  const topPlayer = game.players[topSeat];
  const bottomPlayer = game.players[bottomSeat];

  const renderPlayerHud = (seatIdx: number, player?: PlatoGameState['players'][number]) => {
    if (!player) return null;
    const coinColor: 'white' | 'black' = seatIdx === 0 ? 'white' : 'black';
    const score = counts[seatIdx] ?? 0;
    const hasQueen = data.queenOwner === seatIdx;
    const queenPending = data.queenPendingSeat === seatIdx;
    const active = game.status === 'playing' && game.turnIndex === seatIdx;

    return (
      <div
        className={`w-full max-w-[430px] px-3 py-1.5 rounded-2xl flex items-center justify-between gap-2 transition-colors ${
          active
            ? 'bg-white/12 border border-emerald-400/50 shadow-[0_0_20px_rgba(16,185,129,0.12)]'
            : 'bg-black/30 border border-white/10'
        }`}
      >
        <div className="flex items-center gap-2 min-w-0">
          <div className="relative shrink-0">
            {player.photoUrl ? (
              <img
                src={player.photoUrl}
                alt={player.displayName}
                referrerPolicy="no-referrer"
                className="w-8 h-8 rounded-full object-cover border border-white/25"
              />
            ) : (
              <div className="w-8 h-8 rounded-full bg-[#1C2833] border border-white/20 flex items-center justify-center text-zinc-300">
                <UserIcon className="w-4 h-4" />
              </div>
            )}
            {active && (
              <span className="absolute -bottom-0.5 -right-0.5 w-2.5 h-2.5 rounded-full bg-emerald-400 border-2 border-[#05242B]" />
            )}
          </div>
          <div className="min-w-0">
            <p className="text-xs font-bold text-white truncate flex items-center gap-1.5">
              <span className="truncate">
                {player.displayName}
                {player.uid === currentUid ? ' (You)' : ''}
              </span>
            </p>
            <div className="flex items-center gap-1.5 mt-0.5">
              <span className="text-[10px] text-teal-200/80">
                {queenPending ? 'Cover Queen now!' : coinColor === 'white' ? 'White' : 'Black'}
              </span>
              {/* Compact mini progress dots for pocketed coins */}
              <div className="hidden sm:flex items-center gap-0.5" aria-hidden="true">
                {Array.from({ length: 9 }).map((_, idx) => (
                  <span
                    key={idx}
                    className={`w-1.5 h-1.5 rounded-full ${
                      idx < score
                        ? coinColor === 'white'
                          ? 'bg-[#F5EDE0]'
                          : 'bg-zinc-400'
                        : 'bg-white/15'
                    }`}
                  />
                ))}
              </div>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-1.5 shrink-0 font-mono-tabular">
          <span className="text-sm font-bold text-white">{score}/9</span>
          <CoinIcon color={coinColor} />
          {hasQueen && <CoinIcon color="queen" />}
        </div>
      </div>
    );
  };

  // Raycast aim geometry in view coordinates
  const aimGuide = useMemo(() => {
    if (!dragAim) return null;
    const pullDist = Math.hypot(dragAim.dx, dragAim.dy);
    const start = toView(strikerX, activeBaselineY);
    const pullViewX = start.x + (flipped ? -dragAim.dx : dragAim.dx);
    const pullViewY = start.y + (flipped ? -dragAim.dy : dragAim.dy);

    if (pullDist < 16) {
      return {
        isCancelZone: true,
        startX: start.x,
        startY: start.y,
        pullX: pullViewX,
        pullY: pullViewY,
        powerPct: 0,
      };
    }

    const ux = -dragAim.dx / pullDist;
    const uy = -dragAim.dy / pullDist;
    const ray = raycastCarromAim(serverCoins, strikerX, activeSeat, ux, uy);
    const dirView = flipped ? { x: -ux, y: -uy } : { x: ux, y: uy };
    const fallbackLen = 180 + dragAim.power * 260;
    const ghostView = ray
      ? toView(ray.ghostX, ray.ghostY)
      : { x: start.x + dirView.x * fallbackLen, y: start.y + dirView.y * fallbackLen };

    let targetEndView: { x1: number; y1: number; x2: number; y2: number } | null = null;
    let strikerDeflectView: { x1: number; y1: number; x2: number; y2: number } | null = null;
    let wallBounceView: { x1: number; y1: number; x2: number; y2: number } | null = null;

    if (ray?.hitType === 'coin' && ray.targetCoin && ray.targetDir) {
      const tcStart = toView(ray.targetCoin.x, ray.targetCoin.y);
      const tDirView = flipped
        ? { x: -ray.targetDir.ux, y: -ray.targetDir.uy }
        : { x: ray.targetDir.ux, y: ray.targetDir.uy };
      const tLen = 65 + dragAim.power * 90;
      targetEndView = {
        x1: tcStart.x,
        y1: tcStart.y,
        x2: tcStart.x + tDirView.x * tLen,
        y2: tcStart.y + tDirView.y * tLen,
      };
      if (ray.strikerDeflectDir) {
        const sDirView = flipped
          ? { x: -ray.strikerDeflectDir.ux, y: -ray.strikerDeflectDir.uy }
          : { x: ray.strikerDeflectDir.ux, y: ray.strikerDeflectDir.uy };
        strikerDeflectView = {
          x1: ghostView.x,
          y1: ghostView.y,
          x2: ghostView.x + sDirView.x * 58,
          y2: ghostView.y + sDirView.y * 58,
        };
      }
    } else if (ray?.hitType === 'wall' && ray.wallBounceDir) {
      const wDirView = flipped
        ? { x: -ray.wallBounceDir.ux, y: -ray.wallBounceDir.uy }
        : { x: ray.wallBounceDir.ux, y: ray.wallBounceDir.uy };
      wallBounceView = {
        x1: ghostView.x,
        y1: ghostView.y,
        x2: ghostView.x + wDirView.x * 78,
        y2: ghostView.y + wDirView.y * 78,
      };
    }

    return {
      isCancelZone: false,
      startX: start.x,
      startY: start.y,
      ghostX: ghostView.x,
      ghostY: ghostView.y,
      hitType: ray?.hitType ?? 'wall',
      targetEndView,
      strikerDeflectView,
      wallBounceView,
      pullX: pullViewX,
      pullY: pullViewY,
      powerPct: Math.round(dragAim.power * 100),
    };
  }, [dragAim, strikerX, activeBaselineY, flipped, serverCoins, activeSeat]);

  const sliderValue = flipped ? CARROM_BOARD_SIZE - strikerX : strikerX;

  const nudgeStriker = (deltaView: number) => {
    if (!isMyTurn || isAnimating) return;
    const nextView = Math.max(
      CARROM_BASELINE_MIN_X,
      Math.min(CARROM_BASELINE_MAX_X, sliderValue + deltaView)
    );
    const canonical = flipped ? CARROM_BOARD_SIZE - nextView : nextView;
    setStrikerX(findNearestFreeStrikerX(serverCoins, canonical, activeSeat));
  };

  return (
    <div
      className="w-full rounded-2xl p-2.5 sm:p-3.5 flex flex-col items-center gap-2 relative overflow-hidden"
      style={{
        background:
          'radial-gradient(circle at 50% 44%, #0B6A76 0%, #052932 58%, #021319 100%)',
      }}
    >
      {/* Top Player HUD + Rules button */}
      <div className="w-full max-w-[430px] flex items-center gap-2">
        <div className="flex-1 min-w-0">{renderPlayerHud(topSeat, topPlayer)}</div>
        <button
          type="button"
          onClick={() => setHelpOpen((v) => !v)}
          aria-label="Carrom rules"
          title="Carrom rules"
          className="w-10 h-10 rounded-full bg-black/35 hover:bg-black/50 border border-white/15 text-teal-100 flex items-center justify-center shrink-0 cursor-pointer"
        >
          <HelpCircle className="w-4 h-4" />
        </button>
      </div>

      {helpOpen && (
        <div className="w-full max-w-[430px] rounded-2xl bg-[#041E25]/95 border border-teal-300/25 p-3 text-xs text-teal-50 space-y-1 shadow-xl">
          <p className="font-display font-bold text-white flex items-center gap-1.5">
            <Sparkles className="w-3.5 h-3.5 text-amber-300" />
            <span>Classic Carrom Rules</span>
          </p>
          <p className="text-teal-100/85">
            • Slide your striker along the bottom baseline, then pull back from the striker to line up the aim guide and release.
          </p>
          <p className="text-teal-100/85">
            • Sink all 9 of your coins first. Pocketing your coin grants a bonus turn.
          </p>
          <p className="text-teal-100/85">
            • Red Queen: pocket the Queen and sink one of your coins on the same or immediate next shot to claim it.
          </p>
          <p className="text-teal-100/85">
            • Foul: pocketing the striker returns 1 of your pocketed coins to the center.
          </p>
        </div>
      )}

      {/* Brief non-blocking shot callout */}
      {callout && (
        <div className="pointer-events-none absolute top-14 left-1/2 -translate-x-1/2 z-20 px-3.5 py-1.5 rounded-full bg-[#041D24]/95 border border-amber-300/45 text-[11px] font-bold text-amber-100 shadow-lg whitespace-nowrap max-w-[92%] truncate">
          {callout}
        </div>
      )}

      {/* Carrom Wooden Board */}
      <div className="w-full max-w-[min(400px,49dvh)] sm:max-w-[min(430px,53dvh)] aspect-square select-none relative">
        <svg
          ref={svgRef}
          viewBox="0 0 1000 1000"
          onPointerDown={handlePointerDown}
          onPointerMove={handlePointerMove}
          onPointerUp={handlePointerUp}
          onPointerCancel={handlePointerUp}
          className="w-full h-full touch-none drop-shadow-[0_22px_40px_rgba(0,0,0,0.72)]"
        >
          <defs>
            {/* Dark Mahogany / Walnut Outer Rails */}
            <linearGradient id="walnutFrame" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0%" stopColor="#6D3C1E" />
              <stop offset="45%" stopColor="#432210" />
              <stop offset="100%" stopColor="#231006" />
            </linearGradient>

            {/* Brushed Copper Corner Caps */}
            <linearGradient id="copperCorner" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0%" stopColor="#F5CA9F" />
              <stop offset="32%" stopColor="#DE9764" />
              <stop offset="72%" stopColor="#BA6C3C" />
              <stop offset="100%" stopColor="#753C1B" />
            </linearGradient>

            {/* Warm Honey Birch Playing Bed */}
            <radialGradient id="birchSurface" cx="50%" cy="48%" r="68%">
              <stop offset="0%" stopColor="#EBC69B" />
              <stop offset="58%" stopColor="#DDB07E" />
              <stop offset="100%" stopColor="#C99660" />
            </radialGradient>

            {/* Subtle Organic Wood Grain Texture */}
            <filter id="birchGrain" x="0%" y="0%" width="100%" height="100%">
              <feTurbulence
                type="fractalNoise"
                baseFrequency="0.014 0.14"
                numOctaves="3"
                seed="7"
                result="noise"
              />
              <feColorMatrix
                type="matrix"
                values="0 0 0 0 0.42  0 0 0 0 0.24  0 0 0 0 0.10  0 0 0 0.085 0"
                in="noise"
              />
            </filter>

            {/* Inner Cushion Ambient Occlusion Shadows */}
            <linearGradient id="innerShadowTop" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#231006" stopOpacity="0.46" />
              <stop offset="100%" stopColor="#231006" stopOpacity="0" />
            </linearGradient>
            <linearGradient id="innerShadowBottom" x1="0" y1="1" x2="0" y2="0">
              <stop offset="0%" stopColor="#231006" stopOpacity="0.46" />
              <stop offset="100%" stopColor="#231006" stopOpacity="0" />
            </linearGradient>
            <linearGradient id="innerShadowLeft" x1="0" y1="0" x2="1" y2="0">
              <stop offset="0%" stopColor="#231006" stopOpacity="0.46" />
              <stop offset="100%" stopColor="#231006" stopOpacity="0" />
            </linearGradient>
            <linearGradient id="innerShadowRight" x1="1" y1="0" x2="0" y2="0">
              <stop offset="0%" stopColor="#231006" stopOpacity="0.46" />
              <stop offset="100%" stopColor="#231006" stopOpacity="0" />
            </linearGradient>

            {/* Woven Pocket Mesh */}
            <pattern id="pocketNet" width="11" height="11" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
              <path d="M 0 0 L 0 11 M 0 0 L 11 0" stroke="#4D3728" strokeWidth="1.35" opacity="0.62" />
            </pattern>

            {/* Realistic Coin & Striker Gradients */}
            <radialGradient id="whiteCoinGrad" cx="34%" cy="30%" r="70%">
              <stop offset="0%" stopColor="#FFFFFF" />
              <stop offset="55%" stopColor="#F4EBD9" />
              <stop offset="88%" stopColor="#D6C4AA" />
              <stop offset="100%" stopColor="#B8A283" />
            </radialGradient>
            <radialGradient id="blackCoinGrad" cx="34%" cy="30%" r="70%">
              <stop offset="0%" stopColor="#585E6B" />
              <stop offset="38%" stopColor="#252830" />
              <stop offset="80%" stopColor="#101216" />
              <stop offset="100%" stopColor="#060709" />
            </radialGradient>
            <radialGradient id="queenCoinGrad" cx="34%" cy="30%" r="70%">
              <stop offset="0%" stopColor="#FF8982" />
              <stop offset="48%" stopColor="#DC3434" />
              <stop offset="88%" stopColor="#9A1414" />
              <stop offset="100%" stopColor="#6D0A0A" />
            </radialGradient>
            <radialGradient id="strikerGrad" cx="34%" cy="30%" r="70%">
              <stop offset="0%" stopColor="#FFFDF7" />
              <stop offset="58%" stopColor="#F3E6CA" />
              <stop offset="90%" stopColor="#D4AD6E" />
              <stop offset="100%" stopColor="#A97D3E" />
            </radialGradient>

            <clipPath id="playBedClip">
              <rect x="78" y="78" width="844" height="844" rx="40" />
            </clipPath>
          </defs>

          {/* Outer Walnut Wooden Frame */}
          <rect
            x="6"
            y="6"
            width="988"
            height="988"
            rx="94"
            fill="url(#walnutFrame)"
            stroke="#7C4A2B"
            strokeWidth="4"
          />
          {/* Subtle Inner Bevel Rim Highlight on Walnut Frame */}
          <rect
            x="16"
            y="16"
            width="968"
            height="968"
            rx="84"
            fill="none"
            stroke="#9C6440"
            strokeWidth="1.8"
            opacity="0.35"
          />

          {/* Four Brushed Copper Corner Bumpers */}
          <g>
            <path
              d="M 10 156 L 10 92 Q 10 10 92 10 L 156 10 L 156 76 L 116 76 Q 76 76 76 116 L 76 156 Z"
              fill="url(#copperCorner)"
              stroke="#683518"
              strokeWidth="2"
            />
            <path
              d="M 844 10 L 908 10 Q 990 10 990 92 L 990 156 L 924 156 L 924 116 Q 924 76 884 76 L 844 76 Z"
              fill="url(#copperCorner)"
              stroke="#683518"
              strokeWidth="2"
            />
            <path
              d="M 10 844 L 10 908 Q 10 990 92 990 L 156 990 L 156 924 L 116 924 Q 76 924 76 884 L 76 844 Z"
              fill="url(#copperCorner)"
              stroke="#683518"
              strokeWidth="2"
            />
            <path
              d="M 844 990 L 908 990 Q 990 990 990 908 L 990 844 L 924 844 L 924 884 Q 924 924 884 924 L 844 924 Z"
              fill="url(#copperCorner)"
              stroke="#683518"
              strokeWidth="2"
            />
          </g>

          {/* Recessed Wooden Playing Surface */}
          <rect x="72" y="72" width="856" height="856" rx="46" fill="#231007" />
          <g clipPath="url(#playBedClip)">
            <rect x="78" y="78" width="844" height="844" fill="url(#birchSurface)" />
            <rect x="78" y="78" width="844" height="844" filter="url(#birchGrain)" />

            {/* Soft Wood Grain Curves */}
            <g opacity="0.1" stroke="#6B3D1B" strokeWidth="1.6" fill="none">
              <path d="M 78 165 Q 500 148 922 172" />
              <path d="M 78 285 Q 480 302 922 280" />
              <path d="M 78 425 Q 520 408 922 432" />
              <path d="M 78 575 Q 480 592 922 570" />
              <path d="M 78 715 Q 520 698 922 720" />
              <path d="M 78 835 Q 500 852 922 830" />
            </g>

            {/* Recessed Inner Rail Shadows */}
            <rect x="78" y="78" width="844" height="22" fill="url(#innerShadowTop)" />
            <rect x="78" y="900" width="844" height="22" fill="url(#innerShadowBottom)" />
            <rect x="78" y="78" width="22" height="844" fill="url(#innerShadowLeft)" />
            <rect x="900" y="78" width="22" height="844" fill="url(#innerShadowRight)" />
          </g>
          <rect
            x="78"
            y="78"
            width="844"
            height="844"
            rx="40"
            fill="none"
            stroke="#59331B"
            strokeWidth="3.5"
          />

          {/* 4 Corner Pockets */}
          {CARROM_POCKETS.map((p, idx) => (
            <g key={idx}>
              <circle cx={p.x} cy={p.y} r="41" fill="#170B05" />
              <circle cx={p.x} cy={p.y} r="36.5" fill="#070709" />
              <circle cx={p.x} cy={p.y} r="35.5" fill="url(#pocketNet)" />
              <circle
                cx={p.x}
                cy={p.y}
                r="36.5"
                fill="none"
                stroke="#5C361D"
                strokeWidth="2.5"
              />
            </g>
          ))}

          {/* Classic Carrom Center 8-Point Compass Star Rosette */}
          <g transform="translate(500, 500)">
            <circle r="103" fill="none" stroke="#644127" strokeWidth="2.6" />
            <circle r="88" fill="none" stroke="#644127" strokeWidth="1.7" />
            <circle r="25" fill="none" stroke="#644127" strokeWidth="2" />
            {COMPASS_ANGLES.map((deg, idx) => {
              const isCardinal = idx % 2 === 0;
              const outerR = isCardinal ? 103 : 85;
              return (
                <g key={deg} transform={`rotate(${deg})`}>
                  <polygon
                    points={`0,-${outerR} 14,-23 0,0`}
                    fill="#CB523A"
                    stroke="#644127"
                    strokeWidth="1.6"
                  />
                  <polygon
                    points={`0,-${outerR} -14,-23 0,0`}
                    fill="#E8C59B"
                    stroke="#644127"
                    strokeWidth="1.6"
                  />
                </g>
              );
            })}
            <circle r="21" fill="#D55740" stroke="#644127" strokeWidth="2.2" />
            <circle r="15" fill="none" stroke="#EAB89F" strokeWidth="1" opacity="0.5" />
          </g>

          {/* 4 Diagonal Foul Lines with Sharp Pocket Arrowheads & Curved Return Hook Arcs */}
          {DIAGONAL_ARROWS.map((d, i) => (
            <g key={i} stroke="#644127" strokeWidth="2" fill="none">
              <line x1={d.x1} y1={d.y1} x2={d.x2} y2={d.y2} />
              {/* Arrowhead pointing toward pocket */}
              <g transform={`translate(${d.x2}, ${d.y2}) rotate(${d.pocketAngle})`}>
                <path
                  d="M -13 -6.5 L 0 0 L -13 6.5"
                  strokeWidth="2.2"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </g>
              {/* Curved 275-deg C-hook arc around inner end */}
              <g transform={`translate(${d.cx}, ${d.cy}) rotate(${d.pocketAngle})`}>
                <path
                  d="M -19.8 19.8 A 28 28 0 1 1 19.8 19.8"
                  strokeWidth="2"
                  strokeLinecap="round"
                />
                {/* Tiny barb arrowhead at hook tip */}
                <path
                  d="M 13 21.5 L 20.5 19.5 L 18 12"
                  strokeWidth="1.8"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </g>
            </g>
          ))}

          {/* Twin Decorative Corner Rings where Baselines Intersect */}
          {BASELINE_CORNER_RINGS.map((ring, idx) => (
            <circle
              key={idx}
              cx={ring.x}
              cy={ring.y}
              r="7.2"
              fill="none"
              stroke="#644127"
              strokeWidth="1.7"
            />
          ))}

          {/* 4 Baseline Shooting Tracks */}
          {[
            { x1: 236, y1: 810, x2: 764, y2: 810, horiz: true, outerSign: 1 },
            { x1: 236, y1: 190, x2: 764, y2: 190, horiz: true, outerSign: -1 },
            { x1: 190, y1: 236, x2: 190, y2: 764, horiz: false, outerSign: -1 },
            { x1: 810, y1: 236, x2: 810, y2: 764, horiz: false, outerSign: 1 },
          ].map((b, i) => (
            <g key={i}>
              {b.horiz ? (
                <>
                  <line
                    x1={b.x1}
                    y1={b.y1 + b.outerSign * 18}
                    x2={b.x2}
                    y2={b.y2 + b.outerSign * 18}
                    stroke="#644127"
                    strokeWidth="2.8"
                  />
                  <line
                    x1={b.x1}
                    y1={b.y1 - b.outerSign * 18}
                    x2={b.x2}
                    y2={b.y2 - b.outerSign * 18}
                    stroke="#644127"
                    strokeWidth="1.5"
                  />
                </>
              ) : (
                <>
                  <line
                    x1={b.x1 + b.outerSign * 18}
                    y1={b.y1}
                    x2={b.x2 + b.outerSign * 18}
                    y2={b.y2}
                    stroke="#644127"
                    strokeWidth="2.8"
                  />
                  <line
                    x1={b.x1 - b.outerSign * 18}
                    y1={b.y1}
                    x2={b.x2 - b.outerSign * 18}
                    y2={b.y2}
                    stroke="#644127"
                    strokeWidth="1.5"
                  />
                </>
              )}
              <circle cx={b.x1} cy={b.y1} r="22" fill="#E07C53" stroke="#644127" strokeWidth="2.2" />
              <circle cx={b.x1} cy={b.y1} r="15.5" fill="none" stroke="#644127" strokeWidth="1.2" />
              <circle cx={b.x2} cy={b.y2} r="22" fill="#E07C53" stroke="#644127" strokeWidth="2.2" />
              <circle cx={b.x2} cy={b.y2} r="15.5" fill="none" stroke="#644127" strokeWidth="1.2" />
            </g>
          ))}

          {/* Aiming Raycast Guide & Power Indicator Overlay */}
          {aimGuide && (
            <g pointerEvents="none">
              {aimGuide.isCancelZone ? (
                <>
                  <circle
                    cx={aimGuide.startX}
                    cy={aimGuide.startY}
                    r={CARROM_STRIKER_RADIUS + 14}
                    fill="none"
                    stroke="#FFFFFF"
                    strokeWidth="2.5"
                    strokeDasharray="6 6"
                    opacity="0.55"
                  />
                </>
              ) : (
                <>
                  {/* Power Ring around Striker */}
                  <circle
                    cx={aimGuide.startX}
                    cy={aimGuide.startY}
                    r={CARROM_STRIKER_RADIUS + 14 + (dragAim?.power || 0) * 44}
                    fill="none"
                    stroke={
                      (dragAim?.power || 0) > 0.78
                        ? '#EF4444'
                        : (dragAim?.power || 0) > 0.45
                          ? '#F59E0B'
                          : '#10B981'
                    }
                    strokeWidth="3.5"
                    strokeDasharray="10 6"
                    opacity="0.9"
                  />

                  {/* Raycast Trajectory to First Impact */}
                  <line
                    x1={aimGuide.startX}
                    y1={aimGuide.startY}
                    x2={aimGuide.ghostX}
                    y2={aimGuide.ghostY}
                    stroke="#FFFFFF"
                    strokeWidth="3.5"
                    strokeLinecap="round"
                    strokeDasharray="7 8"
                    opacity="0.94"
                  />

                  {/* Ghost Striker Circle at Exact Contact Point */}
                  <circle
                    cx={aimGuide.ghostX}
                    cy={aimGuide.ghostY}
                    r={CARROM_STRIKER_RADIUS}
                    fill="rgba(255,255,255,0.14)"
                    stroke="#FFFFFF"
                    strokeWidth="2.5"
                    strokeDasharray="6 5"
                    opacity="0.88"
                  />

                  {/* Predicted Target Coin Deflection Path */}
                  {aimGuide.targetEndView && (
                    <line
                      x1={aimGuide.targetEndView.x1}
                      y1={aimGuide.targetEndView.y1}
                      x2={aimGuide.targetEndView.x2}
                      y2={aimGuide.targetEndView.y2}
                      stroke="#34D399"
                      strokeWidth="4.2"
                      strokeLinecap="round"
                      opacity="0.95"
                    />
                  )}

                  {/* Predicted Striker Follow-through */}
                  {aimGuide.strikerDeflectView && (
                    <line
                      x1={aimGuide.strikerDeflectView.x1}
                      y1={aimGuide.strikerDeflectView.y1}
                      x2={aimGuide.strikerDeflectView.x2}
                      y2={aimGuide.strikerDeflectView.y2}
                      stroke="#FDE68A"
                      strokeWidth="2.4"
                      strokeDasharray="4 6"
                      strokeLinecap="round"
                      opacity="0.72"
                    />
                  )}

                  {/* Predicted Cushion Rebound Tick */}
                  {aimGuide.wallBounceView && (
                    <line
                      x1={aimGuide.wallBounceView.x1}
                      y1={aimGuide.wallBounceView.y1}
                      x2={aimGuide.wallBounceView.x2}
                      y2={aimGuide.wallBounceView.y2}
                      stroke="#FFFFFF"
                      strokeWidth="2.5"
                      strokeDasharray="4 7"
                      strokeLinecap="round"
                      opacity="0.65"
                    />
                  )}

                  {/* Pull-back Tension Handle */}
                  <line
                    x1={aimGuide.startX}
                    y1={aimGuide.startY}
                    x2={aimGuide.pullX}
                    y2={aimGuide.pullY}
                    stroke="#F59E0B"
                    strokeWidth="3.2"
                    opacity="0.88"
                  />
                  <circle cx={aimGuide.pullX} cy={aimGuide.pullY} r="10" fill="#F59E0B" opacity="0.96" />
                </>
              )}
            </g>
          )}

          {/* Coins & Striker (including sinking drop animations) */}
          {visibleCoins.map((b) => {
            const sinkScale = b.sinkScale ?? 1;
            if (b.pocketed && (!b.sinkScale || b.sinkScale <= 0)) return null;
            const pos = toView(b.x, b.y);
            const isStriker = b.color === 'striker';
            const r = isStriker ? CARROM_STRIKER_RADIUS : CARROM_COIN_RADIUS;
            const fillUrl =
              b.color === 'white'
                ? 'url(#whiteCoinGrad)'
                : b.color === 'black'
                  ? 'url(#blackCoinGrad)'
                  : b.color === 'queen'
                    ? 'url(#queenCoinGrad)'
                    : 'url(#strikerGrad)';
            const ringStroke =
              b.color === 'white'
                ? '#AE997D'
                : b.color === 'black'
                  ? '#5B6170'
                  : b.color === 'queen'
                    ? '#FFA199'
                    : '#9D692B';

            return (
              <g
                key={b.id}
                transform={`translate(${pos.x}, ${pos.y}) scale(${sinkScale})`}
                opacity={b.pocketed ? sinkScale : 1}
              >
                {/* Drop shadow */}
                {!b.pocketed && <circle cx="2" cy="4.5" r={r} fill="rgba(0,0,0,0.36)" />}
                {/* Ready / blocked halo when it's your turn */}
                {isStriker && isMyTurn && !isAnimating && (
                  <circle
                    r={r + 6.5}
                    fill="none"
                    stroke={spotFree ? '#34D399' : '#FB7185'}
                    strokeWidth="3.2"
                    opacity="0.88"
                  />
                )}
                {/* Coin body */}
                <circle r={r} fill={fillUrl} stroke={ringStroke} strokeWidth="2.1" />
                {/* Concentric lathe grooves */}
                <circle r={r * 0.72} fill="none" stroke={ringStroke} strokeWidth="1.2" opacity="0.72" />
                <circle r={r * 0.4} fill="none" stroke={ringStroke} strokeWidth="1.2" opacity="0.68" />
                {/* Top-left subtle specular crescent */}
                <path
                  d={`M ${-r * 0.58} ${-r * 0.28} A ${r * 0.68} ${r * 0.68} 0 0 1 ${r * 0.15} ${-r * 0.65}`}
                  fill="none"
                  stroke="#FFFFFF"
                  strokeWidth="1.8"
                  strokeLinecap="round"
                  opacity={b.color === 'black' ? 0.28 : 0.45}
                />
                {isStriker && (
                  <>
                    <polygon
                      points="0,-10 2.5,-2.5 10,0 2.5,2.5 0,10 -2.5,2.5 -10,0 -2.5,-2.5"
                      fill="#C94B38"
                      opacity="0.92"
                    />
                    <circle r={r * 0.14} fill="#8C2214" />
                  </>
                )}
              </g>
            );
          })}
        </svg>
      </div>

      {/* Baseline Striker Position Slider & Precision Nudge */}
      <div className="w-full max-w-[430px] px-2.5 py-1.5 rounded-2xl bg-black/35 border border-white/10 flex items-center gap-2">
        <button
          type="button"
          onClick={() => nudgeStriker(-22)}
          disabled={!isMyTurn || isAnimating}
          aria-label="Nudge striker left"
          className="w-9 h-9 rounded-xl bg-white/10 hover:bg-white/18 disabled:opacity-35 text-white flex items-center justify-center shrink-0 cursor-pointer"
        >
          <ChevronLeft className="w-4 h-4" />
        </button>

        <div className="flex-1 flex flex-col gap-0.5 min-w-0">
          <div className="flex items-center justify-between text-[10px] font-semibold px-0.5">
            <span className="text-teal-100/85 truncate">
              {isAnimating
                ? 'Shot in play...'
                : isMyTurn
                  ? aimGuide
                    ? aimGuide.isCancelZone
                      ? 'Pull further or release to cancel'
                      : `Power ${aimGuide.powerPct}% · Release to shoot`
                    : 'Slide striker · Pull back to aim'
                  : 'Waiting for opponent...'}
            </span>
          </div>
          <input
            type="range"
            min={CARROM_BASELINE_MIN_X}
            max={CARROM_BASELINE_MAX_X}
            step={2}
            disabled={!isMyTurn || isAnimating}
            value={sliderValue}
            onChange={(e) => {
              const val = Number(e.target.value);
              const canonicalX = flipped ? CARROM_BOARD_SIZE - val : val;
              setStrikerX(canonicalX);
            }}
            aria-label="Position striker along baseline"
            className="w-full accent-amber-400 cursor-pointer disabled:opacity-45"
          />
        </div>

        <button
          type="button"
          onClick={() => nudgeStriker(22)}
          disabled={!isMyTurn || isAnimating}
          aria-label="Nudge striker right"
          className="w-9 h-9 rounded-xl bg-white/10 hover:bg-white/18 disabled:opacity-35 text-white flex items-center justify-center shrink-0 cursor-pointer"
        >
          <ChevronRight className="w-4 h-4" />
        </button>
      </div>

      {/* Bottom Player HUD */}
      {renderPlayerHud(bottomSeat, bottomPlayer)}
    </div>
  );
};
