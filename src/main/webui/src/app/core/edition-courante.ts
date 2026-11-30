// Which edition ("Année 2025", "Année 2026") this tab is working in. Kept
// client-side and sent on every request as `X-Edition-Id`, rather than
// flagged server-side: two tabs can then sit on two different editions at
// once. See docs/decisions/0001-cloisonnement-par-edition.md §5. The server
// never picks one for a request that names none (ADR 0072): the choice is
// made here, once, by `editionChosenGuard`, before the admin shell loads.
//
// Each tab keeps the edition it loaded — in memory and in its sessionStorage,
// which a reload keeps and no other tab reads. The browser's last choice, in
// localStorage, is read only by a tab that holds none yet: switching edition
// in one tab never moves the writes of another (they would go to an edition
// that tab does not show).
//
// Deliberately a plain module, not an injectable: the HTTP interceptor reads it
// on every request, and going through a service would make it depend on the
// very HttpClient it is intercepting.

/** The browser's last choice (localStorage) and this tab's own (sessionStorage): one key, two stores. */
export const EDITION_STORAGE_KEY = 'planning-equipes.editionId';

/**
 * This tab's edition, kept in memory too: a browser whose storage is blocked
 * still names its edition on every request for as long as the page lives —
 * the server refuses a request that names none (ADR 0072).
 */
let tabEditionId: string | null = null;

function read(storage: () => Storage): string | null {
  try {
    return storage().getItem(EDITION_STORAGE_KEY);
  } catch {
    return null;
  }
}

function write(storage: () => Storage, editionId: string): void {
  try {
    storage().setItem(EDITION_STORAGE_KEY, editionId);
  } catch {
    // Blocked storage: the in-memory choice carries this page.
  }
}

/**
 * This tab's edition; `null` when neither this tab nor this browser ever
 * picked one — `editionChosenGuard` then picks one before any request. A tab
 * that holds none adopts the browser's last choice, once: from then on it is
 * its own.
 */
export function getStoredEditionId(): string | null {
  if (tabEditionId) {
    return tabEditionId;
  }
  const adopted = read(() => sessionStorage) ?? read(() => localStorage);
  if (adopted) {
    tabEditionId = adopted;
    write(() => sessionStorage, adopted);
  }
  return adopted;
}

/** The browser's last choice, which a new tab starts from; `null` when none was ever made. */
export function lastBrowserChoice(): string | null {
  return read(() => localStorage);
}

/** Records the choice without reloading: for a first pick, made before any screen has loaded. */
export function setStoredEditionId(editionId: string): void {
  tabEditionId = editionId;
  write(() => sessionStorage, editionId);
  write(() => localStorage, editionId);
}

/**
 * Switches edition and reloads the page. A reload rather than a store refresh:
 * it swaps the data behind *every* open screen at once, and is the only
 * guarantee that no page keeps rendering the previous edition's rows — same
 * reasoning as the language toggle. It is a rare, deliberate action.
 */
export function setStoredEditionIdAndReload(editionId: string): void {
  setStoredEditionId(editionId);
  location.reload();
}

/**
 * Switches edition and opens `url` in it — « ouvrir dans l'édition B » of
 * the comparison of two editions. A full load rather than a router
 * navigation, for the reason {@link setStoredEditionIdAndReload} gives: no
 * screen may keep rendering the previous edition's rows.
 */
export function setStoredEditionIdAndOpen(editionId: string, url: string): void {
  setStoredEditionId(editionId);
  location.assign(url);
}

/**
 * Forgets this tab's choice, e.g. after the server reported that edition as
 * unknown — and the browser's last choice when it names the same edition, so
 * the next tab does not start from it either.
 */
export function clearStoredEditionId(): void {
  const forgotten = tabEditionId ?? read(() => sessionStorage);
  tabEditionId = null;
  try {
    sessionStorage.removeItem(EDITION_STORAGE_KEY);
    if (forgotten === null || localStorage.getItem(EDITION_STORAGE_KEY) === forgotten) {
      localStorage.removeItem(EDITION_STORAGE_KEY);
    }
  } catch {
    // Blocked storage: nothing was stored there.
  }
}

/** Session key naming the edition a tab lost to a deletion, read once after the reload. */
const LOST_KEY = 'planning-equipes.editionDisparue';

/** Notes, before the reload, which edition this tab lost: its name, or `''` when unknown. */
export function rememberLostEdition(nom: string | null): void {
  try {
    sessionStorage.setItem(LOST_KEY, nom ?? '');
  } catch {
    // Blocked storage: the reload goes on without its explanation.
  }
}

/** The edition this tab lost before its last reload, once: `null` when none. */
export function takeLostEdition(): string | null {
  try {
    const nom = sessionStorage.getItem(LOST_KEY);
    sessionStorage.removeItem(LOST_KEY);
    return nom;
  } catch {
    return null;
  }
}

/** Per-edition key for anything else this browser persists (notifications log, ...). */
export function editionScopedKey(base: string): string {
  const editionId = getStoredEditionId();
  return editionId ? `${base}.${editionId}` : base;
}
