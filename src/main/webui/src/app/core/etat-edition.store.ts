// Where the current edition stands in its cycle, as the menu's step marks
// read it: the same `GET /api/editions/courant/etat` the home checklist reads,
// never a second computation. Loaded by the shell, read again after the
// gestures that move a step — a solve landing, a day read, a publication.

import { Injectable, inject, signal } from '@angular/core';
import { EditionsApi } from './api/editions-api';
import { EtatEdition } from './models';

@Injectable({ providedIn: 'root' })
export class EtatEditionStore {
  private readonly api = inject(EditionsApi);

  /** `null` until read; a failed read keeps the last one rather than blanking the marks. */
  private readonly _etat = signal<EtatEdition | null>(null);
  readonly etat = this._etat.asReadonly();

  async reload(): Promise<void> {
    try {
      this._etat.set(await this.api.etat());
    } catch {
      /* the marks are a hint: the home screen says the failure */
    }
  }
}
