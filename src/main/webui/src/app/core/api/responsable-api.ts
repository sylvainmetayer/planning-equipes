// The responsable de stand's reads, and the setting the administration chooses
// what they read with (`/api/reglage-responsables`).

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import {
  AvisResponsable,
  AvisResponsableDemande,
  ContactResponsable,
  ReglagesResponsables,
  ResponsableView,
} from '../models';

@Injectable({ providedIn: 'root' })
export class ResponsableApi {
  private readonly api = inject(ApiService);

  /** The caller's stands on the active edition, with their published shifts. */
  stands(): Promise<ResponsableView> {
    return this.api.get<ResponsableView>('/api/responsable/stands');
  }

  /** How to reach the organisation on the active edition. */
  contact(): Promise<ContactResponsable> {
    return this.api.get<ContactResponsable>('/api/responsable/contact');
  }

  /**
   * Saves the sheet of one stand: names, or none, exactly as the screen shows them.
   * Today's, on the server's clock; `tout` is the whole event.
   */
  affichette(standId: string, jour?: 'tout'): Promise<string> {
    return this.api.downloadGetNamedByServer(
      `/api/responsable/stands/${encodeURIComponent(standId)}/affichette.pdf${jour ? `?jour=${jour}` : ''}`,
      'affichette-stand.pdf',
      'application/pdf',
    );
  }

  /** « Il manque quelqu'un » on the shift of one of the caller's stands that started at `debut`. */
  signalerManque(standId: string, debut: string): Promise<void> {
    return this.api.post<void>(`/api/responsable/stands/${encodeURIComponent(standId)}/manques`, {
      debut,
    });
  }

  reglages(): Promise<ReglagesResponsables> {
    return this.api.get<ReglagesResponsables>('/api/reglage-responsables');
  }

  saveReglages(reglages: ReglagesResponsables): Promise<ReglagesResponsables> {
    return this.api.put<ReglagesResponsables>('/api/reglage-responsables', reglages);
  }

  /** What each stand of each responsable right is mailed (administrators). */
  avis(): Promise<AvisResponsable[]> {
    return this.api.get<AvisResponsable[]>('/api/reglage-responsables/avis');
  }

  saveAvis(demande: AvisResponsableDemande): Promise<AvisResponsable> {
    return this.api.put<AvisResponsable>('/api/reglage-responsables/avis', demande);
  }
}
