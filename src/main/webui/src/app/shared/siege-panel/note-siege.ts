import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { NoteSiegeKey, NotesSiegesApi } from '../../core/api/notes-sieges-api';
import { errorMessage } from '../../core/error-message';
import { NotificationService } from '../../core/notification.service';
import { SessionStore } from '../../core/session.store';
import { formatHeure } from '../../core/time-of-day';
import { ConfirmService } from '../confirm-dialog';
import { askStaleChoice, isStaleWrite } from '../stale-write';
import { StatusMessage } from '../status-message';

/** The longest note the server accepts. */
export const NOTE_SIEGE_MAX = 280;

/**
 * The free note of a seat group, in the Siège panel: read by everyone who reads
 * the plan, written by the organisation. It follows the seat group — same stand,
 * day and hours — through a recalculation, and is never sent to an animateur.
 * Open while a solve runs: it lives outside the seats a solve rewrites.
 */
@Component({
  selector: 'app-note-siege',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, StatusMessage],
  template: `
    <section class="siege-panel-section">
      <h3 class="siege-panel-subtitle" i18n="@@siege.note.titre">Note du siège</h3>
      <mat-form-field class="siege-panel-note">
        <mat-label i18n="@@siege.note.label">Note</mat-label>
        <textarea
          matInput
          rows="2"
          [maxlength]="max"
          [readonly]="lectureSeule()"
          [ngModel]="draft()"
          (ngModelChange)="draft.set($event)"
          name="note-siege"
        ></textarea>
        <mat-hint align="end">{{ draft().length }}/{{ max }}</mat-hint>
      </mat-form-field>
      <p class="siege-panel-muted" i18n="@@siege.note.portee">
        Pour tous les sièges de ce stand sur ce créneau, visible de toute l'organisation, jamais envoyée aux
        animateurs.
      </p>
      <div class="siege-panel-actions">
        <button class="write-action" matButton type="button" [disabled]="busy()" (click)="save()">
          <ng-container i18n="@@siege.note.enregistrer">Enregistrer la note</ng-container>
        </button>
        @if (note()) {
          <button class="write-action" matButton type="button" [disabled]="busy()" (click)="remove()">
            <ng-container i18n="@@siege.note.supprimer">Supprimer la note</ng-container>
          </button>
        }
      </div>
      <app-status-message [text]="error()" tone="error" />
    </section>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NoteSiege {
  /** The seat group the note belongs to. */
  readonly key = input.required<NoteSiegeKey>();

  protected readonly max = NOTE_SIEGE_MAX;
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;

  private readonly api = inject(NotesSiegesApi);
  private readonly confirm = inject(ConfirmService);
  private readonly notifications = inject(NotificationService);
  private readonly version = signal(0);

  protected readonly busy = signal(false);
  protected readonly error = signal('');

  private readonly notes = resource({
    params: () => ({ jour: this.key().jour, version: this.version() }),
    loader: ({ params }) => this.api.ofDay(params.jour),
  });

  /** The stored note of this seat group, if any. */
  protected readonly note = computed(() => {
    const key = this.key();
    return (
      this.notes
        .value()
        ?.find(
          (note) =>
            note.standId === key.standId &&
            formatHeure(note.heureDebut) === formatHeure(key.heureDebut) &&
            formatHeure(note.heureFin) === formatHeure(key.heureFin),
        ) ?? null
    );
  });

  protected readonly draft = linkedSignal(() => this.note()?.texte ?? '');

  protected async save(): Promise<void> {
    await this.run(async () => {
      const key = this.key();
      const stamp = this.note()?.modifieLe ?? null;
      try {
        await this.api.save(key, this.draft(), stamp);
      } catch (error) {
        if (!isStaleWrite(error)) {
          throw error;
        }
        const choice = await askStaleChoice(this.confirm, error);
        if (choice === 'overwrite') {
          await this.api.save(key, this.draft(), error.modifieLe);
        } else {
          if (choice === 'reload') {
            this.version.update((value) => value + 1);
          }
          return;
        }
      }
      this.version.update((value) => value + 1);
      this.notifications.notify({
        title: $localize`:@@siege.note.enregistree:Note enregistrée.`,
        variant: 'success',
        timeout: 3000,
      });
    });
  }

  protected async remove(): Promise<void> {
    await this.run(async () => {
      await this.api.remove(this.key());
      this.version.update((value) => value + 1);
      this.notifications.notify({
        title: $localize`:@@siege.note.supprimee:Note supprimée.`,
        variant: 'success',
        timeout: 3000,
      });
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
