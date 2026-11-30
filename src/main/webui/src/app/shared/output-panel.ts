import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { NotificationService } from '../core/notification.service';
import { copyToClipboard } from '../core/clipboard';

/**
 * The outcome of an action on the action pages (Fichiers, Paramètres, Planning,
 * Diffuser…): one sentence, the technical detail folded under it.
 *
 * The first line is the sentence — what happened and, when there is one, what
 * to do next — written in prose and announced (`role="status"`): these panels
 * used to be written into silence, and a screen-reader user pressed a button
 * and never learned what it did. Any further line is detail (a report, a
 * stack), folded in a « Détail » and copyable, because such a report is meant
 * to be pasted into a message to whoever wrote the file.
 *
 * `journal` keeps the former shape — a monospaced `role="log"` with its copy
 * button — for a page whose output *is* the technical object (Débogage).
 */
@Component({
  selector: 'app-output-panel',
  imports: [MatButtonModule, MatCardModule, MatIconModule, NgTemplateOutlet],
  template: `
    @if (text()) {
      <mat-card appearance="outlined" class="output-panel">
        <mat-card-content>
          @if (journal()) {
            <div class="output-panel-actions">
              <ng-container *ngTemplateOutlet="copier" />
            </div>
            <pre role="log" aria-live="polite">{{ text() }}</pre>
          } @else {
            <p class="output-panel-phrase" role="status">{{ phrase() }}</p>
            @if (detail()) {
              <details class="output-panel-detail">
                <summary i18n="@@output.detail">Détail</summary>
                <div class="output-panel-actions">
                  <ng-container *ngTemplateOutlet="copier" />
                </div>
                <pre>{{ detail() }}</pre>
              </details>
            }
          }
        </mat-card-content>
      </mat-card>
    }
    <ng-template #copier>
      <button matButton type="button" (click)="copy()">
        <mat-icon>content_copy</mat-icon>
        @if (copie()) {
          <span i18n="@@output.copied">Copié</span>
        } @else {
          <span i18n="@@output.copy">Copier</span>
        }
      </button>
    </ng-template>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OutputPanel {
  readonly text = input('');
  /** A page whose output is the technical object itself: shown whole, monospaced, as a log. */
  readonly journal = input(false);

  /** The first line: the sentence a reader reads. */
  protected readonly phrase = computed(() => this.text().split('\n', 1)[0]);
  /** Everything after it, folded: empty when the outcome is one sentence. */
  protected readonly detail = computed(() => {
    const text = this.text();
    const coupure = text.indexOf('\n');
    return coupure < 0 ? '' : text.slice(coupure + 1).trim();
  });

  /** Switches the button's label for a moment, so the click has a visible effect. */
  protected readonly copie = signal(false);

  private readonly notifications = inject(NotificationService);

  protected async copy(): Promise<void> {
    const copied = await copyToClipboard(this.notifications, this.text(), null, {
      title: $localize`:@@output.copyFailed:Copie impossible`,
      message: $localize`:@@output.copyFailedMessage:Le navigateur a refusé l'accès au presse-papiers. Sélectionnez le texte et copiez-le à la main.`,
      variant: 'error',
    });
    if (copied) {
      this.copie.set(true);
      setTimeout(() => this.copie.set(false), 2000);
    }
  }
}
