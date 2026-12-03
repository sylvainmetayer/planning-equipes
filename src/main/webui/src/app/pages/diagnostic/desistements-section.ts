import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
  ViewEncapsulation,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { ApiError } from '../../core/api.service';
import { AnalysesApi } from '../../core/api/analyses-api';
import { RequiredFields } from '../../core/required-fields';
import { libelleJour } from '../../core/horaire-stand';
import { errorPrefix } from '../../core/error-message';
import { errorText } from '../../core/resource-state';
import { formatHeure } from '../../core/time-of-day';
import { StatusMessage } from '../../shared/status-message';
import { chancesSur10, phraseBorne, phraseIncertitude, pourcent } from './desistements';

/** What a « Simuler » asks the server. */
interface Demande {
  taux: number;
  graine: number;
  tirages: number;
}

/**
 * « Simuler des désistements », a section of Risques: a share of the team
 * drawn absent many times over the persisted plan, the substitutes found as
 * the bench finds them, and how often each timeslot falls short. The rate is
 * typed by the reader, never invented; the seed is shown and editable, so a result can be found again.
 */
@Component({
  selector: 'app-desistements-section',
  imports: [
    FormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    StatusMessage,
  ],
  templateUrl: './desistements-section.html',
  // Global by design (AGENTS.md): loaded with the route, unscoped like the tab hosting it.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DesistementsSection {
  private readonly analysesApi = inject(AnalysesApi);

  /** Percent, as typed; `null` while empty. */
  protected readonly taux = signal<number | null>(null);
  protected readonly graine = signal(1);
  protected readonly tirages = signal(500);

  private readonly demande = signal<Demande | undefined>(undefined);
  protected readonly simulation = resource({
    params: () => this.demande(),
    loader: ({ params }) =>
      this.analysesApi.withdrawals(params.taux / 100, params.graine, params.tirages),
  });
  protected readonly erreur = errorText(this.simulation, (error) =>
    // The server's refusal while another simulation runs, in the reader's language.
    error instanceof ApiError && error.kind === 'conflict'
      ? $localize`:@@desistements.occupe:Une simulation est déjà en cours, réessayez dans un instant.`
      : errorPrefix(error),
  );
  protected readonly resultat = computed(() =>
    this.simulation.hasValue() ? (this.simulation.value() ?? null) : null,
  );

  protected readonly requiredFields = new RequiredFields(() => [
    {
      libelle: $localize`:@@desistements.taux:Taux d'absence (%)`,
      manquant: this.taux() === null || `${this.taux()}` === '',
      nom: 'taux',
    },
  ]);

  protected readonly chances = chancesSur10;
  protected readonly pourcent = pourcent;
  protected readonly incertitude = phraseIncertitude;
  protected readonly borne = phraseBorne;
  protected readonly libelleJour = libelleJour;
  protected readonly heure = formatHeure;

  protected simulate(): void {
    if (!this.requiredFields.check()) {
      return;
    }
    this.demande.set({
      taux: Math.min(100, Math.max(0, Number(this.taux()))),
      graine: Math.trunc(Number(this.graine()) || 0),
      tirages: Math.min(2000, Math.max(1, Math.trunc(Number(this.tirages()) || 1))),
    });
  }
}
