export type LensId =
  | 'none'
  | 'glow'
  | 'noir'
  | 'cyber'
  | 'vhs'
  | 'shades'
  | 'crown'
  | 'hearts';

export interface LensOption {
  id: LensId;
  label: string;
  emoji: string;
}

export const LENS_OPTIONS: LensOption[] = [
  { id: 'none', label: 'Off', emoji: '🚫' },
  { id: 'glow', label: 'Glow', emoji: '✨' },
  { id: 'shades', label: 'Shades', emoji: '🕶️' },
  { id: 'crown', label: 'Crown', emoji: '👑' },
  { id: 'hearts', label: 'Hearts', emoji: '💖' },
  { id: 'cyber', label: 'Cyber', emoji: '⚡' },
  { id: 'vhs', label: 'Retro', emoji: '📼' },
  { id: 'noir', label: 'Noir', emoji: '🎞️' },
];

export interface LensPipeline {
  track: MediaStreamTrack;
  setLens: (lens: LensId) => void;
  setSourceStream: (stream: MediaStream) => void;
  destroy: () => void;
}

export function createLensPipeline(
  initialStream: MediaStream,
  initialLens: LensId
): LensPipeline | null {
  if (typeof document === 'undefined') return null;

  const video = document.createElement('video');
  video.muted = true;
  video.playsInline = true;
  video.autoplay = true;
  video.srcObject = initialStream;
  video.play().catch(() => {});

  const canvas = document.createElement('canvas');
  canvas.width = 720;
  canvas.height = 960;
  const ctx = canvas.getContext('2d');
  if (!ctx || typeof canvas.captureStream !== 'function') {
    return null;
  }

  let currentLens: LensId = initialLens;
  let tick = 0;

  const drawFrame = () => {
    tick += 1;
    if (video.videoWidth > 0 && video.videoHeight > 0) {
      if (canvas.width !== video.videoWidth || canvas.height !== video.videoHeight) {
        canvas.width = video.videoWidth;
        canvas.height = video.videoHeight;
      }
    }

    const w = canvas.width;
    const h = canvas.height;

    ctx.save();
    if (currentLens === 'glow') {
      ctx.filter = 'brightness(1.08) saturate(1.22) contrast(1.03)';
    } else if (currentLens === 'noir') {
      ctx.filter = 'grayscale(1) contrast(1.32) brightness(1.04)';
    } else if (currentLens === 'cyber') {
      ctx.filter = 'saturate(1.45) contrast(1.18) hue-rotate(14deg)';
    } else if (currentLens === 'vhs') {
      ctx.filter = 'sepia(0.28) saturate(1.15) contrast(1.1)';
    } else if (currentLens === 'hearts') {
      ctx.filter = 'brightness(1.06) saturate(1.18)';
    } else if (currentLens === 'crown') {
      ctx.filter = 'brightness(1.07) saturate(1.15)';
    } else {
      ctx.filter = 'none';
    }

    if (video.readyState >= 2) {
      ctx.drawImage(video, 0, 0, w, h);
    } else {
      ctx.fillStyle = '#13151C';
      ctx.fillRect(0, 0, w, h);
    }
    ctx.restore();

    if (currentLens === 'glow') {
      const grad = ctx.createRadialGradient(w / 2, h / 2, w * 0.25, w / 2, h / 2, w * 0.78);
      grad.addColorStop(0, 'rgba(255, 215, 160, 0.06)');
      grad.addColorStop(1, 'rgba(255, 130, 175, 0.24)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, w, h);
    } else if (currentLens === 'cyber') {
      const grad = ctx.createLinearGradient(0, 0, w, h);
      grad.addColorStop(0, 'rgba(0, 245, 255, 0.16)');
      grad.addColorStop(1, 'rgba(236, 72, 153, 0.22)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = 'rgba(255, 255, 255, 0.05)';
      for (let y = 0; y < h; y += 6) {
        ctx.fillRect(0, y, w, 1);
      }
    } else if (currentLens === 'vhs') {
      ctx.fillStyle = 'rgba(255, 255, 255, 0.04)';
      for (let y = (tick * 2) % 8; y < h; y += 8) {
        ctx.fillRect(0, y, w, 1);
      }
      ctx.fillStyle = '#ef4444';
      ctx.beginPath();
      ctx.arc(28, 30, 7, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#ffffff';
      ctx.font = 'bold 18px monospace';
      ctx.fillText('REC', 44, 36);
      const now = new Date();
      ctx.font = '16px monospace';
      ctx.fillText(now.toTimeString().slice(0, 8), 24, h - 24);
    } else if (currentLens === 'shades') {
      const cx = w * 0.5;
      const cy = h * 0.38;
      const lensW = w * 0.17;
      const lensH = w * 0.1;
      const gap = w * 0.03;

      ctx.save();
      ctx.fillStyle = '#09090b';
      ctx.strokeStyle = '#fbbf24';
      ctx.lineWidth = Math.max(3, w * 0.008);

      const drawLens = (x: number, y: number) => {
        ctx.beginPath();
        ctx.roundRect(x, y, lensW, lensH, lensH * 0.35);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = 'rgba(255,255,255,0.28)';
        ctx.beginPath();
        ctx.moveTo(x + lensW * 0.18, y + lensH * 0.15);
        ctx.lineTo(x + lensW * 0.42, y + lensH * 0.15);
        ctx.lineTo(x + lensW * 0.24, y + lensH * 0.78);
        ctx.lineTo(x + lensW * 0.08, y + lensH * 0.78);
        ctx.closePath();
        ctx.fill();
        ctx.fillStyle = '#09090b';
      };

      drawLens(cx - gap - lensW, cy - lensH / 2);
      drawLens(cx + gap, cy - lensH / 2);

      ctx.beginPath();
      ctx.moveTo(cx - gap, cy - lensH * 0.15);
      ctx.lineTo(cx + gap, cy - lensH * 0.15);
      ctx.stroke();
      ctx.restore();
    } else if (currentLens === 'crown') {
      const cx = w * 0.5;
      const topY = h * 0.16;
      const crownW = w * 0.28;
      const crownH = w * 0.14;

      ctx.save();
      ctx.fillStyle = '#facc15';
      ctx.strokeStyle = '#fef08a';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.moveTo(cx - crownW / 2, topY + crownH);
      ctx.lineTo(cx - crownW * 0.44, topY + crownH * 0.2);
      ctx.lineTo(cx - crownW * 0.2, topY + crownH * 0.55);
      ctx.lineTo(cx, topY);
      ctx.lineTo(cx + crownW * 0.2, topY + crownH * 0.55);
      ctx.lineTo(cx + crownW * 0.44, topY + crownH * 0.2);
      ctx.lineTo(cx + crownW / 2, topY + crownH);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();

      for (let i = 0; i < 6; i += 1) {
        const angle = (tick * 0.05) + (i * Math.PI) / 3;
        const sx = cx + Math.cos(angle) * (w * 0.22);
        const sy = topY + crownH * 0.5 + Math.sin(angle * 2) * 14;
        ctx.fillStyle = i % 2 === 0 ? '#fef08a' : '#ffffff';
        ctx.beginPath();
        ctx.arc(sx, sy, 4, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.restore();
    } else if (currentLens === 'hearts') {
      ctx.save();
      ctx.font = `${Math.round(w * 0.065)}px sans-serif`;
      for (let i = 0; i < 7; i += 1) {
        const hx = ((i * 0.15 + 0.08) * w) + Math.sin(tick * 0.07 + i) * 14;
        const hy = h - ((tick * 3 + i * 130) % (h + 60));
        ctx.globalAlpha = 0.85;
        ctx.fillText(i % 2 === 0 ? '💖' : '✨', hx, hy);
      }
      ctx.restore();
    }
  };

  const intervalId = window.setInterval(drawFrame, 33);
  const outputStream = canvas.captureStream(30);
  const track = outputStream.getVideoTracks()[0];

  return {
    track,
    setLens: (lens: LensId) => {
      currentLens = lens;
    },
    setSourceStream: (stream: MediaStream) => {
      video.srcObject = stream;
      video.play().catch(() => {});
    },
    destroy: () => {
      window.clearInterval(intervalId);
      track.stop();
      video.pause();
      video.srcObject = null;
    },
  };
}
