export type CarromCoinColor = 'white' | 'black' | 'queen' | 'striker';

export interface CarromCoin {
  id: string;
  color: 'white' | 'black' | 'queen';
  x: number;
  y: number;
  pocketed: boolean;
}

export interface CarromShotInput {
  strikerX: number;
  vx: number;
  vy: number;
}

export interface CarromFrameBody {
  id: string;
  color: CarromCoinColor;
  x: number;
  y: number;
  vx: number;
  vy: number;
  radius: number;
  mass: number;
  pocketed: boolean;
  pocketTargetX?: number;
  pocketTargetY?: number;
  sinkFramesLeft?: number;
}

export interface CarromFrameSnapshotBody {
  id: string;
  color: CarromCoinColor;
  x: number;
  y: number;
  pocketed: boolean;
  sinkScale?: number;
}

export interface CarromSimResult {
  coins: CarromCoin[];
  pocketedThisShot: Array<{ id: string; color: 'white' | 'black' | 'queen' }>;
  strikerPocketed: boolean;
  hitCount: number;
  frames: CarromFrameSnapshotBody[][];
  frameHits: number[];
}

export interface CarromAimRaycast {
  ghostX: number;
  ghostY: number;
  hitType: 'coin' | 'wall' | 'pocket';
  targetCoin?: { id: string; color: 'white' | 'black' | 'queen'; x: number; y: number };
  targetDir?: { ux: number; uy: number };
  strikerDeflectDir?: { ux: number; uy: number };
  wallBounceDir?: { ux: number; uy: number };
}

export const CARROM_BOARD_SIZE = 1000;
export const CARROM_PLAY_MIN = 78;
export const CARROM_PLAY_MAX = 922;
export const CARROM_COIN_RADIUS = 20;
export const CARROM_STRIKER_RADIUS = 27;
export const CARROM_POCKET_RADIUS = 36;
export const CARROM_BASELINE_MIN_X = 236;
export const CARROM_BASELINE_MAX_X = 764;
export const CARROM_SEAT0_Y = 810; // White (bottom)
export const CARROM_SEAT1_Y = 190; // Black (top)
export const CARROM_MAX_SHOT_SPEED = 39;

export const CARROM_POCKETS: ReadonlyArray<{ x: number; y: number }> = [
  { x: 112, y: 112 },
  { x: 888, y: 112 },
  { x: 112, y: 888 },
  { x: 888, y: 888 },
];

export function createInitialCarromCoins(): CarromCoin[] {
  const cx = 500;
  const cy = 500;
  const gap = CARROM_COIN_RADIUS * 2 + 1.4; // ~41.4
  const coins: CarromCoin[] = [
    { id: 'q_0', color: 'queen', x: cx, y: cy, pocketed: false },
  ];

  let wIdx = 0;
  let bIdx = 0;

  // Inner ring: 6 coins alternating white & black
  for (let i = 0; i < 6; i++) {
    const angle = (i * Math.PI) / 3 - Math.PI / 2;
    const isWhite = i % 2 === 0;
    const id = isWhite ? `w_${wIdx++}` : `b_${bIdx++}`;
    coins.push({
      id,
      color: isWhite ? 'white' : 'black',
      x: Number((cx + Math.cos(angle) * gap).toFixed(2)),
      y: Number((cy + Math.sin(angle) * gap).toFixed(2)),
      pocketed: false,
    });
  }

  // Outer ring: 12 coins (6 corners at 2*gap, 6 midpoints at sqrt(3)*gap)
  // Forms classic Y-shaped white symmetry with 9 white & 9 black total
  for (let i = 0; i < 12; i++) {
    const angle = (i * Math.PI) / 6 - Math.PI / 2;
    const isCorner = i % 2 === 0;
    const dist = isCorner ? gap * 2 : gap * Math.sqrt(3);
    const color: 'white' | 'black' =
      (isCorner && i % 4 === 0) || (!isCorner && (i - 1) % 4 === 0) ? 'white' : 'black';
    const id = color === 'white' ? `w_${wIdx++}` : `b_${bIdx++}`;
    coins.push({
      id,
      color,
      x: Number((cx + Math.cos(angle) * dist).toFixed(2)),
      y: Number((cy + Math.sin(angle) * dist).toFixed(2)),
      pocketed: false,
    });
  }

  return coins;
}

