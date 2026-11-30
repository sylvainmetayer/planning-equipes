import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  LOCALE_ID,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { DateMockService } from '../core/date-mock.service';
import {
  defaultPanelStorage,
  readPanelCollapsed,
  writePanelCollapsed,
} from '../core/panel-collapse';
import { situationText } from '../core/situation-wording';
import { EditionStore } from '../core/edition.store';
import { Edition } from '../core/models';
import { phaseLabel } from '../core/phase-edition';
import { SessionStore } from '../core/session.store';
import { EditionActivationActions } from './edition-activation-actions';

/** localStorage prefix of a dismissed situation (`type.edition`). */
const DISMISSED_PREFIX = 'planning.bandeau-edition-masque.';

/**
 * The edition every screen is reading from, in the top bar: its name on a
 * button whose menu switches to another edition or opens the Éditions page,
 * a short « inactive » pill when it is not the active one — the only one that
 * reaches outside (ADR 0072) —, and, when the editions' state asks for a
 * decision (the active one is over, the next one starts within days), one
 * counter that unfolds the reminders under the bar instead of a full-width
 * band per reminder (#817). Every page's data depends on the edition, so it
 * is said once in the shell — see `docs/decisions/0001-cloisonnement-par-edition.md`.
 *
 * Switching reloads the page rather than refreshing the stores: it swaps the
 * data behind *every* open screen at once, and a full reload is the only way
 * to guarantee no page keeps rendering the previous edition's rows (same
 * reasoning as the language toggle). It is a rare, deliberate action.
 */
