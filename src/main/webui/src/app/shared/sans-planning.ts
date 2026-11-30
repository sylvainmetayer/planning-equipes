// What a reading of the plan says while there is no plan: where one comes
// from, one click away — Calculer, or Préparer when the edition holds nothing
// to calculate yet.

import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { EditionsApi } from '../core/api/editions-api';
import { isEmptyEdition } from '../pages/accueil/accueil';

@Component({
  selector: 'app-sans-planning',
  imports: [MatButtonModule, MatIconModule, RouterLink],
  template: `
    <div class="empty-state">
      @if (vide()) {
        <p class="empty-state-message" i18n="@@sansPlanning.vide">Aucun planning : cette édition est encore vide. Préparez d'abord les stands, le calendrier et les animateurs.</p>
        <div class="empty-state-actions">
          <a matButton="filled" routerLink="/stands" [queryParams]="{ onglet: 'typologies' }">
            <mat-icon>arrow_forward</mat-icon>
            <ng-container i18n="@@sansPlanning.preparer">Ouvrir Préparer</ng-container>
          </a>
        </div>
      } @else {
        <p class="empty-state-message" i18n="@@sansPlanning.calcul">Aucun planning pour le moment : lancez un calcul.</p>
        <div class="empty-state-actions">
          <a matButton="filled" routerLink="/journee" [queryParams]="{ onglet: 'calculer' }">
            <mat-icon>arrow_forward</mat-icon>
            <ng-container i18n="@@accueil.lien.resolution">Ouvrir Calculer</ng-container>
          </a>
        </div>
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SansPlanning {
  private readonly api = inject(EditionsApi);
  // Read only while there is no plan, which is when this is drawn.
  private readonly etat = resource({ loader: () => this.api.etat() });
  protected readonly vide = computed(
    () => this.etat.hasValue() && isEmptyEdition(this.etat.value()),
  );
}