export function getBaselineY(seat: number): number {
  return seat === 0 ? CARROM_SEAT0_Y : CARROM_SEAT1_Y;
}

export function isStrikerSpotFree(
  coins: CarromCoin[],
  strikerX: number,
  seat: number
): boolean {
  const sy = getBaselineY(seat);
  const minDist = CARROM_COIN_RADIUS + CARROM_STRIKER_RADIUS - 1;
  for (const c of coins) {
    if (c.pocketed) continue;
    const dx = c.x - strikerX;
    const dy = c.y - sy;
    if (dx * dx + dy * dy < minDist * minDist) return false;
  }
  return true;
}

export function findNearestFreeStrikerX(
  coins: CarromCoin[],
  preferredX: number,
  seat: number
): number {
  const clamped = Math.max(CARROM_BASELINE_MIN_X, Math.min(CARROM_BASELINE_MAX_X, preferredX));
  if (isStrikerSpotFree(coins, clamped, seat)) return clamped;
  for (let offset = 6; offset <= 530; offset += 6) {
    const right = clamped + offset;
    if (right <= CARROM_BASELINE_MAX_X && isStrikerSpotFree(coins, right, seat)) return right;
    const left = clamped - offset;
    if (left >= CARROM_BASELINE_MIN_X && isStrikerSpotFree(coins, left, seat)) return left;
  }
  return clamped;
}

export function findCenterFreePosition(coins: CarromCoin[]): { x: number; y: number } {
  const cx = 500;
  const cy = 500;
  const minDist = CARROM_COIN_RADIUS * 2 + 2;
  const isClear = (x: number, y: number) =>
    coins.every((c) => c.pocketed || (c.x - x) ** 2 + (c.y - y) ** 2 >= minDist * minDist);

  if (isClear(cx, cy)) return { x: cx, y: cy };
  for (let r = 24; r <= 240; r += 14) {
    for (let a = 0; a < 16; a++) {
      const ang = (a * Math.PI * 2) / 16;
      const nx = cx + Math.cos(ang) * r;
      const ny = cy + Math.sin(ang) * r;
      if (isClear(nx, ny)) {
        return { x: Number(nx.toFixed(2)), y: Number(ny.toFixed(2)) };
      }
    }
  }
  return { x: cx, y: cy };
}