@Component({
  selector: 'app-edition-actuelle-bar',
  imports: [
    MatButtonModule,
    MatDividerModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    RouterLink,
  ],
  template: `
    @if (editionActuelle(); as edition) {
      <!-- Not a live region: it would announce the edition on every first
           render, when nothing changed. Its name says the edition, the
           phase and whether it is inactive; the tooltip explains the pill. -->
      <button
        matButton
        type="button"
        class="edition-actuelle-bouton"
        [matMenuTriggerFor]="menu"
        [attr.aria-label]="nomAccessible()"
        [matTooltip]="infobulle()"
      >
        <mat-icon aria-hidden="true">layers</mat-icon>
        <span class="edition-actuelle-nom">{{ edition.nom }}</span>
        @if (!edition.active) {
          <span class="edition-actuelle-pastille" i18n="@@editionActuelle.pastille">inactive</span>
        }
        @if (autreChoix()) {
          <span class="edition-actuelle-pastille" i18n="@@editionActuelle.pastilleOnglet">cet onglet</span>
        }
        <mat-icon iconPositionEnd aria-hidden="true">expand_more</mat-icon>
      </button>
      <mat-menu #menu="matMenu">
        <p class="edition-actuelle-menu-etat">
          <strong>{{ edition.nom }}</strong>
          @if (phase(); as nomPhase) {
            <br /><span i18n="@@editionActuelle.phase">Phase : {{ nomPhase }}</span>
          }
          @if (!edition.active) {
            <br /><span>{{ explicationInactive() }}</span>
          }
          @if (explicationOnglet(); as explication) {
            <br /><span>{{ explication }}</span>
          }
        </p>
        @if (autresEditions().length > 0) {
          <mat-divider />
          @for (autre of autresEditions(); track autre.id) {
            <button mat-menu-item type="button" (click)="basculer(autre)">
              <mat-icon aria-hidden="true">swap_horiz</mat-icon>
              <span i18n="@@editionActuelle.basculerVers">Passer à {{ autre.nom }}</span>
            </button>
          }
        }
        <mat-divider />
        <a mat-menu-item routerLink="/editions">
          <mat-icon aria-hidden="true">settings</mat-icon>
          <span i18n="@@editionActuelle.manageAriaLabel">Gérer les éditions</span>
        </a>
      </mat-menu>
      @if (lignes().length > 0) {
        <button
          matButton
          type="button"
          class="edition-actuelle-rappels"
          [attr.aria-expanded]="deplie()"
          aria-controls="edition-actuelle-rappels"
          [attr.aria-label]="libelleRappels()"
          (click)="deplie.set(!deplie())"
        >
          <mat-icon aria-hidden="true">notification_important</mat-icon>
          {{ lignes().length }}
        </button>
        <div id="edition-actuelle-rappels" class="edition-actuelle-rappels-panneau" [hidden]="!deplie()">
          @for (ligne of lignes(); track ligne.cle) {
            <div class="edition-actuelle-rappel" data-bandeau="situation">
              <span><strong i18n="@@editionActuelle.rappel">Action requise :</strong> {{ ligne.texte }}</span>
              <span class="edition-actuelle-rappel-actions">
                @if (!lectureSeule()) {
                  @if (ligne.situation.type === 'ACTIVE_TERMINEE') {
                    <button class="write-action" matButton type="button" [disabled]="busy()" (click)="agir(ligne.situation.edition, 'desactiver')"
                            [attr.aria-label]="labelDesactiver(ligne.situation.edition)"
                            i18n="@@editionActuelle.desactiver">Désactiver</button>
                    @if (suivante(); as next) {
                      <button class="write-action" matButton type="button" [disabled]="busy()" (click)="agir(next, 'activer')"
                              [attr.aria-label]="labelActiver(next)"
                              i18n="@@editionActuelle.activerSuivante">Activer la suivante</button>
                    }
                  } @else {
                    <button class="write-action" matButton type="button" [disabled]="busy()" (click)="agir(ligne.situation.edition, 'activer')"
                            [attr.aria-label]="labelActiver(ligne.situation.edition)"
                            i18n="@@editionActuelle.activer">Activer</button>
                  }
                }
                <a matButton routerLink="/editions" i18n="@@editionActuelle.rappelLien">Voir les éditions</a>
                <button matButton type="button" (click)="dismiss(ligne.cle)"
                        [attr.aria-label]="labelDismiss(ligne.situation.edition)"
                        i18n="@@editionActuelle.neplusafficher">Ne plus afficher</button>
              </span>
            </div>
          }
        </div>
      }
    }
  `,
  styles: `
    /* The host is laid out away: its buttons are items of the bar's row. */
    :host {
      display: contents;
    }
    .edition-actuelle-bouton {
      min-width: 0;
      flex: 0 1 auto;
    }
    .edition-actuelle-nom {
      display: inline-block;
      vertical-align: bottom;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      max-width: 16rem;
    }
    /* currentColor keeps the pill legible on any brand colour of the bar. */
    .edition-actuelle-pastille {
      margin-left: 0.4rem;
      padding: 0 0.4rem;
      border: 1px solid currentColor;
      border-radius: var(--mat-sys-corner-full);
      font: var(--mat-sys-label-small);
    }
    .edition-actuelle-menu-etat {
      margin: 0;
      padding: 0.5rem 1rem;
      max-width: 18rem;
      font: var(--mat-sys-body-small);
    }
    /* Set apart from the bar's icons: a reminder must not be missed. */
    .edition-actuelle-rappels {
      flex-shrink: 0;
      --mat-button-text-label-text-color: var(--mat-sys-on-tertiary-container);
      background: var(--mat-sys-tertiary-container);
    }
    .edition-actuelle-rappels-panneau {
      position: absolute;
      top: 100%;
      right: 0;
      width: min(40rem, 100%);
      box-sizing: border-box;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      box-shadow: var(--mat-sys-level2);
      font: var(--mat-sys-body-medium);
    }
    .edition-actuelle-rappel {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.25rem 0.5rem;
      padding: 0.5rem 1rem;
      white-space: normal;
    }
    .edition-actuelle-rappel + .edition-actuelle-rappel {
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
    .edition-actuelle-rappel-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem;
      margin-left: auto;
    }
    @media (max-width: 1023.98px) {
      .edition-actuelle-nom {
        max-width: 10rem;
      }
    }
    /* A phone keeps the name alone, cut short: the menu says it whole. */
    @media (max-width: 599.98px) {
      .edition-actuelle-bouton {
        padding-inline: 0.5rem;
      }
      .edition-actuelle-bouton mat-icon,
      .edition-actuelle-pastille {
        display: none;
      }
      .edition-actuelle-nom {
        max-width: 6rem;
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditionActuelleBar {
  private readonly store = inject(EditionStore);

  protected readonly editionActuelle = computed(() => this.store.courant());
  protected readonly autresEditions = computed(() => this.store.autres());
  private readonly locale = inject(LOCALE_ID);
  private readonly clock = inject(DateMockService);
  private readonly activation = inject(EditionActivationActions);
  private readonly storage = defaultPanelStorage();
  /** Keys hidden in this session; the ones of earlier sessions are read from the browser. */
  private readonly masquees = signal<ReadonlySet<string>>(new Set());
  protected readonly busy = signal(false);
  /** One line per situation not dismissed: a dismissal is for one type on one edition. */
  protected readonly lignes = computed(() => {
    return this.store
      .situations()
      .map((situation) => ({ situation, cle: `${situation.type}.${situation.edition.id}` }))
      .filter(
        ({ cle }) =>
          !this.masquees().has(cle) && !readPanelCollapsed(this.storage, DISMISSED_PREFIX + cle),
      )
      .map((ligne) => ({
        ...ligne,
        texte: situationText(ligne.situation, this.locale, this.clock.dateDuJour()),
      }));
  });
  /** The edition to start once the active one is over, when the state names one. */
  protected readonly suivante = computed(
    () =>
      this.store
        .situations()
        .filter((s) => s.type === 'INACTIVE_IMMINENTE' || s.type === 'INACTIVE_EN_COURS')
        .sort((a, b) => (a.premierJour ?? '').localeCompare(b.premierJour ?? ''))[0]?.edition,
  );
  protected readonly phase = computed(() => {
    const phase = this.store.phase();
    return phase ? phaseLabel(phase) : '';
  });
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;
  /** Whether the reminders are unfolded under the bar; folded on every load. */
  protected readonly deplie = signal(false);

  protected explicationInactive(): string {
    return $localize`:@@editionActuelle.inactiveExplication:Édition inactive : rien n'en part vers l'extérieur (publication, courriels, espace animateur). Seule l'édition active le peut.`;
  }

  /** The edition last chosen in this browser, when this tab works in another one. */
  protected readonly autreChoix = computed(() => this.store.autreChoixDuNavigateur());

  /** Why the « cet onglet » pill: another tab chose another edition, this one keeps its own. */
  protected readonly explicationOnglet = computed(() => {
    const autre = this.autreChoix()?.nom;
    const nom = this.store.courant()?.nom;
    return autre && nom
      ? $localize`:@@editionActuelle.ongletExplication:Cet onglet reste sur ${nom}:nom: : il lit et enregistre dans cette édition. La dernière choisie dans ce navigateur est ${autre}:autre:.`
      : '';
  });

  protected readonly infobulle = computed(() =>
    [
      this.store.courant()?.active === false ? this.explicationInactive() : '',
      this.explicationOnglet(),
    ]
      .filter(Boolean)
      .join(' '),
  );

  /** The button's name: the edition, its phase, and the pills said in words. */
  protected readonly nomAccessible = computed(() => {
    const edition = this.store.courant();
    const nom = edition?.nom ?? '';
    const phase = this.phase();
    const parts = [
      $localize`:@@editionActuelle.nomAccessible:Édition ${nom}:nom:, phase ${phase}:phase:`,
    ];
    if (edition?.active === false) {
      parts.push($localize`:@@editionActuelle.inactiveCourt:inactive`);
    }
    if (this.autreChoix()) {
      parts.push($localize`:@@editionActuelle.ongletCourt:propre à cet onglet`);
    }
    return parts.join(', ');
  });

  protected readonly libelleRappels = computed(() => {
    const nombre = this.lignes().length;
    return $localize`:@@editionActuelle.rappels:Actions requises sur les éditions : ${nombre}:nombre:`;
  });

  protected labelActiver(edition: Edition): string {
    const nom = edition.nom;
    return $localize`:@@editionActuelle.activerAria:Activer l'édition ${nom}:nom:`;
  }

  protected labelDesactiver(edition: Edition): string {
    const nom = edition.nom;
    return $localize`:@@editionActuelle.desactiverAria:Désactiver l'édition ${nom}:nom:`;
  }

  protected labelDismiss(edition: Edition): string {
    const nom = edition.nom;
    return $localize`:@@editionActuelle.neplusafficherAria:Ne plus afficher l'alerte sur l'édition ${nom}:nom:`;
  }

  protected dismiss(cle: string): void {
    writePanelCollapsed(this.storage, DISMISSED_PREFIX + cle, true);
    this.masquees.update((anciennes) => new Set(anciennes).add(cle));
  }

  protected async agir(edition: Edition, geste: 'activer' | 'desactiver'): Promise<void> {
    this.busy.set(true);
    try {
      await (geste === 'activer'
        ? this.activation.activate(edition)
        : this.activation.deactivate(edition));
    } finally {
      this.busy.set(false);
    }
  }

  protected basculer(edition: Edition): void {
    this.store.basculer(edition);
  }
}
