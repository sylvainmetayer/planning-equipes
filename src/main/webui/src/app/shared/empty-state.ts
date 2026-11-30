// What an empty referential says: what to do, and where one comes from. The
// referentials fill up in the order of the Préparer menu — game categories
// and stands, then the calendar generated from the stands' hours, then the
// animateurs —, said in one sentence shared with the home's « Démarrer »; an
// empty table names the first step still missing before it, offers to add the first row, and on
// an edition with nothing at all, to load an example. The import of the
// page's own file sits between the two (a slot the page fills). While it is
// shown, the page leaves « Ajouter » and « Importer » out of its header: two
// buttons of the same name on one screen say nothing about which is which.

import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { ReferenceDataStore } from '../core/reference-data.store';

/** The steps of the preparation, in the order of the Préparer menu. */
export type EtapePreparation = 'typologies' | 'stands' | 'calendrier' | 'animateurs';
const ETAPES: readonly EtapePreparation[] = ['typologies', 'stands', 'calendrier', 'animateurs'];

/** The step an empty referential sends back to: its screen, and what the button calls it. */
export interface PreviousStep {
  route: string;
  queryParams?: Record<string, string>;
  label: string;
}

/** The one sentence that says the order, on every empty screen and on the home's « Démarrer ». */
export function ordreDeSaisie(): string {
  return $localize`:@@emptyState.ordre:Ordre de saisie, celui du menu Préparer : typologies et stands, puis calendrier, puis animateurs.`;
}

/** The first step before `etape` that holds nothing yet; `null` when they are all filled. */
export function etapeManquante(
  etape: EtapePreparation,
  vides: Record<EtapePreparation, boolean>,
): PreviousStep | null {
  const manquante = ETAPES.slice(0, ETAPES.indexOf(etape)).find((avant) => vides[avant]);
  switch (manquante) {
    case 'typologies':
      return {
        route: '/stands',
        queryParams: { onglet: 'typologies' },
        label: $localize`:@@stands.empty.typologies:Saisir les typologies`,
      };
    case 'stands':
      return { route: '/stands', label: $localize`:@@emptyState.etape.stands:Saisir les stands` };
    case 'calendrier':
      return {
        route: '/calendrier',
        label: $localize`:@@emptyState.etape.calendrier:Générer les créneaux`,
      };
    default:
      return null;
  }
}

@Component({
  selector: 'app-empty-state',
  imports: [MatButtonModule, MatIconModule, RouterLink],
  template: `
    <div class="empty-state">
      <p class="empty-state-message"><ng-content /></p>
      @if (etape()) {
        <p class="empty-state-message">{{ ordre }}</p>
      }
      <div class="empty-state-actions">
        @if (previous(); as step) {
          <a matButton="filled" [routerLink]="step.route" [queryParams]="step.queryParams">
            <mat-icon>arrow_back</mat-icon>
            {{ step.label }}
          </a>
        }
        @if (addable()) {
          <button matButton="filled" type="button" [disabled]="addDisabled()" (click)="add.emit()">
            <mat-icon>add</mat-icon>
            <ng-container i18n="@@common.add">Ajouter</ng-container>
          </button>
        }
        <!-- The page's « Importer » goes here. -->
        <ng-content select="[empty-state-import]" />
        @if (editionEmpty()) {
          <a class="write-action" matButton routerLink="/fichiers" [queryParams]="{ onglet: 'importer', cible: 'exemples' }">
            <mat-icon>auto_awesome</mat-icon>
            <ng-container i18n="@@emptyState.exemple">Charger un exemple</ng-container>
          </a>
        }
      </div>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EmptyState {
  private readonly store = inject(ReferenceDataStore);

  /** The step this screen is, in the preparation: says the order and sends back to what is missing. */
  readonly etape = input<EtapePreparation | null>(null);
  readonly addable = input(true);
  readonly addDisabled = input(false);
  readonly add = output<void>();

  protected readonly ordre = ordreDeSaisie();

  protected readonly previous = computed(() => {
    const etape = this.etape();
    return etape
      ? etapeManquante(etape, {
          typologies: this.store.typologies().length === 0,
          stands: this.store.stands().length === 0,
          calendrier: this.store.creneaux().length === 0,
          animateurs: this.store.animateurs().length === 0,
        })
      : null;
  });

  /** Nothing in any referential: the edition was just created, an example is the fastest start. */
  protected readonly editionEmpty = computed(
    () =>
      this.store.typologies().length === 0 &&
      this.store.creneaux().length === 0 &&
      this.store.stands().length === 0 &&
      this.store.animateurs().length === 0,
  );
}
