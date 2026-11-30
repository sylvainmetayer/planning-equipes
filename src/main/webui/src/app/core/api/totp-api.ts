// The authenticator-app second factor of the signed-in local account (`/api/mon-compte/totp`).
// The secret and the backup codes only ever travel in the answer that makes them.

import { Injectable, inject } from '@angular/core';
import { ApiService } from '../api.service';
import { TotpBackupCodes, TotpEnrollment, TotpStatus } from '../models';

@Injectable({ providedIn: 'root' })
export class TotpApi {
  private readonly api = inject(ApiService);

  status(): Promise<TotpStatus> {
    return this.api.get<TotpStatus>('/api/mon-compte/totp');
  }

  /** Draws a secret and its QR code; nothing is stored until `activate`. */
  begin(): Promise<TotpEnrollment> {
    return this.api.post<TotpEnrollment>('/api/mon-compte/totp/enrolement', null);
  }

  /** Behind a recent sign-in (`409 RECONNEXION_REQUISE_<mode>`); the backup codes come back once. */
  activate(enrolement: string, code: string): Promise<TotpBackupCodes> {
    return this.api.post<TotpBackupCodes>('/api/mon-compte/totp/activation', { enrolement, code });
  }

  /** A new series: the previous codes stop working. Behind a recent sign-in. */
  regenerateBackupCodes(): Promise<TotpBackupCodes> {
    return this.api.post<TotpBackupCodes>('/api/mon-compte/totp/codes-secours', null);
  }

  /** Behind a recent sign-in. */
  disable(): Promise<void> {
    return this.api.delete('/api/mon-compte/totp');
  }
}
