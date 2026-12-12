let activeNotification: Notification | null = null;
let incomingNotification: Notification | null = null;

let ringCtx: AudioContext | null = null;
let ringTimer: ReturnType<typeof setInterval> | null = null;
let ringKindActive: 'incoming' | 'outgoing' | null = null;
const activeNodes = new Set<{ stop: () => void; disconnect: () => void }>();
let unlockListenerAttached = false;

function isNotificationSupported(): boolean {
  return typeof window !== 'undefined' && 'Notification' in window;
}

function getRingAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  const Ctor =
    window.AudioContext ||
    (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!Ctor) return null;
  if (!ringCtx || ringCtx.state === 'closed') {
    try {
      ringCtx = new Ctor();
    } catch {
      return null;
    }
  }
  return ringCtx;
}

export function unlockCallRingAudio(): void {
  const ctx = getRingAudioContext();
  if (!ctx) return;
  if (ctx.state === 'suspended') {
    void ctx.resume().catch(() => {});
  }
}

function scheduleTone(
  ctx: AudioContext,
  freq: number,
  startOffsetSec: number,
  durationSec: number,
  peakGain: number,
  type: OscillatorType = 'sine'
) {
  const now = ctx.currentTime + startOffsetSec;
  const osc = ctx.createOscillator();
  const gain = ctx.createGain();
  osc.type = type;
  osc.frequency.setValueAtTime(freq, now);

  gain.gain.setValueAtTime(0.0001, now);
  gain.gain.linearRampToValueAtTime(peakGain, now + 0.025);
  gain.gain.setValueAtTime(peakGain, Math.max(now + 0.03, now + durationSec - 0.05));
  gain.gain.exponentialRampToValueAtTime(0.0001, now + durationSec);

  osc.connect(gain);
  gain.connect(ctx.destination);
  osc.start(now);
  osc.stop(now + durationSec + 0.02);

  activeNodes.add(osc);
  osc.onended = () => {
    activeNodes.delete(osc);
    try {
      osc.disconnect();
      gain.disconnect();
    } catch {
      // ignore
    }
  };
}

function playIncomingCycle() {
  const ctx = getRingAudioContext();
  if (ctx) {
    if (ctx.state === 'suspended') {
      void ctx.resume().catch(() => {});
    }
    if (ctx.state === 'running') {
      // Crisp melodic two-burst incoming phone ring
      const notes = [659.25, 830.61, 987.77, 1318.5];
      notes.forEach((f, idx) => {
        scheduleTone(ctx, f, idx * 0.09, 0.22, 0.09, 'sine');
      });
      notes.forEach((f, idx) => {
        scheduleTone(ctx, f, 0.68 + idx * 0.09, 0.24, 0.085, 'sine');
      });
    }
  }
  if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
    try {
      navigator.vibrate([380, 180, 380]);
    } catch {
      // ignore restricted vibrate
    }
  }
}

function playOutgoingCycle() {
  const ctx = getRingAudioContext();
  if (!ctx) return;
  if (ctx.state === 'suspended') {
    void ctx.resume().catch(() => {});
  }
  if (ctx.state === 'running') {
    // Classic soft dual-tone ringback
    scheduleTone(ctx, 440, 0, 1.05, 0.032, 'sine');
    scheduleTone(ctx, 480, 0, 1.05, 0.032, 'sine');
  }
}

function detachUnlockListeners() {
  if (!unlockListenerAttached || typeof window === 'undefined') return;
  unlockListenerAttached = false;
  window.removeEventListener('pointerdown', handleUserUnlock, true);
  window.removeEventListener('keydown', handleUserUnlock, true);
}

function handleUserUnlock() {
  unlockCallRingAudio();
  if (ringKindActive === 'incoming') {
    playIncomingCycle();
  } else if (ringKindActive === 'outgoing') {
    playOutgoingCycle();
  }
  if (ringCtx?.state === 'running') {
    detachUnlockListeners();
  }
}

export function startCallRingtone(kind: 'incoming' | 'outgoing'): void {
  stopCallRingtone();
  ringKindActive = kind;
  unlockCallRingAudio();

  if (typeof window !== 'undefined' && ringCtx?.state !== 'running' && !unlockListenerAttached) {
    unlockListenerAttached = true;
    window.addEventListener('pointerdown', handleUserUnlock, true);
    window.addEventListener('keydown', handleUserUnlock, true);
  }

  if (kind === 'incoming') {
    playIncomingCycle();
    ringTimer = setInterval(playIncomingCycle, 2450);
  } else {
    playOutgoingCycle();
    ringTimer = setInterval(playOutgoingCycle, 3400);
  }
}

export function stopCallRingtone(): void {
  ringKindActive = null;
  detachUnlockListeners();
  if (ringTimer) {
    clearInterval(ringTimer);
    ringTimer = null;
  }
  for (const node of Array.from(activeNodes)) {
    try {
      node.stop();
      node.disconnect();
    } catch {
      // ignore
    }
  }
  activeNodes.clear();
  if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
    try {
      navigator.vibrate(0);
    } catch {
      // ignore
    }
  }
}

