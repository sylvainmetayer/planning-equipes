import {
  ChangeDetectionStrategy,
  Component,
  ViewEncapsulation,
  computed,
  inject,
  resource,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { AnalysesApi } from '../../core/api/analyses-api';
import { FilEditionStore } from '../../core/fil-edition.store';
import { PlanningStateService } from '../../core/planning-state.service';
import { errorText, retainedValue } from '../../core/resource-state';
import { ValidationsStore } from '../../core/validations.store';
import { StatusMessage } from '../../shared/status-message';
import { chargerDonnees, etatIcon, etatLabel, libelleJourLong, lignesJours } from './relire-jours';

/**
 * « Relire », the day book: one line per day of the edition, with its state —
 * à relire, relue, figée — and what is wrong with it; a day opens on its own
 * page, and the reports that cover every day are one entry, « Toute l'édition ».
 * It only reads: the state of a day is written from the day's page.
 */
@Component({
  selector: 'app-relire-page',
  imports: [MatIconModule, MatProgressBarModule, RouterLink, StatusMessage],
  template: `
    <div class="relire-tete">
      <h1 i18n="@@relire.titre">Relire : les journées</h1>
      @if (validations.progression(); as progression) {
        <p class="relire-progression" i18n="@@relire.progression">
          {{ progression.journeesValidees }} relue(s) ou figée(s) sur {{ progression.journees }} ·
          la diffusion s'ouvre quand toutes le sont
        </p>
        <mat-progress-bar
          mode="determinate"
          [value]="validations.pourcentage() ?? 0"
          i18n-aria-label="@@relire.progression.aria"
          aria-label="Journées relues"
        />
      }
    </div>

    <a class="relire-edition" routerLink="/relire/edition">
      <span i18n="@@relire.edition.lien"
        ><strong>Toute l'édition</strong> — les rapports qui couvrent tous les jours, en trois
        groupes : à corriger, à anticiper, équité et confort</span
      >
      <mat-icon aria-hidden="true">arrow_forward</mat-icon>
    </a>

    @if (chargement()) {
      <mat-progress-bar mode="indeterminate" />
    }
    <app-status-message [text]="erreur()" tone="error" />

    @if (lignes().length > 0) {
      <table class="relire-table">
        <caption class="visually-hidden" i18n="@@relire.table.caption">
          Les journées de l'édition, leur état et ce qui ne va pas
        </caption>
        <thead>
          <tr>
            <th scope="col" i18n="@@relire.col.journee">Journée</th>
            <th scope="col" i18n="@@relire.col.etat">État</th>
            <th scope="col" i18n="@@relire.col.anomalies">Ce qui ne va pas</th>
            <th scope="col" class="num" i18n="@@relire.col.postes">Postes</th>
            <th scope="col" class="num" i18n="@@relire.col.personnes">Personnes</th>
          </tr>
        </thead>
        <tbody>
          @for (ligne of lignes(); track ligne.jour.key) {
            <tr>
              <th scope="row">
                <a [routerLink]="['/relire', ligne.jour.key]">{{ libelle(ligne.jour) }}</a>
              </th>
              <td>
                <span class="relire-etat" [attr.data-etat]="ligne.etat">
                  <mat-icon aria-hidden="true">{{ icone(ligne.etat) }}</mat-icon>
                  {{ etat(ligne.etat) }}
                </span>
              </td>
              <td>
                @for (anomalie of ligne.anomalies; track anomalie.id) {
                  <span class="relire-puce" [attr.data-gravite]="anomalie.gravite">{{
                    anomalie.texte
                  }}</span>
                } @empty {
                  <span class="relire-rien" i18n="@@relire.rien">rien</span>
                }
              </td>
              <td class="num">{{ ligne.synthese.sieges ?? '' }}</td>
              <td class="num">{{ ligne.synthese.animateurs }}</td>
            </tr>
          }
        </tbody>
      </table>
      <p class="relire-note" i18n="@@relire.note">
        Une journée figée est verrouillée en entier : le calcul n'y touche plus.
      </p>
    } @else if (!chargement() && !erreur()) {
      <p class="relire-note" i18n="@@relire.vide">
        Aucun plan à relire : calculez-le d'abord.
      </p>
    }
  `,
  styleUrl: './relire.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RelirePage {
  protected readonly validations = inject(ValidationsStore);
  private readonly analyses = inject(AnalysesApi);
  private readonly state = inject(PlanningStateService);
  private readonly fil = inject(FilEditionStore);

  private readonly donnees = resource({
    loader: async () => {
      void this.validations.reload();
      void this.fil.reload();
      return chargerDonnees(this.analyses, this.state);
    },
  });
  private readonly lu = retainedValue(this.donnees);
  protected readonly chargement = this.donnees.isLoading;
  protected readonly erreur = errorText(this.donnees);

  protected readonly lignes = computed(() => {
    const donnees = this.lu();
    return donnees
      ? lignesJours(donnees.planning.postes, donnees.pauses, this.validations.etats())
      : [];
  });

  protected readonly libelle = libelleJourLong;
  protected readonly etat = etatLabel;
  protected readonly icone = etatIcon;
}
