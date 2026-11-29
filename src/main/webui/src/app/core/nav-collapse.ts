// The browser's localStorage, when it is reachable, for the small preferences
// the chrome keeps (theme, the news seen, the single-key shortcuts…). The folded
// navigation groups it once stored went with the drawer: the six steps are drawn
// whole.

/** The browser's localStorage when it is reachable — `null` under SSR or a hardened browser. */
export function defaultNavStorage(): Storage | null {
  try {
    return typeof localStorage === 'undefined' ? null : localStorage;
  } catch {
    return null;
  }
}
