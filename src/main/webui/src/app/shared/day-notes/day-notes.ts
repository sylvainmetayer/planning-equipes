import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { NotesSiegesApi } from '../../core/api/notes-sieges-api';
import { errorMessage } from '../../core/error-message';
import { NoteSiegeView } from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { formatHeure } from '../../core/time-of-day';
import { StatusMessage } from '../status-message';

/**
 * The notes laid on the seats of one day, read on the Journée and Aujourd'hui pages.
 * Written in the Siège panel; here, only read — and an orphan, whose seat no longer
 * exists after a recalculation, can be deleted. Renders nothing for a day without notes.
 */
@Component({
  selector: 'app-day-notes',
  imports: [MatButtonModule, MatIconModule, StatusMessage],
  template: `
    @if (notes().length > 0) {
      <section class="notes-du-jour" [attr.aria-label]="titre">
        <h3 class="notes-du-jour-titre">{{ titre }}</h3>
        <ul class="notes-du-jour-liste">
          @for (note of notes(); track note.standId + note.heureDebut + note.heureFin) {
            <li>
              <strong>{{ standName(note) }}</strong> {{ hours(note) }} : {{ note.texte }}
              @if (note.orpheline) {
                <span class="notes-du-jour-orpheline" i18n="@@notes.orpheline">Siège disparu</span>
                <button class="write-action" matButton type="button" (click)="remove(note)">
                  <mat-icon>delete</mat-icon>
                  <ng-container i18n="@@notes.supprimer">Supprimer</ng-container>
                </button>
              }
            </li>
          }
        </ul>
        <app-status-message [text]="error()" tone="error" />
      </section>
    }
  `,
  styles: `
    .notes-du-jour {
      margin: 0.75rem 0;
    }
    .notes-du-jour-titre {
      margin: 0 0 0.25rem;
      font: var(--mat-sys-title-small);
    }
    .notes-du-jour-liste {
      margin: 0;
      padding-left: 1.25rem;
    }
    .notes-du-jour-orpheline {
      margin: 0 0.5rem;
      color: var(--mat-sys-error);
      font: var(--mat-sys-label-medium);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DayNotes {
  /** The day, `AAAA-MM-JJ`. */
  readonly jour = input.required<string>();

  protected readonly titre = $localize`:@@notes.titre:Notes des sièges`;
  protected readonly error = signal('');

  private readonly api = inject(NotesSiegesApi);
  private readonly stands = inject(ReferenceDataStore).stands;
  private readonly version = signal(0);

  private readonly loaded = resource({
    params: () => ({ jour: this.jour(), version: this.version() }),
    loader: ({ params }) => this.api.ofDay(params.jour),
  });

  protected readonly notes = computed(() => this.loaded.value() ?? []);

  protected standName(note: NoteSiegeView): string {
    return this.stands().find((stand) => stand.id === note.standId)?.nom || note.standId;
  }

  protected hours(note: NoteSiegeView): string {
    return `${formatHeure(note.heureDebut)}–${formatHeure(note.heureFin)}`;
  }

  protected async remove(note: NoteSiegeView): Promise<void> {
    this.error.set('');
    try {
      await this.api.remove(note);
      this.version.update((value) => value + 1);
    } catch (error) {
      this.error.set(errorMessage(error));
    }
  }
}
