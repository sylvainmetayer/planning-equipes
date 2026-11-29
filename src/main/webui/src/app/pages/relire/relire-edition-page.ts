import {
  ChangeDetectionStrategy,
  Component,
  ViewEncapsulation,
  computed,
  inject,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { FilEditionStore } from '../../core/fil-edition.store';
import { SessionStore } from '../../core/session.store';

interface Rapport {
  onglet: string;
  titre: string;
  /** What the report says today, when the state of the edition already knows it. */
  chiffre: string | null;
}

interface Groupe {
  id: 'corriger' | 'anticiper' | 'confort';
  titre: string;
  rapports: Rapport[];
}

/**
 * « Toute l'édition »: the reports that cover every day of the edition, one
 * entry of « Relire » in three groups — what to correct, what to anticipate,
 * fairness and comfort — instead of six flat tabs. Each leads to its report,
 * which keeps its address under the Diagnostic.
 */
@Component({
  selector: 'app-relire-edition-page',
  imports: [RouterLink],
  template: `
    <div class="relire-tete">
      <h1 i18n="@@relireEdition.titre">Toute l'édition</h1>
      <p class="relire-progression" i18n="@@relireEdition.intro">
        Les rapports qui couvrent tous les jours, rangés par question : qu'est-ce qui ne va pas,
        qu'est-ce qui peut mal tourner, est-ce équitable.
      </p>
    </div>
    <div class="relire-groupes">
      @for (groupe of groupes(); track groupe.id) {
        <section class="relire-groupe" [attr.data-groupe]="groupe.id" [attr.aria-labelledby]="'groupe-' + groupe.id">
          <h2 [id]="'groupe-' + groupe.id">{{ groupe.titre }}</h2>
          @for (rapport of groupe.rapports; track rapport.onglet) {
            <a routerLink="/diagnostic" [queryParams]="{ onglet: rapport.onglet }">
              <b>{{ rapport.titre }}</b>
              @if (rapport.chiffre) {
                <span>{{ rapport.chiffre }}</span>
              }
            </a>
          }
        </section>
      }
    </div>
  `,
  styleUrl: './relire.css',
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RelireEditionPage {
  private readonly fil = inject(FilEditionStore);
  private readonly session = inject(SessionStore);

  protected readonly groupes = computed<Groupe[]>(() => {
    const etat = this.fil.etat();
    const ouverts = etat ? etat.problemes.bloquants + etat.problemes.avertissements : 0;
    const manque = etat?.besoin.manque ?? 0;
    const corriger: Rapport[] = [
      {
        onglet: 'problemes',
        titre: $localize`:@@diagnostic.onglet.problemes:Problèmes`,
        chiffre: !etat
          ? null
          : ouverts > 0
            ? $localize`:@@relireEdition.problemes.ouverts:${ouverts}:count: ouvert(s)`
            : $localize`:@@relireEdition.problemes.aucun:aucun`,
      },
    ];
    if (this.session.isAdmin()) {
      corriger.push({
        onglet: 'conformite',
        titre: $localize`:@@diagnostic.onglet.conformite:Conformité`,
        chiffre: null,
      });
    }
    return [
      {
        id: 'corriger',
        titre: $localize`:@@relireEdition.groupe.corriger:À corriger`,
        rapports: corriger,
      },
      {
        id: 'anticiper',
        titre: $localize`:@@relireEdition.groupe.anticiper:À anticiper`,
        rapports: [
          {
            onglet: 'besoin',
            titre: $localize`:@@diagnostic.onglet.besoin:Besoin en animateurs`,
            chiffre: !etat
              ? null
              : manque > 0
                ? $localize`:@@relireEdition.besoin.manque:il manque ${manque}:count:`
                : $localize`:@@relireEdition.besoin.ok:couvert`,
          },
          {
            onglet: 'risques',
            titre: $localize`:@@diagnostic.onglet.risques:Risques`,
            chiffre: null,
          },
        ],
      },
      {
        id: 'confort',
        titre: $localize`:@@relireEdition.groupe.confort:Équité et confort`,
        rapports: [
          {
            onglet: 'charge',
            titre: $localize`:@@diagnostic.onglet.charge:Charge`,
            chiffre: null,
          },
          {
            onglet: 'repas-pauses',
            titre: $localize`:@@diagnostic.onglet.repasPauses:Repas et pauses`,
            chiffre: null,
          },
        ],
      },
    ];
  });
}
