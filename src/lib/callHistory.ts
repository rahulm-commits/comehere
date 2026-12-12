const activatedOverlayIds = new Set<string>();

function getBaseUrlWithoutHash(): string {
  return window.location.pathname + window.location.search;
}

export function isOverlayHistoryActive(id: string): boolean {
  if (typeof window === 'undefined') return false;
  const st = window.history.state as { knectOverlayId?: string } | null;
  return st?.knectOverlayId === id;
}

export function pushOverlayHistory(kind: 'call' | 'live', id: string): void {
  if (typeof window === 'undefined') return;
  const hash = kind === 'call' ? '#call' : '#live';
  const isActivatedNow = Boolean(
    (navigator as Navigator & { userActivation?: { isActive?: boolean } }).userActivation?.isActive
  );

  if (isOverlayHistoryActive(id)) {
    if (isActivatedNow && !activatedOverlayIds.has(id)) {
      window.history.replaceState(null, '', getBaseUrlWithoutHash());
      window.history.pushState({ knectOverlayKind: kind, knectOverlayId: id }, '', hash);
      activatedOverlayIds.add(id);
    }
    return;
  }

  window.history.pushState({ knectOverlayKind: kind, knectOverlayId: id }, '', hash);
  if (isActivatedNow) {
    activatedOverlayIds.add(id);
  }
}

export function adoptOverlayHistory(kind: 'call' | 'live', pendingId: string, finalId: string): void {
  if (typeof window === 'undefined') return;
  const hash = kind === 'call' ? '#call' : '#live';
  const st = window.history.state as { knectOverlayId?: string } | null;
  if (st?.knectOverlayId === pendingId) {
    window.history.replaceState({ knectOverlayKind: kind, knectOverlayId: finalId }, '', hash);
    if (activatedOverlayIds.has(pendingId)) {
      activatedOverlayIds.delete(pendingId);
      activatedOverlayIds.add(finalId);
    }
    return;
  }
  pushOverlayHistory(kind, finalId);
}

export function ensureOverlayHistoryActivated(kind: 'call' | 'live', id: string): void {
  if (typeof window === 'undefined') return;
  const isActivatedNow = Boolean(
    (navigator as Navigator & { userActivation?: { isActive?: boolean } }).userActivation?.isActive
  );
  if (!isActivatedNow || activatedOverlayIds.has(id)) return;

  const hash = kind === 'call' ? '#call' : '#live';
  if (isOverlayHistoryActive(id)) {
    window.history.replaceState(null, '', getBaseUrlWithoutHash());
  }
  window.history.pushState({ knectOverlayKind: kind, knectOverlayId: id }, '', hash);
  activatedOverlayIds.add(id);
}

export function popOverlayHistoryIfActive(id: string): void {
  if (typeof window === 'undefined') return;
  activatedOverlayIds.delete(id);
  if (isOverlayHistoryActive(id)) {
    window.history.back();
  }
}

export function clearOverlayHistoryOnUnmount(id: string): void {
  if (typeof window === 'undefined') return;
  activatedOverlayIds.delete(id);
  if (isOverlayHistoryActive(id)) {
    window.history.replaceState(null, '', getBaseUrlWithoutHash());
  }
}
