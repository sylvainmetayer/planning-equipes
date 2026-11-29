import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  Injector,
  ViewEncapsulation,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AnalysesApi } from '../../core/api/analyses-api';
import { JourneesApi } from '../../core/api/journees-api';
import { FilEditionStore } from '../../core/fil-edition.store';
import { ongletHote } from '../../core/onglet-hote';
import { PlanningStateService } from '../../core/planning-state.service';
import { errorText, retainedValue } from '../../core/resource-state';
import { continuedSeatIds } from '../../core/seat-places';
import { SessionStore } from '../../core/session.store';
import { formatHeure } from '../../core/time-of-day';
import { ValidationsStore } from '../../core/validations.store';
import { NewWindowLink } from '../../shared/new-window-link';
import { resolveSeat, SeatRequest, seatHours } from '../../shared/siege-panel/seat';
import { SeatPanel } from '../../shared/siege-panel/siege-panel';
import { StatusMessage } from '../../shared/status-message';
import { CalendarDayView } from '../calendar-day/calendar-day-vue';
import { CarteJourView } from '../carte-jour/carte-jour-vue';
import { PorteeCharge } from '../carte-jour/charge-emplacement';
import { RailJourView, RailVue } from '../rail-jour/rail-jour-vue';
import { RelectureDialog, RelectureDialogData } from '../journee/relecture-dialog';
import { chargerDonnees, etatIcon, etatLabel, libelleJourLong, lignesJours } from './relire-jours';

/** The three renderings of the day's planning; `personne` is the default and rides in `?vue=`. */
type VueJour = 'personne' | 'stand' | 'carte';

function readVue(value: string | null): VueJour {
  return value === 'stand' || value === 'carte' ? value : 'personne';
}

/** A point of the day that needs a decision, with the gesture that settles it. */
interface Point {
  id: string;
  gravite: 'bad' | 'warn';
  texte: string;
  detail: string;
  demande: SeatRequest | null;
  /** Where to read more, when no seat can be opened for it. */
  route?: string;
  queryParams?: Record<string, string>;
}

/**
 * One day of the edition, on one page: its state with the gestures that change
 * it, its figures, what is wrong with it and the seat panel that fixes it
 * beside, what moved since the last publication, then the day's planning by
 * person, by stand or on the map. The seat a click selects opens the panel on
 * the right — the same panel as ever, with the same gestures — in place of a
 * dialog.
 */
