// The free note of a seat of the plan — `/api/notes-sieges`. Keyed by the seat's
// natural key (stand, day, hours), written from the Siège panel, read on the
// Journée and Aujourd'hui pages. Never part of anything an animateur receives.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { NoteSiegeView } from '../models';

/** The seat group a note is laid on. */
export interface NoteSiegeKey {
  standId: string;
  /** `AAAA-MM-JJ`. */
  jour: string;
  /** `HH:mm` or `HH:mm:ss`. */
  heureDebut: string;
  heureFin: string;
}

@Injectable({ providedIn: 'root' })
export class NotesSiegesApi {
  private readonly api = inject(ApiService);

  /** The notes of one day, orphans included. */
  ofDay(jour: string): Promise<NoteSiegeView[]> {
    return this.api.get<NoteSiegeView[]>(`/api/notes-sieges?jour=${encodeURIComponent(jour)}`);
  }

  /** Lays or changes a note; `modifieLe` is the stamp read with it, `null` for a note believed new. */
  save(key: NoteSiegeKey, texte: string, modifieLe: string | null): Promise<NoteSiegeView> {
    return this.api.put<NoteSiegeView>(
      `/api/notes-sieges/${encodeURIComponent(key.standId)}/${encodeURIComponent(key.jour)}/${encodeURIComponent(key.heureDebut)}/${encodeURIComponent(key.heureFin)}`,
      { texte, modifieLe },
    );
  }

  /** Deletes a note, an orphan included. */
  remove(key: NoteSiegeKey): Promise<void> {
    return this.api.delete(
      `/api/notes-sieges/${encodeURIComponent(key.standId)}/${encodeURIComponent(key.jour)}/${encodeURIComponent(key.heureDebut)}/${encodeURIComponent(key.heureFin)}`,
    );
  }
}
