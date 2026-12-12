const activatedOverlayIds = new Set<string>();
let navTrapActivated = false;
let programmaticBackPending = 0;

function isUserActivated(): boolean {
  if (typeof navigator === 'undefined') return false;
  return Boolean(
    (navigator as Navigator & { userActivation?: { isActive?: boolean } }).userActivation?.isActive
  );
}

function getBaseUrlWithoutHash(): string {
  return window.location.pathname + window.location.search;
}

export function isOverlayHistoryActive(id: string): boolean {
  if (typeof window === 'undefined') return false;
  const st = window.history.state as { knectOverlayId?: string } | null;
  return st?.knectOverlayId === id;
}

export function hasAnyOverlayHistoryActive(): boolean {
  if (typeof window === 'undefined') return false;
  const st = window.history.state as { knectOverlayId?: string } | null;
  return Boolean(st?.knectOverlayId);
}

export function initAppBackGuard(): void {
  if (typeof window === 'undefined') return;
  const st = window.history.state as {
    knectBase?: boolean;
    knectNav?: boolean;
    knectOverlayId?: string;
  } | null;

  if (st?.knectOverlayId || st?.knectNav) return;

  const baseUrl = getBaseUrlWithoutHash();
  window.history.replaceState({ knectBase: true }, '', baseUrl);
  window.history.pushState({ knectNav: true }, '', baseUrl);
  navTrapActivated = isUserActivated();
}

export function ensureAppBackTrap(forcePush = false): void {
  if (typeof window === 'undefined') return;
  const st = window.history.state as {
    knectBase?: boolean;
    knectNav?: boolean;
    knectOverlayKind?: 'call' | 'live';
    knectOverlayId?: string;
  } | null;

  const activated = isUserActivated();

  if (st?.knectOverlayId && st.knectOverlayKind) {
    if (activated && !activatedOverlayIds.has(st.knectOverlayId)) {
      const hash = st.knectOverlayKind === 'call' ? '#call' : '#live';
      window.history.replaceState({ knectNav: true }, '', getBaseUrlWithoutHash());
      window.history.pushState(
        { knectOverlayKind: st.knectOverlayKind, knectOverlayId: st.knectOverlayId },
        '',
        hash
      );
      activatedOverlayIds.add(st.knectOverlayId);
      navTrapActivated = true;
    }
    return;
  }

  const baseUrl = getBaseUrlWithoutHash();

  if (st?.knectNav) {
    if (!forcePush && (!activated || navTrapActivated)) return;
    window.history.replaceState({ knectBase: true }, '', baseUrl);
    window.history.pushState({ knectNav: true }, '', baseUrl);
    navTrapActivated = activated;
    return;
  }

  if (st?.knectBase) {
    window.history.pushState({ knectNav: true }, '', baseUrl);
    navTrapActivated = activated;
    return;
  }

  window.history.replaceState({ knectBase: true }, '', baseUrl);
  window.history.pushState({ knectNav: true }, '', baseUrl);
  navTrapActivated = activated;
}

export function pushOverlayHistory(kind: 'call' | 'live', id: string): void {
  if (typeof window === 'undefined') return;
  const hash = kind === 'call' ? '#call' : '#live';
  const activated = isUserActivated();

  if (isOverlayHistoryActive(id)) {
    if (activated && !activatedOverlayIds.has(id)) {
      window.history.replaceState({ knectNav: true }, '', getBaseUrlWithoutHash());
      window.history.pushState({ knectOverlayKind: kind, knectOverlayId: id }, '', hash);
      activatedOverlayIds.add(id);
    }
    return;
  }

  const st = window.history.state as { knectNav?: boolean } | null;
  if (!st?.knectNav) {
    ensureAppBackTrap();
  }

  window.history.pushState({ knectOverlayKind: kind, knectOverlayId: id }, '', hash);
  if (activated) {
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
  if (!isUserActivated() || activatedOverlayIds.has(id)) return;

  const hash = kind === 'call' ? '#call' : '#live';
  if (isOverlayHistoryActive(id)) {
    window.history.replaceState({ knectNav: true }, '', getBaseUrlWithoutHash());
  } else {
    ensureAppBackTrap();
  }
  window.history.pushState({ knectOverlayKind: kind, knectOverlayId: id }, '', hash);
  activatedOverlayIds.add(id);
  navTrapActivated = true;
}

export function consumeProgrammaticBack(): boolean {
  if (programmaticBackPending > 0) {
    programmaticBackPending -= 1;
    return true;
  }
  return false;
}

export function popOverlayHistoryIfActive(id: string): void {
  if (typeof window === 'undefined') return;
  activatedOverlayIds.delete(id);
  if (isOverlayHistoryActive(id)) {
    programmaticBackPending += 1;
    setTimeout(() => {
      if (programmaticBackPending > 0) programmaticBackPending -= 1;
    }, 600);
    window.history.back();
  }
}

export function clearOverlayHistoryOnUnmount(id: string): void {
  if (typeof window === 'undefined') return;
  activatedOverlayIds.delete(id);
  if (isOverlayHistoryActive(id)) {
    window.history.replaceState({ knectNav: true }, '', getBaseUrlWithoutHash());
  }
}
