// The last address of each screen in this tab: what the menu, Ctrl+K and the
// `g`+letter shortcuts reopen — the day, the view, the filters, the sort —
// instead of the bare screen. The address stays the one source of truth: this
// only remembers addresses, and the screen reads its state from the one it is
// opened on, as after any link.
//
// In memory only, never in a storage: an address may carry a search by name
// (`q=`), and nothing of it may outlive the tab, the session or the edition.
// A logout and a switch of edition reload the page, which empties it; the
// shell forgets it too when it is destroyed (a session that ended) or told of
// a logout in another tab.

import { Injectable, computed, signal } from '@angular/core';

/** A screen or a fiche visited in this tab, the newest first. */
export interface AdresseRecente {
  /** The path alone: one entry per screen or fiche. */
  chemin: string;
  /** The whole address, query and fragment included. */
  url: string;
  /** The page's title as the browser showed it. */
  titre: string;
}

/** How many screens and fiches the palette offers on an empty query. */
const MAX_RECENTES = 8;

/** `/journee?date=…#x` → `/journee`. */
export function cheminDe(url: string): string {
  return url.split(/[?#]/)[0] || '/';
}

/**
 * The fiche the reader just left for its list — `/animateurs/A1` to
 * `/animateurs` gives `A1` —, `null` for any other change of screen.
 */
export function ficheQuittee(avant: string | null, apres: string): string | null {
  if (!avant || !avant.startsWith(`${apres}/`)) {
    return null;
  }
  const reste = avant.slice(apres.length + 1);
  return reste && !reste.includes('/') ? decodeURIComponent(reste) : null;
}

@Injectable({ providedIn: 'root' })
export class DernieresAdresses {
  private readonly _parEcran = signal<ReadonlyMap<string, string>>(new Map());
  /** The last address of each path, the path as key. */
  readonly parEcran = this._parEcran.asReadonly();

  private readonly _recentes = signal<readonly AdresseRecente[]>([]);
  /** The screens and fiches of this tab, the newest first, the one on display included. */
  readonly recentes = this._recentes.asReadonly();

  /** What the palette offers on an empty query: the recent ones but the one on display. */
  readonly precedentes = computed(() => this._recentes().slice(1));

  /** Notes the address on display — after a navigation, or a view written in place. */
  noter(url: string, titre: string): void {
    const chemin = cheminDe(url);
    this._parEcran.update((avant) => new Map(avant).set(chemin, url));
    this._recentes.update((avant) =>
      [{ chemin, url, titre }, ...avant.filter((adresse) => adresse.chemin !== chemin)].slice(
        0,
        MAX_RECENTES,
      ),
    );
  }

  /**
   * Where an entry for `chemin` leads: its last address in this tab — or the
   * bare screen when it is the one on display, the second click that clears.
   */
  cible(chemin: string, enCours: string): string {
    return chemin === enCours ? chemin : (this._parEcran().get(chemin) ?? chemin);
  }

  oublier(): void {
    this._parEcran.set(new Map());
    this._recentes.set([]);
  }
}
