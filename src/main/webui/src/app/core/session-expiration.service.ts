// The warning before the admin session ends (RGAA 13.1, WCAG 2.2.1): the
// remaining time is read from the server — never from a clock of this
// browser — by a route that does not extend the session it measures
// (`SessionExpirationRoute`). Two minutes before the end a dialog says so and
// extends it in one gesture; at the end the tab goes to /login with the
// address it was on, and the drafts are left for the return.
//
// Every tab reads on its own: a session extended in one tab (the cookie is
// shared) closes the warning of the others at their next read, which comes
// every few seconds while one is shown.

import { Injectable, inject } from '@angular/core';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { AdminApi } from './api/admin-api';
import { loginUrl } from './auth.interceptor';
import { SessionExpirationDialog } from '../shared/session-expiration-dialog';

/** How long before the end the warning opens. */
export const WARNING_BEFORE_S = 120;
/** The longest wait between two reads, and the shortest. */
const MAX_WAIT_S = 60;
const MIN_WAIT_S = 5;

/** Seconds until the next read: soon enough to warn on time, never a busy loop. */
export function nextReadIn(restante: number | null): number {
  if (restante === null) {
    return 5 * MAX_WAIT_S;
  }
  return Math.min(MAX_WAIT_S, Math.max(MIN_WAIT_S, restante - WARNING_BEFORE_S));
}

@Injectable({ providedIn: 'root' })
export class SessionExpirationService {
  private readonly adminApi = inject(AdminApi);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private timer: ReturnType<typeof setTimeout> | null = null;
  private warning: MatDialogRef<SessionExpirationDialog, boolean> | null = null;
  private running = false;

  /** Starts reading, for as long as the admin shell lives. */
  start(): void {
    this.running = true;
    void this.read();
  }

  stop(): void {
    this.running = false;
    if (this.timer !== null) {
      clearTimeout(this.timer);
      this.timer = null;
    }
    this.warning?.close();
    this.warning = null;
  }

  private async read(): Promise<void> {
    this.timer = null;
    let restante: number | null = null;
    try {
      restante = (await this.adminApi.sessionExpiration()).secondesRestantes;
    } catch {
      // Unreadable (offline, a restart): no warning; a refused call still goes to /login.
    }
    if (!this.running) {
      return;
    }
    if (restante !== null && restante <= 0) {
      this.stop();
      void this.router.navigateByUrl(loginUrl(location.pathname + location.search + location.hash));
      return;
    }
    if (restante !== null && restante <= WARNING_BEFORE_S) {
      this.warn(restante);
    } else {
      this.warning?.close();
    }
    this.timer = setTimeout(() => void this.read(), nextReadIn(restante) * 1000);
  }

  /** Opens the warning once, or moves the end it counts down to. */
  private warn(restante: number): void {
    const fin = performance.now() + restante * 1000;
    if (this.warning) {
      this.warning.componentInstance.setEnd(fin);
      return;
    }
    this.warning = this.dialog.open<SessionExpirationDialog, number, boolean>(
      SessionExpirationDialog,
      { data: fin, role: 'alertdialog', width: '30rem' },
    );
    const ref = this.warning;
    ref.afterClosed().subscribe((prolonger) => {
      if (this.warning === ref) {
        this.warning = null;
      }
      if (prolonger) {
        void this.extend();
      }
    });
  }

  /** Any ordinary authenticated call renews the session; then the end is read again. */
  private async extend(): Promise<void> {
    try {
      await this.adminApi.session();
    } catch {
      // The next read says what is left.
    }
    if (this.running) {
      if (this.timer !== null) {
        clearTimeout(this.timer);
      }
      void this.read();
    }
  }
}
