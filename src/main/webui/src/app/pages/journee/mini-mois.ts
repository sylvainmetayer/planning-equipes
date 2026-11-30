import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ConsignesStore } from '../../core/consignes.store';
import { focusApresSuppression } from '../../core/focus-apres-suppression';
import { parseDateKey } from '../../core/date-utils';
import { intlLocale } from '../../core/locale';
import { PosteAffectation } from '../../core/models';
import { ValidationsStore } from '../../core/validations.store';
import { VerrouillageStore } from '../../core/verrouillage.store';
import { JourEvenement } from './journee';
import { CaseMois, emptySeatsByDate, initialesSemaine, libelleCase, eventMonths } from './mois';

/**
 * The Planning page's day selector: the day on screen, the arrows either
 * side, and — unfolded — the event's month(s), each day marked with its empty
 * seats, its reading, its lock and its consigne. « Aujourd'hui » is the
 * server's date (the simulated one included), never the browser's.
 *
 * It replaces both the sixteen-entry `mat-select` of the Journée and the
 * `/calendar` screen, whose month grid answered the same question with none of
 * the page's gestures.
 */
@Component({
  selector: 'app-mini-mois',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule],
  template: `
    <div class="mini-mois">
      <!-- data-page-precedent / -suivant: what the « < » and « > » shortcuts press (keyboard-shortcuts.service.ts). -->
      <button matIconButton type="button" [disabled]="premier()" (click)="decaler(-1)" data-page-precedent=""
              aria-keyshortcuts="<" [attr.aria-label]="precedentLabel" [title]="precedentLabel + ' (<)'">
        <mat-icon>chevron_left</mat-icon>
      </button>
      <button matButton type="button" class="mini-mois-bascule" (click)="basculer()"
              [attr.aria-expanded]="ouvert()" aria-controls="mini-mois-panneau">
        <mat-icon>calendar_month</mat-icon>
        <span class="mini-mois-titre">{{ titre() }}</span>
        <mat-icon iconPositionEnd>{{ ouvert() ? 'expand_less' : 'expand_more' }}</mat-icon>
      </button>
      <button matIconButton type="button" [disabled]="dernier()" (click)="decaler(1)" data-page-suivant=""
              aria-keyshortcuts=">" [attr.aria-label]="suivantLabel" [title]="suivantLabel + ' (>)'">
        <mat-icon>chevron_right</mat-icon>
      </button>
    </div>
    <!-- The day reached, said: the arrows and the shortcut change the whole page without a word otherwise. -->
    <span class="visually-hidden" aria-live="polite">{{ titre() }}</span>
    @if (ouvert()) {
      <div id="mini-mois-panneau" class="mini-mois-panneau" tabindex="-1" (keydown.escape)="fermer()">
        @for (mois of mois(); track mois.cle) {
          <table class="mini-mois-table">
            <caption>{{ mois.titre }}</caption>
            <thead>
              <tr>
                @for (initiale of initiales; track $index) {
                  <th scope="col" aria-hidden="true">{{ initiale }}</th>
                }
              </tr>
            </thead>
            <tbody>
              @for (semaine of mois.semaines; track semaine[0].date) {
                <tr>
                  @for (cellule of semaine; track cellule.date) {
                    <td>
                      @if (cellule.horsMois) {
                        <span class="mini-mois-vide"></span>
                      } @else if (cellule.jour; as jour) {
                        <button type="button" class="mini-mois-jour"
                                [class.mini-mois-courant]="jour.key === courant()?.key"
                                [class.mini-mois-aujourdhui]="cellule.aujourdhui"
                                [class.mini-mois-trous]="cellule.vides > 0"
                                [class.mini-mois-debut-plage]="jour.key === debutPlage()"
                                [attr.aria-current]="jour.key === courant()?.key ? 'date' : null"
                                [attr.aria-label]="libelle(cellule)" [matTooltip]="libelle(cellule)"
                                (click)="choisir(jour.key)">
                          <span class="mini-mois-numero">{{ cellule.numero }}</span>
                          <span class="mini-mois-marques" aria-hidden="true">
                            @if (cellule.vides > 0) {
                              <span class="mini-mois-point"></span>
                            }
                            @if (cellule.relu) {
                              <mat-icon inline>task_alt</mat-icon>
                            }
                            @if (cellule.verrou) {
                              <mat-icon inline>lock</mat-icon>
                            }
                            @if (cellule.consigne) {
                              <mat-icon inline>gavel</mat-icon>
                            }
                          </span>
                        </button>
                      } @else {
                        <span class="mini-mois-hors" [class.mini-mois-aujourdhui]="cellule.aujourdhui">{{ cellule.numero }}</span>
                      }
                    </td>
                  }
                </tr>
              }
            </tbody>
          </table>
        } @empty {
          <!-- Timeslots without a date: no month to draw, the days as they are numbered. -->
          <ul class="mini-mois-sans-date">
            @for (jour of jours(); track jour.key) {
              <li>
                <button matButton type="button" [attr.aria-current]="jour.key === courant()?.key ? 'date' : null"
                        (click)="choisir(jour.key)">{{ jour.title }}</button>
              </li>
            }
          </ul>
        }
        @if (plageOffer()) {
        <p class="mini-mois-plage">
          <button class="write-action" matButton type="button" [attr.aria-pressed]="plageActive()"
                  (click)="basculerPlage()">
            <mat-icon>date_range</mat-icon>
            <ng-container i18n="@@journee.mois.plage">Relire ou figer plusieurs journées</ng-container>
          </button>
          @if (plageActive()) {
            <span aria-live="polite">{{ consignePlage() }}</span>
          }
        </p>
        }
        <ul class="mini-mois-legende">
          <li><span class="mini-mois-point" aria-hidden="true"></span><ng-container i18n="@@journee.mois.legende.vides">sièges vides</ng-container></li>
          <li><mat-icon inline aria-hidden="true">task_alt</mat-icon><ng-container i18n="@@journee.mois.legende.relu">relue</ng-container></li>
          <li><mat-icon inline aria-hidden="true">lock</mat-icon><ng-container i18n="@@journee.mois.legende.verrou">verrou</ng-container></li>
          <li><mat-icon inline aria-hidden="true">gavel</mat-icon><ng-container i18n="@@journee.mois.legende.consigne">consigne</ng-container></li>
          <li><span class="mini-mois-aujourdhui mini-mois-legende-jour" aria-hidden="true"></span><ng-container i18n="@@journee.mois.legende.aujourdhui">aujourd'hui (serveur)</ng-container></li>
        </ul>
      </div>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MiniMois {
  private readonly validations = inject(ValidationsStore);
  private readonly verrous = inject(VerrouillageStore);
  private readonly consignes = inject(ConsignesStore);
  private readonly hote = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** The days of the plan, in order. */
  readonly jours = input<readonly JourEvenement[]>([]);
  /** The day on screen. */
  readonly courant = input<JourEvenement | null>(null);
  /** The plan's seats, for the empty ones of each day. */
  readonly postes = input<readonly PosteAffectation[]>([]);
  /** A day was chosen, by its key. */
  readonly choisi = output<string>();
  /** A range of days was picked — the first and last keys, in order — to move to one state at once. */
  readonly plage = output<{ debut: string; fin: string }>();

  /** « Plusieurs journées » : the next two clicks pick a range instead of a day. */
  protected readonly plageActive = signal(false);
  protected readonly debutPlage = signal<string | null>(null);
  /** A range is dated days: offered only when every day of the plan carries its date. */
  protected readonly plageOffer = computed(
    () => this.jours().length > 1 && this.jours().every((jour) => jour.date !== null),
  );
  protected readonly consignePlage = computed(() =>
    this.debutPlage()
      ? $localize`:@@journee.mois.plage.fin:Choisissez la dernière journée.`
      : $localize`:@@journee.mois.plage.debut:Choisissez la première journée.`,
  );

  protected readonly ouvert = signal(false);
  protected readonly initiales = initialesSemaine();
  protected readonly precedentLabel = $localize`:@@journee.previousDay:Jour précédent`;
  protected readonly suivantLabel = $localize`:@@journee.nextDay:Jour suivant`;

  private readonly index = computed(() =>
    this.jours().findIndex((jour) => jour.key === this.courant()?.key),
  );
  protected readonly premier = computed(() => this.index() <= 0);
  protected readonly dernier = computed(() => this.index() >= this.jours().length - 1);

  protected readonly mois = computed(() =>
    eventMonths(
      this.jours(),
      emptySeatsByDate(this.postes()),
      {
        relu: (date) => this.validations.acceptedDays().has(date),
        verrou: (date) => this.verrous.estJourVerrouille(date),
        consigne: (date) => this.consignes.consigneOf(date) !== null,
      },
      this.consignes.aujourdhui(),
    ),
  );

  /** « samedi 5 septembre · J5 », or the numbered title of an undated day. */
  protected readonly titre = computed(() => {
    const jour = this.courant();
    if (!jour) {
      return $localize`:@@journee.mois.aucunJour:Aucune journée`;
    }
    if (!jour.date) {
      return jour.title;
    }
    const date = parseDateKey(jour.date).toLocaleDateString(intlLocale(), {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
    });
    return `${date} · J${jour.jour}`;
  });

  constructor() {
    // The markers read three stores the page may not have filled yet; a
    // failure leaves a day unmarked, never the selector broken.
    if (!this.validations.progression()) {
      void this.validations.reload();
    }
    void this.verrous.reload().catch(() => undefined);
    if (!this.consignes.etat()) {
      void this.consignes.reload();
    }
  }

  protected libelle(cellule: CaseMois): string {
    return libelleCase(cellule);
  }

  protected basculer(): void {
    this.ouvert.update((ouvert) => !ouvert);
  }

  protected fermer(): void {
    this.ouvert.set(false);
    this.hote.nativeElement.querySelector<HTMLElement>('.mini-mois-bascule')?.focus();
  }

  protected choisir(key: string): void {
    if (this.plageActive()) {
      const debut = this.debutPlage();
      if (debut === null) {
        this.debutPlage.set(key);
        return;
      }
      // Keys are ISO dates (or, undated, numbered days in plan order): the order is the range's.
      const index = (cle: string) => this.jours().findIndex((jour) => jour.key === cle);
      const [premier, dernier] = index(debut) <= index(key) ? [debut, key] : [key, debut];
      this.plageActive.set(false);
      this.debutPlage.set(null);
      this.plage.emit({ debut: premier, fin: dernier });
      this.fermer();
      return;
    }
    this.choisi.emit(key);
    this.fermer();
  }

  protected basculerPlage(): void {
    this.plageActive.update((active) => !active);
    this.debutPlage.set(null);
  }

  protected decaler(delta: number): void {
    const index = this.index() + delta;
    const target = this.jours()[index];
    if (target) {
      this.choisi.emit(target.key);
      // The arrow just pressed is disabled at either end: the focus goes to the
      // toggle beside it rather than falling to the top of the page.
      if (index === 0 || index === this.jours().length - 1) {
        focusApresSuppression(this.hote.nativeElement, '.mini-mois-bascule', this.injector);
      }
    }
  }
}
