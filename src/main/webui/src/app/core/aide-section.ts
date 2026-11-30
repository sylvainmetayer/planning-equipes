// The section of the guide for the screen on display: `data.aide` of its
// route, or of the tab the address names (`data.aideOnglets`). Read by the
// toolbar's « ? » and by the shortcut list's « Voir l'aide ».

import { ActivatedRouteSnapshot } from '@angular/router';

/** The deepest route's section, the tab of `path` (the address bar, not the snapshot) first. */
export function aideSectionOf(
  root: ActivatedRouteSnapshot | null,
  path: string,
): string | undefined {
  // The address bar, not the snapshot: an in-page tab switch only replaces the URL.
  const onglet = new URLSearchParams(path.split('?')[1] ?? '').get('onglet') ?? '';
  let snapshot = root;
  let section: string | undefined;
  while (snapshot) {
    const byTab = (snapshot.data['aideOnglets'] as Record<string, string> | undefined)?.[onglet];
    section = byTab ?? (snapshot.data['aide'] as string | undefined) ?? section;
    snapshot = snapshot.firstChild;
  }
  return section;
}
