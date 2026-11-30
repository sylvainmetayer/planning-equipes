// The named API keys of the instance (Paramètres › MCP): list, create, renew, revoke.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { ApiKey, ApiKeyRequest, NewApiKey } from '../models';

@Injectable({ providedIn: 'root' })
export class ApiKeysApi {
  private readonly api = inject(ApiService);

  list(): Promise<ApiKey[]> {
    return this.api.get<ApiKey[]>('/api/cles-api');
  }

  /** Behind a recent sign-in: `409 RECONNEXION_REQUISE_<mode>` otherwise. */
  create(demande: ApiKeyRequest): Promise<NewApiKey> {
    return this.api.post<NewApiKey>('/api/cles-api', demande);
  }

  /** A new value, shown once; the old one keeps working for `recouvrementMinutes` (0: it stops at once). */
  rotate(id: string, recouvrementMinutes: number): Promise<NewApiKey> {
    return this.api.post<NewApiKey>(`/api/cles-api/${encodeURIComponent(id)}/rotation`, {
      recouvrementMinutes,
    });
  }

  revoke(id: string): Promise<ApiKey> {
    return this.api.deleteReturning<ApiKey>(`/api/cles-api/${encodeURIComponent(id)}`);
  }
}
