/* Shared Knect background push & notification action handler */

self.addEventListener('push', (event) => {
  let data = {};
  if (event.data) {
    try {
      data = event.data.json();
    } catch {
      try {
        data = { body: event.data.text() };
      } catch {
        data = {};
      }
    }
  }

  const kind = data.kind === 'call' ? 'call' : 'message';
  const title = typeof data.title === 'string' && data.title ? data.title : 'Knect';
  const body =
    typeof data.body === 'string' && data.body
      ? data.body
      : kind === 'call'
        ? 'Incoming call · Tap to answer'
        : 'New message';
  const icon = typeof data.icon === 'string' && data.icon ? data.icon : '/pwa-192x192.png';
  const tag =
    typeof data.tag === 'string' && data.tag
      ? data.tag
      : kind === 'call' && data.callId
        ? 'knect-call-' + data.callId
        : data.conversationId
          ? 'knect-chat-' + data.conversationId
          : 'knect-alert';

  const options = {
    body,
    icon,
    badge: '/pwa-192x192.png',
    tag,
    renotify: data.renotify !== false,
    requireInteraction: kind === 'call' ? true : Boolean(data.requireInteraction),
    vibrate: kind === 'call' ? [400, 180, 400, 180, 400] : [180, 90, 180],
    silent: false,
    data: {
      kind,
      url:
        typeof data.url === 'string' && data.url
          ? data.url
          : kind === 'call' && data.callId
            ? '/?call=' + encodeURIComponent(data.callId) + '&callAction=open'
            : data.conversationId
              ? '/?chat=' + encodeURIComponent(data.conversationId)
              : '/',
      callId: data.callId || '',
      calleeUid: data.calleeUid || '',
      callerUid: data.callerUid || '',
      mode: data.mode || 'video',
      conversationId: data.conversationId || '',
    },
    actions: Array.isArray(data.actions)
      ? data.actions
      : kind === 'call'
        ? [
            { action: 'answer', title: 'Answer' },
            { action: 'decline', title: 'Decline' },
          ]
        : [],
  };

  event.waitUntil(self.registration.showNotification(title, options));
});

self.addEventListener('notificationclick', (event) => {
  const notification = event.notification;
  const data = (notification && notification.data) || {};
  const action = event.action || '';
  notification.close();

  if (data.kind === 'call' && action === 'decline' && data.callId) {
    event.waitUntil(
      (async () => {
        try {
          await fetch('/api/calls/' + encodeURIComponent(data.callId) + '/decline', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
              callId: data.callId,
              calleeUid: data.calleeUid || '',
            }),
          });
        } catch {
          // ignore network errors
        }
        const clientsList = await self.clients.matchAll({
          type: 'window',
          includeUncontrolled: true,
        });
        for (const client of clientsList) {
          client.postMessage({
            type: 'knect:notif-action',
            kind: 'call',
            callId: data.callId,
            action: 'decline',
          });
        }
      })()
    );
    return;
  }

  let targetUrl = typeof data.url === 'string' && data.url ? data.url : '/';
  if (data.kind === 'call' && data.callId) {
    targetUrl =
      '/?call=' +
      encodeURIComponent(data.callId) +
      '&callAction=' +
      encodeURIComponent(action === 'answer' ? 'answer' : 'open');
  } else if (data.kind === 'message' && data.conversationId) {
    targetUrl = '/?chat=' + encodeURIComponent(data.conversationId);
  }

  event.waitUntil(
    (async () => {
      const clientsList = await self.clients.matchAll({
        type: 'window',
        includeUncontrolled: true,
      });

      let targetClient = null;
      for (const client of clientsList) {
        if ('focus' in client) {
          if (client.visibilityState === 'visible') {
            targetClient = client;
            break;
          }
          if (!targetClient) targetClient = client;
        }
      }

      if (targetClient) {
        try {
          await targetClient.focus();
        } catch {
          // ignore focus errors
        }
        targetClient.postMessage({
          type: 'knect:notif-action',
          kind: data.kind || 'message',
          callId: data.callId || '',
          conversationId: data.conversationId || '',
          action: action || 'open',
        });
        return;
      }

      if (self.clients.openWindow) {
        await self.clients.openWindow(targetUrl);
      }
    })()
  );
});
