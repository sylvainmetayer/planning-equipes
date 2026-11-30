// `?ids=a,b,c`: a referential list narrowed to the rows an import just wrote,
// or to the rows a batch refused. The import card's « Voir les N lignes
// importées » and a partly refused batch's « Voir les N lignes refusées » set
// it; the list shows the filter as such and « Tout afficher » drops it. Pure,
// like the other readers of the view state in the URL, but for
// {@link followImportedIds}.

import { inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';

/** The query param carrying the ids, comma-separated. */
export const IMPORTED_IDS_PARAM = 'ids';

/** The ids the address names, `null` when it names none: no filter at all, not an empty list. */
export function readImportedIds(value: string | null | undefined): ReadonlySet<string> | null {
  const ids = (value ?? '')
    .split(',')
    .map((id) => id.trim())
    .filter((id) => id !== '');
  return ids.length === 0 ? null : new Set(ids);
}

/** The inverse of {@link readImportedIds}: no filter clears the param. */
export function importedIdsParam(ids: ReadonlySet<string> | null): string | null {
  return ids === null || ids.size === 0 ? null : [...ids].join(',');
}

/** Whether a row stays under the filter: every row does when there is none. */
export function keptByImportedIds(ids: ReadonlySet<string> | null, id: string | number): boolean {
  return ids === null || ids.has(String(id));
}

/**
 * Applies an `?ids=` a navigation brings to a list already on screen: the
 * refused-rows link of a batch points at the very page that ran it, which the
 * router reuses. Only a present value is obeyed — the list's own writes go
 * through `Location` and never come back here.
 */
export function followImportedIds(apply: (ids: ReadonlySet<string>) => void): void {
  const route = inject(ActivatedRoute, { optional: true });
  route?.queryParamMap?.pipe(takeUntilDestroyed()).subscribe((params) => {
    const ids = readImportedIds(params.get(IMPORTED_IDS_PARAM));
    if (ids !== null) {
      apply(ids);
    }
  });
}
