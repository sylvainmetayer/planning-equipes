import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { AnimateursApi } from '../../core/api/animateurs-api';
import { ApiError } from '../../core/api.service';
import { errorPrefix } from '../../core/error-message';
import { HardMediumSoftScore, PlacementEmptyReason } from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { labelOf, standNames } from '../../core/reference-labels';
import { errorText } from '../../core/resource-state';
import { formatDuration, formatHeure } from '../../core/time-of-day';
import { scoreEffect } from '../../shared/siege-panel/seat';
import { StatusMessage } from '../../shared/status-message';

/**
 * « Où la placer ? » on the fiche: the empty seats of the saved plan this
 * person passes the hard rules on, best gain first. A read only — each line
 * opens the seat in the Planning, whose panel holds the one gesture that
 * writes. Drawn only once its section is open, so the search (one analyse per
 * seat looked at, bounded server-side) is never paid by a fiche that is not
 * asked it.
 */
@Component({
  selector: 'app-animateur-placements',
  imports: [DatePipe, MatProgressBarModule, RouterLink, StatusMessage],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (data.isLoading()) {
      <mat-progress-bar mode="indeterminate" />
    }
    <app-status-message [text]="error()" tone="error" />
    @if (result(); as search) {
      <p class="detail-muted" i18n="@@fiche.placements.intro">
        Les sièges vides du dernier planning enregistré où cette personne respecte les règles
        obligatoires, du plus favorable au moins favorable (règles obligatoires, puis qualité, puis
        préférences).
      </p>
      @if (reasonText(); as reason) {
        <p class="empty-hint">{{ reason }}</p>
      }
      @if (search.placements.length > 0) {
        <ul class="fiche-placements">
          @for (option of search.placements; track option.posteId) {
            <li>
              <span>
                {{ option.date | date: 'EEEE d MMMM' }}
                {{ hours(option.heureDebut, option.heureFin) }}
                · {{ standLabel(option.standId) }}
              </span>
              <span class="detail-muted">
                {{ gain(option.delta) }}
                <ng-container i18n="@@fiche.placements.charge"
                  >· déjà {{ duration(option.dayMinutes) }} ce jour-là</ng-container
                >
              </span>
              <a
                routerLink="/journee"
                [queryParams]="{ date: option.date, siege: option.posteId }"
                i18n="@@fiche.placements.ouvrir"
                >Ouvrir le siège</a
              >
            </li>
          }
        </ul>
      }
      @if (search.truncated) {
        <p class="detail-muted" i18n="@@fiche.placements.tronque">
          {{ search.evaluatedSeats }} sièges simulés sur {{ search.eligibleSeats }} possibles : la
          liste est celle des meilleurs vus, pas la liste complète.
        </p>
      }
    }
  `,
  styles: `
    .fiche-placements {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
    }
    .fiche-placements li {
      display: grid;
      grid-template-columns: 1fr auto auto;
      gap: 0.25rem 1rem;
      align-items: baseline;
    }
  `,
})
export class AnimateurPlacements {
  readonly animateurId = input.required<string>();

  private readonly api = inject(AnimateursApi);
  private readonly store = inject(ReferenceDataStore);

  protected readonly data = resource({
    params: () => ({ id: this.animateurId() }),
    loader: ({ params }) => this.api.placements(params.id),
  });
  protected readonly result = computed(() => (this.data.hasValue() ? this.data.value() : null));
  protected readonly error = errorText(this.data, (error) =>
    error instanceof ApiError && error.status === 409
      ? $localize`:@@fiche.placements.occupe:Une recherche est déjà en cours : réessayez dans un instant.`
      : errorPrefix(error),
  );
  private readonly stands = computed(() => standNames(this.store.stands()));

  protected readonly reasonText = computed(() => {
    const reason = this.result()?.reason;
    return reason ? reasonSentence(reason) : '';
  });

  protected standLabel(standId: string | null): string {
    return standId ? labelOf(this.stands(), standId) : '';
  }

  protected hours(start: string | null, end: string | null): string {
    return start && end ? `${formatHeure(start)}–${formatHeure(end)}` : '';
  }

  /** Said as the Siège panel says a candidate's effect, never as raw score levels. */
  protected gain(delta: HardMediumSoftScore): string {
    return scoreEffect(delta);
  }

  protected duration(minutes: number): string {
    return formatDuration(minutes);
  }
}

function reasonSentence(reason: PlacementEmptyReason): string {
  switch (reason) {
    case 'NO_PLAN':
      return $localize`:@@fiche.placements.raison.aucunPlan:Aucun planning calculé : lancez d'abord un calcul.`;
    case 'UNAVAILABLE_ALL_PERIOD':
      return $localize`:@@fiche.placements.raison.indisponible:Cette personne est indisponible sur toute la période : aucun siège ne peut lui être proposé.`;
    case 'NO_EMPTY_SEAT':
      return $localize`:@@fiche.placements.raison.aucunSiegeVide:Aucun siège vide à pourvoir.`;
    case 'NO_SEAT_FITS':
      return $localize`:@@fiche.placements.raison.aucunConvient:Aucun siège vide ne lui convient sans enfreindre une règle obligatoire.`;
  }
}
