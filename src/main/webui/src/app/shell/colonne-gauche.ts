import { ChangeDetectionStrategy, Component, computed, effect, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { parseDateKey } from '../core/date-utils';
import { GraviteLigne } from '../core/fil-edition';
import { FilEditionStore } from '../core/fil-edition.store';
import { intlLocale } from '../core/locale';
import { DayState } from '../core/models';
import { ValidationsStore } from '../core/validations.store';
import { etatIcon, etatLabel } from '../pages/relire/relire-jours';

/** What the column holds: the step's « À traiter », or the days of the day book. */
export type ModeColonne = 'atraiter' | 'jours';

const ICONES: Record<GraviteLigne, string> = {
  bloque: 'error_outline',
  attention: 'warning_amber',
  info: 'info_outline',
};

/**
 * The left column of the shell. On a step's landing: « À traiter » — what still
 * blocks the next step, the lines that block first, each leading to the screen
 * that settles it. Inside « Relire »: the edition's days with their state, so a
 * day is one click from the next. It only reads what the shell already holds.
 */
@Component({
  selector: 'app-colonne-gauche',
  imports: [MatIconModule, RouterLink, RouterLinkActive],
  template: `
    @if (mode() === 'atraiter') {
      <h2 i18n="@@colonne.aTraiter">À traiter</h2>
      @if (lignes().length > 0) {
        <p class="colonne-note" i18n="@@colonne.aTraiter.note">Les premières lignes bloquent l'étape suivante.</p>
        <ul>
          @for (ligne of lignes(); track ligne.id) {
            <li [attr.data-gravite]="ligne.gravite">
              <a [routerLink]="ligne.route" [queryParams]="ligne.queryParams" [fragment]="ligne.fragment">
                <mat-icon aria-hidden="true">{{ icone(ligne.gravite) }}</mat-icon>
                <span>{{ ligne.texte }}</span>
              </a>
            </li>
          }
        </ul>
      } @else {
        <p class="colonne-note" i18n="@@colonne.aTraiter.rien">Rien n'attend de décision.</p>
      }
    } @else {
      <h2 i18n="@@colonne.jours">Les journées</h2>
      <a class="colonne-tete" routerLink="/relire/edition" routerLinkActive="colonne-courant" ariaCurrentWhenActive="page" i18n="@@colonne.edition">Toute l'édition</a>
      <a class="colonne-tete" routerLink="/relire" [routerLinkActiveOptions]="{ exact: true }" routerLinkActive="colonne-courant" ariaCurrentWhenActive="page" i18n="@@colonne.journees">Toutes les journées</a>
      <ul class="colonne-jours">
        @for (jour of jours(); track jour.cle) {
          <li>
            <a [routerLink]="['/relire', jour.cle]" routerLinkActive="colonne-courant" ariaCurrentWhenActive="page">
              <span>{{ jour.libelle }}</span>
              <span class="colonne-etat" [attr.data-etat]="jour.etat">
                <mat-icon aria-hidden="true">{{ jour.icone }}</mat-icon>
                <span class="visually-hidden">{{ jour.etatTexte }}</span>
              </span>
            </a>
          </li>
        }
      </ul>
    }
  `,
  styleUrl: './colonne-gauche.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ColonneGauche {
  readonly mode = input.required<ModeColonne>();

  private readonly fil = inject(FilEditionStore);
  private readonly validations = inject(ValidationsStore);

  protected readonly lignes = this.fil.aTraiter;
  protected readonly icone = (gravite: GraviteLigne): string => ICONES[gravite];

  protected readonly jours = computed(() =>
    this.validations
      .etats()
      .map((jour) => ({
        cle: jour.jour,
        libelle: parseDateKey(jour.jour).toLocaleDateString(intlLocale(), {
          weekday: 'short',
          day: 'numeric',
          month: 'short',
        }),
        etat: jour.etat as DayState,
        etatTexte: etatLabel(jour.etat),
        icone: etatIcon(jour.etat),
      }))
      .sort((a, b) => a.cle.localeCompare(b.cle)),
  );

  constructor() {
    // The days come from the day states; a page of « Relire » that reads them
    // already holds them, the reports of the edition do not.
    effect(() => {
      if (this.mode() === 'jours' && this.validations.etats().length === 0) {
        void this.validations.reload();
      }
    });
  }
}
