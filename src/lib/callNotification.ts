let activeNotification: Notification | null = null;

function isNotificationSupported(): boolean {
  return typeof window !== 'undefined' && 'Notification' in window;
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
