// The warning before the session ends: an alert dialog, so a screen reader
// announces it and the focus lands on « Prolonger la session ». The countdown
// is drawn every second but kept out of the accessible description, which is
// read once at the opening: a live countdown would speak every second.

import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';

@Component({
  selector: 'app-session-expiration-dialog',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title i18n="@@session.expiration.titre">Votre session va se terminer</h2>
    <mat-dialog-content>
      <p>{{ phrase() }}</p>
      <p class="session-expiration-compte" aria-hidden="true">{{ compte() }}</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button matButton [mat-dialog-close]="false" i18n="@@session.expiration.fermer">Fermer</button>
      <button matButton="filled" [mat-dialog-close]="true" cdkFocusInitial
              i18n="@@session.expiration.prolonger">Prolonger la session</button>
    </mat-dialog-actions>
  `,
  styles: `
    .session-expiration-compte {
      font: var(--mat-sys-headline-small);
      font-variant-numeric: tabular-nums;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SessionExpirationDialog {
  /** The end, on `performance.now()`'s clock: a duration the server gave, never this machine's time of day. */
  private readonly fin = signal(inject<number>(MAT_DIALOG_DATA));
  private readonly maintenant = signal(performance.now());

  /** Seconds left, as drawn. */
  private readonly restante = computed(() =>
    Math.max(0, Math.round((this.fin() - this.maintenant()) / 1000)),
  );

  protected readonly compte = computed(() => {
    const restante = this.restante();
    return `${Math.floor(restante / 60)}:${String(restante % 60).padStart(2, '0')}`;
  });

  /** Said once, when the dialog opens: the minutes, rounded up. */
  protected readonly phrase = computed(() => {
    const minutes = Math.max(1, Math.ceil(this.restante() / 60));
    return $localize`:@@session.expiration.phrase:Sans action de votre part, elle se termine dans ${minutes}:minutes: min. Après reconnexion, vous reviendrez sur cette page.`;
  });

  constructor() {
    const tick = setInterval(() => this.maintenant.set(performance.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(tick));
  }

  /** Another read moved the end: the countdown follows. */
  setEnd(fin: number): void {
    this.fin.set(fin);
  }
}
