// What keeps the session alive: a person's gestures, and nothing the screen
// does by itself. The server no longer renews the cookie on a read unless it
// carries the gesture header (`SessionExpirationRoute`), so this is the one
// place that sends one: a short keep-alive right after a real click, key, touch
// or scroll, at most once per `KEEP_ALIVE_EVERY_MS`. The polling of the
// calculation, its stream and the menu state never go through here.

import { Injectable, inject } from '@angular/core';
import { AdminApi } from './api/admin-api';

/** Shorter than the server's renewal step (5 min), long enough to cost nothing. */
export const KEEP_ALIVE_EVERY_MS = 2 * 60 * 1000;

/** Events that are a person at the controls; a scripted `dispatchEvent` is not trusted. */
const GESTURES = ['pointerdown', 'keydown', 'touchstart', 'wheel'] as const;

@Injectable({ providedIn: 'root' })
export class SessionActivity {
  private readonly adminApi = inject(AdminApi);
  private lastKeepAlive = 0;
  private started = false;

  start(): void {
    if (this.started) {
      return;
    }
    this.started = true;
    for (const type of GESTURES) {
      document.addEventListener(type, (event) => this.onGesture(event), {
        capture: true,
        passive: true,
      });
    }
  }

  private onGesture(event: Event): void {
    const now = Date.now();
    if (!event.isTrusted || now - this.lastKeepAlive < KEEP_ALIVE_EVERY_MS) {
      return;
    }
    this.lastKeepAlive = now;
    // Offline or already expired: the next real call says so; a keep-alive owes nobody an error.
    this.adminApi.keepAlive().catch(() => undefined);
  }
}
