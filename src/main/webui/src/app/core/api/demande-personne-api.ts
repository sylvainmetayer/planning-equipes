// « Demande d'une personne » (administrator only): the search, the preview of both outcomes, the
// export and the two outcomes of a request under GDPR articles 15 and 17.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { FicheRef, PersonCandidate, PersonOutcome, PersonPreview, PersonRequest } from '../models';

@Injectable({ providedIn: 'root' })
export class DemandePersonneApi {
  private readonly api = inject(ApiService);

  /** The fiches whose name or address matches, edition by edition: candidates, never a decision. */
  candidates(q: string): Promise<PersonCandidate[]> {
    // In the body, never in the address: a name or an e-mail must not reach proxy logs or the history.
    return this.api.post<PersonCandidate[]>('/api/demandes-personne/candidats', { q });
  }

  /** What an anonymisation and a deletion would each touch, and what neither can reach. */
  preview(fiches: FicheRef[]): Promise<PersonPreview> {
    return this.api.post<PersonPreview>('/api/demandes-personne/apercu', { fiches });
  }

  /** Saves what the confirmed fiches hold as one PDF. */
  exportPdf(request: PersonRequest): Promise<string> {
    // The name is the server's (a date, never the person's).
    return this.api.downloadPostNamedByServer(
      '/api/demandes-personne/export',
      request,
      'donnees-personnelles.pdf',
      'application/pdf',
    );
  }

  anonymise(request: PersonRequest): Promise<PersonOutcome> {
    return this.api.post<PersonOutcome>('/api/demandes-personne/anonymisation', request);
  }

  erase(request: PersonRequest): Promise<PersonOutcome> {
    return this.api.post<PersonOutcome>('/api/demandes-personne/suppression', request);
  }
}