export function raycastCarromAim(
  coins: CarromCoin[],
  strikerX: number,
  seat: number,
  ux: number,
  uy: number
): CarromAimRaycast | null {
  const len = Math.hypot(ux, uy);
  if (len < 1e-5) return null;
  const dx = ux / len;
  const dy = uy / len;
  const sy = getBaselineY(seat);

  let bestT = Infinity;
  let hitType: 'coin' | 'wall' | 'pocket' = 'wall';
  let hitCoin: CarromCoin | null = null;
  let wallNormal: { nx: number; ny: number } | null = null;

  // 1. Check pocket captures first along striker path
  const pocketR = CARROM_POCKET_RADIUS - CARROM_STRIKER_RADIUS * 0.12;
  for (const p of CARROM_POCKETS) {
    const ocx = strikerX - p.x;
    const ocy = sy - p.y;
    const b = ocx * dx + ocy * dy;
    const cVal = ocx * ocx + ocy * ocy - pocketR * pocketR;
    const disc = b * b - cVal;
    if (disc >= 0) {
      const t = -b - Math.sqrt(disc);
      if (t > 1 && t < bestT) {
        bestT = t;
        hitType = 'pocket';
        hitCoin = null;
      }
    }
  }

  // 2. Check cushion wall intersections
  const minW = CARROM_PLAY_MIN + CARROM_STRIKER_RADIUS;
  const maxW = CARROM_PLAY_MAX - CARROM_STRIKER_RADIUS;
  if (dx < -1e-5) {
    const t = (minW - strikerX) / dx;
    if (t > 0 && t < bestT) {
      bestT = t;
      hitType = 'wall';
      wallNormal = { nx: 1, ny: 0 };
      hitCoin = null;
    }
  } else if (dx > 1e-5) {
    const t = (maxW - strikerX) / dx;
    if (t > 0 && t < bestT) {
      bestT = t;
      hitType = 'wall';
      wallNormal = { nx: -1, ny: 0 };
      hitCoin = null;
    }
  }
  if (dy < -1e-5) {
    const t = (minW - sy) / dy;
    if (t > 0 && t < bestT) {
      bestT = t;
      hitType = 'wall';
      wallNormal = { nx: 0, ny: 1 };
      hitCoin = null;
    }
  } else if (dy > 1e-5) {
    const t = (maxW - sy) / dy;
    if (t > 0 && t < bestT) {
      bestT = t;
      hitType = 'wall';
      wallNormal = { nx: 0, ny: -1 };
      hitCoin = null;
    }
  }

  // 3. Check swept-circle collisions against all active coins
  const combinedR = CARROM_STRIKER_RADIUS + CARROM_COIN_RADIUS;
  for (const coin of coins) {
    if (coin.pocketed) continue;
    const ocx = strikerX - coin.x;
    const ocy = sy - coin.y;
    const b = ocx * dx + ocy * dy;
    const cVal = ocx * ocx + ocy * ocy - combinedR * combinedR;
    const disc = b * b - cVal;
    if (disc >= 0) {
      const t = -b - Math.sqrt(disc);
      if (t >= 0 && t < bestT) {
        bestT = t;
        hitType = 'coin';
        hitCoin = coin;
        wallNormal = null;
      }
    }
  }

  if (!Number.isFinite(bestT)) return null;

  const ghostX = strikerX + dx * bestT;
  const ghostY = sy + dy * bestT;

  if (hitType === 'coin' && hitCoin) {
    const nxRaw = hitCoin.x - ghostX;
    const nyRaw = hitCoin.y - ghostY;
    const nLen = Math.hypot(nxRaw, nyRaw) || 1;
    const tux = nxRaw / nLen;
    const tuy = nyRaw / nLen;

    // Approximate striker post-impact deflection considering mass ratio (2.2 vs 1.0)
    const strikerMass = 2.2;
    const coinMass = 1.0;
    const restitution = 0.88;
    const vDotN = dx * tux + dy * tuy;
    const impulseFactor = ((1 + restitution) * vDotN) / (1 + strikerMass / coinMass);
    const sdx = dx - impulseFactor * tux;
    const sdy = dy - impulseFactor * tuy;
    const sLen = Math.hypot(sdx, sdy);

    return {
      ghostX,
      ghostY,
      hitType: 'coin',
      targetCoin: {
        id: hitCoin.id,
        color: hitCoin.color,
        x: hitCoin.x,
        y: hitCoin.y,
      },
      targetDir: { ux: tux, uy: tuy },
      strikerDeflectDir:
        sLen > 0.08 ? { ux: sdx / sLen, uy: sdy / sLen } : undefined,
    };
  }

  if (hitType === 'wall' && wallNormal) {
    const dot = dx * wallNormal.nx + dy * wallNormal.ny;
    const rdx = dx - 2 * dot * wallNormal.nx;
    const rdy = dy - 2 * dot * wallNormal.ny;
    const rLen = Math.hypot(rdx, rdy) || 1;
    return {
      ghostX,
      ghostY,
      hitType: 'wall',
      wallBounceDir: { ux: rdx / rLen, uy: rdy / rLen },
    };
  }

  return {
    ghostX,
    ghostY,
    hitType,
  };
}