@Component({
  selector: 'app-relire-jour-page',
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatProgressBarModule,
    RouterLink,
    NewWindowLink,
    StatusMessage,
    RailJourView,
    CalendarDayView,
    CarteJourView,
    SeatPanel,
  ],
  template: `
    <a class="relire-retour" routerLink="/relire">
      <mat-icon aria-hidden="true">arrow_back</mat-icon>
      <ng-container i18n="@@relireJour.retour">Les journées</ng-container>
    </a>
    @if (chargement() && !ligne()) {
      <mat-progress-bar mode="indeterminate" />
    }
    <app-status-message [text]="erreur()" tone="error" />
    @if (message()) {
      <p class="relire-note" role="status">{{ message() }}</p>
    }

    @if (ligne(); as ligne) {
      <div class="relire-jour">
        <div class="relire-jour-tete">
          <div>
            <h1>{{ libelle(ligne.jour) }}</h1>
            <span class="relire-etat" [attr.data-etat]="ligne.etat">
              <mat-icon aria-hidden="true">{{ icone(ligne.etat) }}</mat-icon>
              {{ etat(ligne.etat) }}
            </span>
          </div>
          <div class="relire-actions">
            @if (!lectureSeule() && ligne.jour.date) {
              <button matButton="filled" type="button" [disabled]="ligne.etat !== 'A_RELIRE'" (click)="ouvrirRelecture()" i18n="@@relireJour.relue">Marquer relue</button>
              <button matButton="outlined" type="button" [disabled]="ligne.etat === 'FIGEE'" (click)="ouvrirRelecture()" i18n="@@relireJour.figer">Figer</button>
            }
            @if (ligne.jour.date) {
              <a matButton="outlined" [routerLink]="['/impression', ligne.jour.date]" target="_blank" i18n="@@relireJour.imprimer">Imprimer</a>
            }
          </div>
        </div>

        <div class="relire-chiffres">
          <div>
            <ng-container i18n="@@relireJour.chiffre.postes">Postes pourvus</ng-container>&ngsp;
            <b>{{ ligne.synthese.pourvus }} / {{ ligne.synthese.sieges ?? '' }}</b>
          </div>
          <div>
            <ng-container i18n="@@relireJour.chiffre.personnes">Personnes</ng-container>&ngsp;
            <b>{{ ligne.synthese.animateurs }}</b>
          </div>
          <div>
            <ng-container i18n="@@relireJour.chiffre.heures">Heures</ng-container>&ngsp;
            <b>{{ heures() }}</b>
          </div>
          <div>
            <ng-container i18n="@@relireJour.chiffre.aRegarder">À regarder</ng-container>&ngsp;
            <b>{{ points().length }}</b>
          </div>
        </div>

        <h2 i18n="@@relireJour.points">Ce qui ne va pas, et comment le régler</h2>
        @for (point of points(); track point.id) {
          <div class="relire-reglage">
            <div>
              <span class="relire-puce" [attr.data-gravite]="point.gravite">{{ point.texte }}</span>
              <b>{{ point.detail }}</b>
            </div>
            <div>
              @if (point.demande; as demande) {
                <button class="relire-lien" type="button" (click)="ouvrirSiege(demande)" i18n="@@relireJour.regler">Ouvrir le poste</button>
              } @else if (point.route) {
                <a [routerLink]="point.route" [queryParams]="point.queryParams" i18n="@@relireJour.voir">Voir le détail</a>
              }
            </div>
          </div>
        } @empty {
          <p class="relire-note" i18n="@@relireJour.rien">Rien à corriger sur cette journée.</p>
        }

        <h2 i18n="@@relireJour.changements">Ce qui a changé depuis la dernière publication</h2>
        @if (changements(); as changes) {
          @if (!changes.referenceDisponible) {
            <p class="relire-note" i18n="@@relireJour.changements.aucuneReference">Aucune publication ni calcul précédent à comparer.</p>
          } @else if (changes.parVacation.length === 0) {
            <p class="relire-note" i18n="@@relireJour.changements.rien">Rien n'a bougé sur cette journée.</p>
          } @else {
            <table class="relire-table">
              <caption class="visually-hidden" i18n="@@relireJour.changements.caption">Les postes de la journée dont le titulaire ou les horaires ont changé</caption>
              <thead>
                <tr>
                  <th scope="col" i18n="@@relireJour.changements.poste">Poste</th>
                  <th scope="col" i18n="@@relireJour.changements.avant">Avant</th>
                  <th scope="col" i18n="@@relireJour.changements.apres">Maintenant</th>
                </tr>
              </thead>
              <tbody>
                @for (changement of changes.parVacation; track $index) {
                  <tr>
                    <th scope="row">{{ changement.standNom }}, {{ heure(changement.heureDebut) }}–{{ heure(changement.heureFin) }}</th>
                    <td>{{ changement.avant?.nomAffiche ?? '' }}</td>
                    <td>{{ changement.apres?.nomAffiche ?? '' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        }

        <div class="relire-planning-tete">
          <h2 i18n="@@relireJour.planning">Le planning du jour</h2>
          <mat-button-toggle-group [value]="vue.onglet()" (change)="vue.changer($event.value)" aria-label="Rendu du planning" i18n-aria-label="@@relireJour.rendu">
            <mat-button-toggle value="personne" i18n="@@planning.vue.personne">Personne</mat-button-toggle>
            <mat-button-toggle value="stand" i18n="@@planning.vue.stand">Stand</mat-button-toggle>
            <mat-button-toggle value="carte" i18n="@@journee.vue.carte">Carte</mat-button-toggle>
          </mat-button-toggle-group>
        </div>

        <div class="relire-corps" [attr.data-siege]="siegeOuvert() ? '' : null">
          <div>
            @switch (vue.onglet()) {
              @case ('stand') {
                <app-calendar-day-vue
                  [planning]="planning()"
                  [jour]="ligne.jour.jour"
                  [openSeatId]="siegeId()"
                  (seatSelected)="ouvrirSiege({ posteId: $event })"
                />
              }
              @case ('carte') {
                @defer (on immediate) {
                  <app-carte-jour-vue
                    [planning]="planning()"
                    [emplacements]="donnees()?.emplacements ?? []"
                    [jour]="ligne.jour.jour"
                    [(t)]="instantCarte"
                    [(charge)]="chargeCarte"
                    (seatRequested)="ouvrirSiege($event)"
                  />
                } @placeholder {
                  <mat-progress-bar mode="indeterminate" />
                }
              }
              @default {
                <app-rail-jour-vue
                  [planning]="planning()"
                  [typologies]="donnees()?.typologies ?? []"
                  [pauses]="donnees()?.pauses ?? null"
                  [walks]="donnees()?.walks ?? null"
                  [groupedArrivals]="donnees()?.groupedArrivals ?? null"
                  [jour]="ligne.jour.jour"
                  [(view)]="lignesRail"
                  [openSeatId]="siegeId()"
                  (seatSelected)="ouvrirSiege({ posteId: $event })"
                />
              }
            }
          </div>
          @if (siegeOuvert() && siegeId(); as posteId) {
            <app-siege-panel
              [planning]="planning()"
              [posteId]="posteId"
              (closed)="fermerSiege()"
              (planChanged)="recharger()"
            />
          }
        </div>
      </div>
    } @else if (!chargement() && !erreur()) {
      <p class="relire-note" i18n="@@relireJour.inconnue">Cette journée n'est pas dans le planning enregistré.</p>
    }
  `,
  styleUrls: ['../journee/journee-page.css', './relire.css'],
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RelireJourPage {
  private readonly route = inject(ActivatedRoute);
  private readonly analyses = inject(AnalysesApi);
  private readonly state = inject(PlanningStateService);
  private readonly journees = inject(JourneesApi);
  private readonly validations = inject(ValidationsStore);
  private readonly fil = inject(FilEditionStore);
  private readonly dialog = inject(MatDialog);
  private readonly injector = inject(Injector);
  protected readonly lectureSeule = inject(SessionStore).lectureSeule;

  /** The rendering of the planning, kept in `?vue=` as the Planning page keeps its own. */
  protected readonly vue = ongletHote<VueJour>(readVue, 'personne', undefined, 'vue');

  private readonly cle = toSignal(this.route.paramMap, { requireSync: true });
  private readonly cleJour = computed(() => this.cle().get('date') ?? '');

  private readonly lecture = resource({
    loader: async () => {
      void this.validations.reload();
      return chargerDonnees(this.analyses, this.state);
    },
  });
  protected readonly donnees = retainedValue(this.lecture);
  protected readonly chargement = this.lecture.isLoading;
  protected readonly erreur = errorText(this.lecture);
  protected readonly message = signal('');
  protected readonly planning = computed(() => this.donnees()?.planning ?? null);

  protected readonly ligne = computed(() => {
    const donnees = this.donnees();
    if (!donnees) {
      return null;
    }
    return (
      lignesJours(donnees.planning.postes, donnees.pauses, this.validations.etats()).find(
        (candidat) => candidat.jour.key === this.cleJour(),
      ) ?? null
    );
  });

  protected readonly libelle = libelleJourLong;
  protected readonly etat = etatLabel;
  protected readonly icone = etatIcon;
  protected readonly heure = formatHeure;

  /** Hours worked that day, from the seats held: « 410 h ». */
  protected readonly heures = computed(() => {
    const jour = this.ligne()?.jour.jour;
    const postes = this.planning()?.postes ?? [];
    const minutes = postes
      .filter((poste) => poste.creneau?.jour === jour && poste.animateur)
      .reduce((somme, poste) => {
        const { start, end } = seatHours(poste);
        const [h1, m1] = start.split(':').map(Number);
        const [h2, m2] = end.split(':').map(Number);
        const fin = h2 * 60 + m2 === 0 ? 1440 : h2 * 60 + m2;
        return somme + Math.max(0, fin - (h1 * 60 + m1));
      }, 0);
    return $localize`:@@relireJour.heures:${Math.round(minutes / 60)}:heures: h`;
  });

  /** The empty seats and the breaks nobody relieves: what the day owes a decision on. */
  protected readonly points = computed<Point[]>(() => {
    const ligne = this.ligne();
    const donnees = this.donnees();
    if (!ligne || !donnees) {
      return [];
    }
    const postes = donnees.planning.postes ?? [];
    const continuees = continuedSeatIds(postes);
    const points: Point[] = [];
    for (const poste of postes) {
      if (poste.creneau?.jour !== ligne.jour.jour || poste.animateur || continuees.has(poste.id)) {
        continue;
      }
      const { start, end } = seatHours(poste);
      points.push({
        id: `vide-${poste.id}`,
        gravite: 'bad',
        texte: $localize`:@@relireJour.point.vide:poste vide`,
        detail: `${poste.stand?.nom ?? ''}, ${start}–${end}`,
        demande: { posteId: poste.id },
      });
    }
    for (const journee of donnees.pauses?.journees ?? []) {
      if (journee.jour !== ligne.jour.jour) {
        continue;
      }
      for (const sequence of journee.sequences) {
        for (const pause of sequence.pausesDues.filter((due) => !due.relaisDisponible)) {
          points.push({
            id: `pause-${journee.animateurId}-${pause.debut}-${pause.standId}`,
            gravite: 'warn',
            texte: $localize`:@@relireJour.point.pause:pause sans relais`,
            detail: `${pause.standNom}, ${formatHeure(pause.debut)}–${formatHeure(pause.fin)}`,
            demande:
              pause.creneauId == null
                ? null
                : {
                    creneauId: pause.creneauId,
                    standId: pause.standId,
                    animateurId: journee.animateurId,
                  },
            route: '/diagnostic',
            queryParams: { onglet: 'repas-pauses', jour: ligne.jour.date ?? '' },
          });
        }
      }
    }
    return points;
  });

  /** What moved since the last publication (or the last solve, when none was published). */
  private readonly delta = resource({
    params: () => this.ligne()?.jour.date ?? undefined,
    loader: ({ params }) => this.journees.changements(params),
  });
  protected readonly changements = computed(() =>
    this.delta.hasValue() ? this.delta.value() : null,
  );

  protected readonly lignesRail = signal<RailVue>('tous');
  protected readonly instantCarte = signal<number | null>(null);
  protected readonly chargeCarte = signal<PorteeCharge>('jour');

  /* The seat panel, on the right. */
  protected readonly siegeId = signal<string | null>(null);
  protected readonly siegeOuvert = computed(
    () => this.siegeId() !== null && this.planning() !== null,
  );
  private opener: HTMLElement | null = null;

  protected ouvrirSiege(demande: SeatRequest): void {
    const poste = resolveSeat(this.planning()?.postes ?? [], demande);
    if (!poste) {
      this.message.set(
        $localize`:@@journee.siege.absent:Ce siège n'est plus dans le planning affiché : actualisez la journée.`,
      );
      return;
    }
    this.message.set('');
    const actif = document.activeElement;
    this.opener = actif instanceof HTMLElement ? actif : null;
    this.siegeId.set(poste.id);
  }

  protected fermerSiege(): void {
    this.siegeId.set(null);
    const opener = this.opener;
    this.opener = null;
    if (opener?.isConnected) {
      afterNextRender(() => opener.focus(), { injector: this.injector });
    }
  }

  /** A gesture of the panel moved the plan: read it again, and the day's counts with it. */
  protected async recharger(): Promise<void> {
    this.state.set(null);
    this.lecture.reload();
    this.delta.reload();
    await this.fil.reload();
  }

  /** « Marquer relue » and « Figer » are the two answers of one dialog: the prerequisites and the comment come with them. */
  protected ouvrirRelecture(): void {
    const date = this.ligne()?.jour.date;
    if (!date) {
      return;
    }
    const data: RelectureDialogData = { jour: date, filtre: false };
    this.dialog
      .open<RelectureDialog, RelectureDialogData, string>(RelectureDialog, {
        data,
        width: '36rem',
        autoFocus: 'first-tabbable',
      })
      .afterClosed()
      .subscribe((message) => {
        if (message) {
          this.message.set(message);
        }
        void this.validations.reload();
        void this.fil.reload();
      });
  }
}
