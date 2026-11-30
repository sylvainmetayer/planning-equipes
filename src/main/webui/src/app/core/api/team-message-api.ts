// The organisation's messages to the team (`/api/messages-equipe`): who a scope
// reaches, the send, and the journal of what left.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import {
  TeamMessageLogEntry,
  TeamMessagePreview,
  TeamMessageReport,
  TeamMessageRequest,
  TeamMessageScope,
} from '../models';

@Injectable({ providedIn: 'root' })
export class TeamMessageApi {
  private readonly api = inject(ApiService);

  /** How many people a scope reaches, and who. Sends nothing. */
  preview(scope: TeamMessageScope, value: string | null): Promise<TeamMessagePreview> {
    const query = new URLSearchParams({ perimetre: scope });
    if (value) {
      query.set('valeur', value);
    }
    return this.api.get<TeamMessagePreview>(`/api/messages-equipe/destinataires?${query}`);
  }

  /** Sends to the people the preview counted; refused (409) when they are no longer that many. */
  send(request: TeamMessageRequest): Promise<TeamMessageReport> {
    return this.api.post<TeamMessageReport>('/api/messages-equipe', request);
  }

  /** The journal of the sends, newest first. */
  history(): Promise<TeamMessageLogEntry[]> {
    return this.api.get<TeamMessageLogEntry[]>('/api/messages-equipe');
  }
}