export function simulateCarromShot(
  initialCoins: CarromCoin[],
  seat: number,
  shot: CarromShotInput,
  recordFrames = false
): CarromSimResult {
  const strikerY = getBaselineY(seat);
  const strikerX = Math.max(
    CARROM_BASELINE_MIN_X,
    Math.min(CARROM_BASELINE_MAX_X, shot.strikerX)
  );
  const speed = Math.hypot(shot.vx, shot.vy);
  const scale = speed > CARROM_MAX_SHOT_SPEED ? CARROM_MAX_SHOT_SPEED / speed : 1;

  const bodies: CarromFrameBody[] = initialCoins.map((c) => ({
    id: c.id,
    color: c.color,
    x: c.x,
    y: c.y,
    vx: 0,
    vy: 0,
    radius: CARROM_COIN_RADIUS,
    mass: 1,
    pocketed: c.pocketed,
  }));

  const striker: CarromFrameBody = {
    id: 'striker',
    color: 'striker',
    x: strikerX,
    y: strikerY,
    vx: shot.vx * scale,
    vy: shot.vy * scale,
    radius: CARROM_STRIKER_RADIUS,
    mass: 2.2,
    pocketed: false,
  };
  bodies.push(striker);

  const pocketedThisShot: Array<{ id: string; color: 'white' | 'black' | 'queen' }> = [];
  let strikerPocketed = false;
  let hitCount = 0;

  const SINK_TOTAL_FRAMES = 7;
  const frames: CarromFrameSnapshotBody[][] = [];
  const frameHits: number[] = [];

  const snapshotFrame = (hitIntensity: number) => {
    frames.push(
      bodies.map((b) => {
        const sinkScale =
          b.pocketed && b.sinkFramesLeft && b.sinkFramesLeft > 0
            ? Number((b.sinkFramesLeft / SINK_TOTAL_FRAMES).toFixed(2))
            : undefined;
        return {
          id: b.id,
          color: b.color,
          x: Math.round(b.x * 10) / 10,
          y: Math.round(b.y * 10) / 10,
          pocketed: b.pocketed,
          ...(sinkScale !== undefined ? { sinkScale } : {}),
        };
      })
    );
    frameHits.push(Number(hitIntensity.toFixed(2)));
  };

  if (recordFrames) snapshotFrame(0);

  const MAX_STEPS = 280;
  const SUBSTEPS = 4;
  const FRICTION = 0.985;
  const LOW_SPEED_DRAG = 0.032;
  const RESTITUTION = 0.88;
  const WALL_RESTITUTION = 0.83;
  const STOP_SPEED = 0.22;

  for (let step = 0; step < MAX_STEPS; step++) {
    let stepMaxImpact = 0;

    // Advance sink animation toward pocket center for newly pocketed bodies
    for (const b of bodies) {
      if (b.pocketed && b.sinkFramesLeft && b.sinkFramesLeft > 0) {
        if (b.pocketTargetX !== undefined && b.pocketTargetY !== undefined) {
          b.x += (b.pocketTargetX - b.x) * 0.42;
          b.y += (b.pocketTargetY - b.y) * 0.42;
        }
        b.sinkFramesLeft -= 1;
      }
    }

    for (let sub = 0; sub < SUBSTEPS; sub++) {
      const dt = 1 / SUBSTEPS;

      for (const b of bodies) {
        if (b.pocketed) continue;
        b.x += b.vx * dt;
        b.y += b.vy * dt;

        // Check pocket capture before wall bounce
        let captured = false;
        for (const p of CARROM_POCKETS) {
          const dx = b.x - p.x;
          const dy = b.y - p.y;
          const captureR = CARROM_POCKET_RADIUS - b.radius * 0.12;
          if (dx * dx + dy * dy <= captureR * captureR) {
            b.pocketed = true;
            b.vx = 0;
            b.vy = 0;
            b.pocketTargetX = p.x;
            b.pocketTargetY = p.y;
            b.sinkFramesLeft = SINK_TOTAL_FRAMES;
            captured = true;
            if (b.color === 'striker') {
              strikerPocketed = true;
            } else {
              pocketedThisShot.push({ id: b.id, color: b.color });
            }
            break;
          }
        }
        if (captured) continue;

        // Cushion / wall collisions
        const minC = CARROM_PLAY_MIN + b.radius;
        const maxC = CARROM_PLAY_MAX - b.radius;
        if (b.x < minC) {
          b.x = minC;
          stepMaxImpact = Math.max(stepMaxImpact, Math.min(1, Math.abs(b.vx) / 22));
          b.vx = Math.abs(b.vx) * WALL_RESTITUTION;
        } else if (b.x > maxC) {
          b.x = maxC;
          stepMaxImpact = Math.max(stepMaxImpact, Math.min(1, Math.abs(b.vx) / 22));
          b.vx = -Math.abs(b.vx) * WALL_RESTITUTION;
        }
        if (b.y < minC) {
          b.y = minC;
          stepMaxImpact = Math.max(stepMaxImpact, Math.min(1, Math.abs(b.vy) / 22));
          b.vy = Math.abs(b.vy) * WALL_RESTITUTION;
        } else if (b.y > maxC) {
          b.y = maxC;
          stepMaxImpact = Math.max(stepMaxImpact, Math.min(1, Math.abs(b.vy) / 22));
          b.vy = -Math.abs(b.vy) * WALL_RESTITUTION;
        }
      }

      // Pairwise elastic collisions
      for (let i = 0; i < bodies.length; i++) {
        const a = bodies[i];
        if (a.pocketed) continue;
        for (let j = i + 1; j < bodies.length; j++) {
          const b = bodies[j];
          if (b.pocketed) continue;

          const dx = b.x - a.x;
          const dy = b.y - a.y;
          const minDist = a.radius + b.radius;
          const distSq = dx * dx + dy * dy;
          if (distSq >= minDist * minDist) continue;

          const dist = Math.sqrt(distSq) || 0.001;
          const nx = dx / dist;
          const ny = dy / dist;

          // Separate overlap proportionally by inverse mass
          const invMassA = 1 / a.mass;
          const invMassB = 1 / b.mass;
          const invMassSum = invMassA + invMassB;
          const overlap = minDist - dist;
          a.x -= nx * overlap * (invMassA / invMassSum);
          a.y -= ny * overlap * (invMassA / invMassSum);
          b.x += nx * overlap * (invMassB / invMassSum);
          b.y += ny * overlap * (invMassB / invMassSum);

          const rvx = b.vx - a.vx;
          const rvy = b.vy - a.vy;
          const velAlongNormal = rvx * nx + rvy * ny;
          if (velAlongNormal > 0) continue;

          const impulse = (-(1 + RESTITUTION) * velAlongNormal) / invMassSum;
          a.vx -= impulse * invMassA * nx;
          a.vy -= impulse * invMassA * ny;
          b.vx += impulse * invMassB * nx;
          b.vy += impulse * invMassB * ny;
          hitCount++;
          stepMaxImpact = Math.max(stepMaxImpact, Math.min(1, Math.abs(velAlongNormal) / 24));
        }
      }
    }

    // Apply per-frame boric-powder glide friction and check rest
    let moving = false;
    for (const b of bodies) {
      if (b.pocketed) {
        if (b.sinkFramesLeft && b.sinkFramesLeft > 0) moving = true;
        continue;
      }
      b.vx *= FRICTION;
      b.vy *= FRICTION;
      const spd = Math.hypot(b.vx, b.vy);
      if (spd <= STOP_SPEED) {
        b.vx = 0;
        b.vy = 0;
      } else {
        if (spd < 3.2) {
          const factor = Math.max(0, (spd - LOW_SPEED_DRAG) / spd);
          b.vx *= factor;
          b.vy *= factor;
        }
        moving = true;
      }
    }

    if (recordFrames) snapshotFrame(stepMaxImpact);
    if (!moving) break;
  }

  const finalCoins: CarromCoin[] = bodies
    .filter((b): b is CarromFrameBody & { color: 'white' | 'black' | 'queen' } => b.color !== 'striker')
    .map((b) => ({
      id: b.id,
      color: b.color,
      x: Number(b.x.toFixed(2)),
      y: Number(b.y.toFixed(2)),
      pocketed: b.pocketed,
    }));

  return {
    coins: finalCoins,
    pocketedThisShot,
    strikerPocketed,
    hitCount,
    frames,
    frameHits,
  };
}