export async function requestCallNotificationPermission(): Promise<NotificationPermission | 'unsupported'> {
  if (!isNotificationSupported()) return 'unsupported';
  try {
    if (Notification.permission === 'default') {
      return await Notification.requestPermission();
    }
    return Notification.permission;
  } catch {
    return 'denied';
  }
}

export function syncCallMediaSession(opts: {
  active: boolean;
  peerName: string;
  peerPhoto?: string;
  mode: 'video' | 'audio';
}): void {
  if (typeof navigator === 'undefined' || !('mediaSession' in navigator)) return;
  try {
    if (!opts.active) {
      navigator.mediaSession.metadata = null;
      navigator.mediaSession.playbackState = 'none';
      return;
    }

    const artwork: MediaImage[] = opts.peerPhoto
      ? [{ src: opts.peerPhoto, sizes: '256x256', type: 'image/jpeg' }]
      : [{ src: '/pwa-192x192.png', sizes: '192x192', type: 'image/png' }];

    if (typeof MediaMetadata !== 'undefined') {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: `${opts.peerName}`,
        artist: opts.mode === 'video' ? 'Knect Video Call' : 'Knect Voice Call',
        album: 'Active Call',
        artwork,
      });
    }
    navigator.mediaSession.playbackState = 'playing';
  } catch {
    // Ignore unsupported MediaSession implementations
  }
}

export async function showIncomingCallNotification(opts: {
  peerName: string;
  mode: 'video' | 'audio';
  onOpen: () => void;
}): Promise<void> {
  if (!isNotificationSupported()) return;
  if (Notification.permission !== 'granted') return;

  const title = opts.peerName;
  const body = `Incoming ${opts.mode === 'video' ? 'video' : 'voice'} call · Tap to answer`;
  const tag = 'knect-incoming-call';

  try {
    const n = new Notification(title, {
      body,
      icon: '/pwa-192x192.png',
      badge: '/pwa-192x192.png',
      tag,
      requireInteraction: true,
      silent: false,
    });
    n.onclick = () => {
      try {
        window.focus();
      } catch {
        // ignore focus restriction
      }
      opts.onOpen();
      n.close();
    };
    incomingNotification = n;
    return;
  } catch {
    // Fall back to Service Worker notification on Android Chrome
  }

  try {
    if ('serviceWorker' in navigator) {
      const reg = await navigator.serviceWorker.ready;
      await reg.showNotification(title, {
        body,
        icon: '/pwa-192x192.png',
        badge: '/pwa-192x192.png',
        tag,
        requireInteraction: true,
        silent: false,
      });
    }
  } catch {
    // Ignore notification restrictions
  }
}

export async function clearIncomingCallNotification(): Promise<void> {
  try {
    incomingNotification?.close();
  } catch {
    // ignore
  }
  incomingNotification = null;

  try {
    if (typeof navigator !== 'undefined' && 'serviceWorker' in navigator) {
      const reg = await navigator.serviceWorker.getRegistration();
      if (reg) {
        const list = await reg.getNotifications({ tag: 'knect-incoming-call' });
        list.forEach((n) => n.close());
      }
    }
  } catch {
    // ignore
  }
}

export async function showOngoingCallNotification(opts: {
  peerName: string;
  mode: 'video' | 'audio';
  statusLabel: string;
  onRestore: () => void;
}): Promise<void> {
  if (!isNotificationSupported()) return;
  if (Notification.permission !== 'granted') return;

  const title = `On ${opts.mode} call with ${opts.peerName}`;
  const body = `${opts.statusLabel} · Tap to return to call`;
  const tag = 'knect-active-call';

  try {
    const n = new Notification(title, {
      body,
      icon: '/pwa-192x192.png',
      badge: '/pwa-192x192.png',
      tag,
      silent: true,
      requireInteraction: false,
    });
    n.onclick = () => {
      try {
        window.focus();
      } catch {
        // ignore focus restriction
      }
      opts.onRestore();
      n.close();
    };
    activeNotification = n;
    return;
  } catch {
    // Android Chrome throws Illegal constructor for `new Notification`; fall back to SW notification
  }

  try {
    if ('serviceWorker' in navigator) {
      const reg = await navigator.serviceWorker.ready;
      await reg.showNotification(title, {
        body,
        icon: '/pwa-192x192.png',
        badge: '/pwa-192x192.png',
        tag,
        silent: true,
      });
    }
  } catch {
    // Ignore notification restrictions inside embedded iframes
  }
}

export async function clearOngoingCallNotification(): Promise<void> {
  try {
    activeNotification?.close();
  } catch {
    // ignore
  }
  activeNotification = null;

  try {
    if (typeof navigator !== 'undefined' && 'serviceWorker' in navigator) {
      const reg = await navigator.serviceWorker.getRegistration();
      if (reg) {
        const list = await reg.getNotifications({ tag: 'knect-active-call' });
        list.forEach((n) => n.close());
      }
    }
  } catch {
    // ignore
  }
}
