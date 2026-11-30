import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { bandeLabel } from '../../core/consigne-wording';
import { ConsignesStore } from '../../core/consignes.store';

/**
 * Whether a consigne can be laid on `jour`: on a day strictly after the
 * server's today only — a link the server would refuse is not offered — and
 * not before today is known.
 */
export function peutPoserConsigne(jour: string, aujourdhui: string | null): boolean {
  return aujourdhui !== null && jour > aujourdhui;
}

/**
 * The consigne of the day on screen (issue #4), in one line next to the
 * relecture chips (issue #712): the band and the motif when the day is under
 * one, with the link that modifies or lifts it — and nothing otherwise: laying
 * one is an item of the page's « Plus » menu, which reads
 * {@link peutPoserConsigne}. Nothing is written here; the gesture lives on its
 * own page.
 */
@Component({
  selector: 'app-consigne-ligne',
  imports: [MatIconModule, RouterLink],
  template: `
    @if (consigne(); as consigne) {
      <p class="journee-consigne">
        <mat-icon inline aria-hidden="true">gavel</mat-icon>
        <span class="journee-consigne-etat" i18n="@@journee.consigne.sousConsigne"
          >Journée sous consigne : tous les stands fermés de {{ bande() }} — {{ consigne.motif }}</span
        >
        <a routerLink="/regles" [queryParams]="{ onglet: 'consignes', date: jour() }" i18n="@@journee.consigne.modifier">Modifier ou lever</a>
      </p>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConsigneLigne {
  protected readonly store = inject(ConsignesStore);

  /** The day on screen, `AAAA-MM-JJ`. */
  readonly jour = input.required<string>();

  protected readonly consigne = computed(() => this.store.consigneOf(this.jour()));
  protected readonly bande = computed(() => {
    const consigne = this.consigne();
    return consigne ? bandeLabel(consigne.fermetureDebut, consigne.fermetureFin) : '';
  });

  constructor() {
    if (!this.store.etat()) {
      void this.store.reload();
    }
  }
}
