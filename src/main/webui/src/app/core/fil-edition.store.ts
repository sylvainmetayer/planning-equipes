// The state behind the six steps, the « À traiter » column, the counter of the
// band and the status line: `GET /api/editions/courant/etat`, read once for the
// shell and re-read when something moves it (a solve lands, a page asks, the
// reader navigates to another screen). Nothing is computed here beyond what
// `fil-edition.ts` says; nothing is written.

import { Injectable, computed, inject, signal } from '@angular/core';
import { EditionsApi } from './api/editions-api';
import {
  Etape,
  EtapeId,
  LigneATraiter,
  buildATraiter,
  buildEtapes,
  compterATraiter,
  etapeEnCours,
} from './fil-edition';
import { EtatEdition } from './models';

@Injectable({ providedIn: 'root' })
export class FilEditionStore {
  private readonly api = inject(EditionsApi);

  private readonly _etat = signal<EtatEdition | null>(null);
  /** The last good reading: kept on screen across a failed refresh. */
  readonly etat = this._etat.asReadonly();
  private readonly _erreur = signal(false);
  /** True when the last read failed. */
  readonly erreur = this._erreur.asReadonly();
  /** True when the last read failed and nothing was ever read. */
  readonly indisponible = computed(() => this.erreur() && this._etat() === null);

  readonly etapes = computed<Etape[]>(() => {
    const etat = this._etat();
    return etat ? buildEtapes(etat) : [];
  });
  /** The step the application opens on; `null` until the state is known. */
  readonly etapeEnCours = computed<EtapeId | null>(() => {
    const etapes = this.etapes();
    return etapes.length > 0 ? etapeEnCours(etapes) : null;
  });
  readonly aTraiter = computed<LigneATraiter[]>(() => {
    const etat = this._etat();
    return etat ? buildATraiter(etat) : [];
  });
  readonly compteur = computed(() => compterATraiter(this.aTraiter()));

  private pending: Promise<void> | null = null;

  /** Re-reads the state; a read in flight is shared, a failure leaves the last good one. */
  reload(): Promise<void> {
    this.pending ??= this.read().finally(() => (this.pending = null));
    return this.pending;
  }

  /** Resolves once a first reading was attempted: what the guard of `/` waits for. */
  ready(): Promise<void> {
    return this._etat() !== null ? Promise.resolve() : this.reload();
  }

  private async read(): Promise<void> {
    try {
      this._etat.set(await this.api.etat());
      this._erreur.set(false);
    } catch {
      this._erreur.set(true);
    }
  }
}
