import { DecimalPipe, formatNumber } from '@angular/common';
import {
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
  viewChild,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  Injector,
  LOCALE_ID,
  OnInit,
  ViewEncapsulation,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { AnalysesApi } from '../../core/api/analyses-api';
import { RealiseApi } from '../../core/api/realise-api';
import {
  CelluleMarge,
  CompetenceStaffing,
  JourStaffing,
  SemaineStaffing,
  StaffingSummary,
  StaffingVerification,
  TypologieStaffing,
} from '../../core/models';
import { errorMessage } from '../../core/error-message';
import { errorText, retainedValue } from '../../core/resource-state';
import { reglagesAvances } from '../../core/reglages-avances';
import { consumeQueryParam } from '../../core/view-query-params';
import { ReglagesAvancesToggle } from '../../shared/reglages-avances';
import { intlLocale } from '../../core/locale';
import { StatusMessage } from '../../shared/status-message';
import { SolverVolumetry } from '../solver/solver-volumetry';
import { BesoinTypologie } from './besoin-typologie';
import { StaffingWhatIf } from './what-if';
import { libelleTranche, NiveauMarge, niveauMarge, signe } from '../marge/marge';
import { MarginBeforeGrid } from '../marge/margin-before-grid';
import { teamLabel } from './verification';
import { mesurePrecedente, pourcentage, resumePrecedent } from '../realise/mesure';

/** The tightest timeslot of one day before a solve, as the per-day table prints it. */
export interface MargeJour {
  label: string;
  tranche: string;
  niveau: NiveauMarge;
}

/** `-2` at `18:00-22:00`: the tightest cell of one day, from the « avant » margin. */
export function margeJour(cellule: CelluleMarge | null | undefined): MargeJour | null {
  return cellule
    ? {
        label: signe(cellule.marge),
        tranche: libelleTranche(cellule.debut, cellule.fin),
        niveau: niveauMarge(cellule.marge),
      }
    : null;
}

/** The `section` values of a landing, and the element each one scrolls to. */
const SECTION_IDS = {
  typologie: 'besoin-par-typologie',
  volumetrie: 'besoin-volumetrie',
} as const;

/**
 * Staffing-need calculator: how many animateurs the stands and créneaux
 * currently configured require at a minimum, before any animateur is entered.
 *
 * Everything is computed server-side (`GET /api/staffing`) on the very seats a
 * solve would have to fill. This page used to compute it in the browser from
 * `effectifMin` × open stands × créneaux, which ignored recurring horaires
 * (every stand counted open around the clock) and counted overlapping relay
 * vacations several times over — on a real 16-day edition it announced more
 * than 1500 animateurs for an event staffed by 153. See `StaffingAnalyzer` on the
 * backend for the methodology and its limits.
 *
 * The second section reads the same payload per game category — the bottleneck
 * view: which typologie the referential is short of specialists on. It
 * lives here rather than on a route of its own because it is the same question,
 * the same computation and the same seats, split one level finer.
 *
 * A polyvalent counts as a specialist only where they declared the competence,
 * and shows up apart as a reinforcement everywhere else — the same asymmetry
 * the "le polyvalent est un renfort, jamais un spécialiste" decision settles for the
 * fragilité screen, so two neighbouring screens do not answer the same question
 * two different ways.
 *
 * Every figure leads to the screen that changes it: a bound to the opening
 * hours or the legal settings it is proved on, a day to its stands' hours. The
 * « avant » margin — who has not declared the date unavailable, minus the seats
 * — is a column of the per-day table, its grid one fold below, followed by the plan read by
 * typologie (the « Par typologie » of the Planning page) and the problem's
 * volumetry (`section=typologie|volumetrie` scrolls to one once the figures
 * above it are on screen, then leaves the address). « À former » is a section
 * of the Risques tab.
 */
@Component({
  selector: 'app-staffing-page',
  imports: [
    StatusMessage,
    BesoinTypologie,
    StaffingWhatIf,
    SolverVolumetry,
    ReglagesAvancesToggle,
    RouterLink,
    FormsModule,
    MatButtonModule,
    MatCardModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    MatTooltipModule,
    DecimalPipe,
    MarginBeforeGrid,
  ],
  templateUrl: './staffing-page.html',
  // The margin's scale colours its column here as it does its grid.
  styleUrls: ['./staffing-page.css', '../marge/marge.css'],
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StaffingPage implements OnInit {
  /**
   * False when the Diagnostic page hosts this screen as one of its tabs: the
   * page then carries the title, and a second heading would only repeat it.
   */
  readonly entete = input(true);

  protected readonly columns = [
    'jour',
    'standsOuverts',
    'sieges',
    'heures',
    'picSimultane',
    'picAvecPause',
    'minimumJour',
    'majeursRequis',
    'absentsMax',
    'marge',
    'horaires',
  ];
  protected readonly semaineColumns = ['semaine', 'joursPersonne', 'budget', 'declarees'];
  /** The specialists and the shortfall only once somebody is entered: before, the minimum is the recruitment brief. */
  protected readonly competenceColumns = computed(() =>
    (this.competence()?.animateursTotal ?? 0) > 0
      ? ['typologie', 'sieges', 'minimumTotal', 'specialistes', 'manque']
      : ['typologie', 'sieges', 'minimumTotal'],
  );
  private readonly analysesApi = inject(AnalysesApi);
  private readonly realiseApi = inject(RealiseApi);

  /**
   * The previous edition's realised measure, shown beside each game category
   * for information only: nothing on this tab reads it, and a failed read
   * shows nothing rather than an error.
   */
  private readonly precedenteResource = resource({
    loader: () => this.realiseApi.previousEdition(),
  });
  protected readonly precedente = computed(() => {
    const mesure =
      this.precedenteResource.status() === 'error' ? null : this.precedenteResource.value();
    return mesure?.available ? mesure : null;
  });
  /**
   * The need against the past editions, for information: the game categories
   * less well staffed than before and the absence margin. A failed read shows
   * nothing rather than an error — it decides nothing on this tab.
   */
  private readonly historiqueResource = resource({
    loader: () => this.analysesApi.staffingHistory(),
  });
  protected readonly historique = computed(() =>
    this.historiqueResource.status() === 'error' ? null : (this.historiqueResource.value() ?? null),
  );
  /** The banner over the game categories when one of them is a quarter below its past editions or worse. */
  protected readonly bandeauHistorique = computed(() => {
    const count = this.historique()?.typologiesEnRetrait ?? 0;
    return count > 0
      ? $localize`:@@staffing.historique.bandeau:Pour information : ${count}:count: typologie(s) moins bien dotée(s) que lors des éditions passées (colonne « vs historique »). Rien n'empêche de calculer.`
      : '';
  });
  /** The absence margin of the past editions, beside the minimum it never changes; `null` without history. */
  protected readonly margeAbsence = computed(() => {
    const absence = this.historique()?.absence;
    return absence?.tauxMedian != null && absence.effectifSuggere != null
      ? {
          effectif: absence.effectifSuggere,
          libelle: $localize`:@@staffing.historique.marge:avec la marge d'absence des éditions passées (${pourcentage(absence.tauxMedian)}:taux:)`,
          titre: $localize`:@@staffing.historique.marge.titre:Médiane des taux d'absence de ${absence.editions.join(', ')}:editions: ; le minimum retenu n'en est pas modifié.`,
        }
      : null;
  });

  /** The game category table's columns: the history's always, the previous edition's last when there is one. */
  protected readonly colonnesTypologie = computed(() => {
    const colonnes = this.historique()
      ? [...this.competenceColumns(), 'historique']
      : this.competenceColumns();
    return this.precedente() ? [...colonnes, 'precedente'] : colonnes;
  });

  /** Read when the screen opens: nothing here changes without a new solve or a referential edit. */
  private readonly staffing = resource({ loader: () => this.analysesApi.staffing() });
  protected readonly summary = retainedValue(this.staffing);
  protected readonly loading = this.staffing.isLoading;
  protected readonly error = errorText(this.staffing);

  /** The margin before any solve: a column of the per-day table, and the grid behind it. */
  private readonly margin = resource({ loader: () => this.analysesApi.margin('AVANT') });
  protected readonly rapportMarge = retainedValue(this.margin);
  /** ISO date → the tightest timeslot of that day; a day the margin does not know gets a dash. */
  protected readonly marginByDay = computed(
    () =>
      new Map(
        (this.rapportMarge()?.jours ?? []).map((jour) => [jour.date, margeJour(jour.pireCellule)]),
      ),
  );

  private readonly injector = inject(Injector);
  /** The plan by typologie sits above the volumetry: its rows push it down while it loads. */
  private readonly typologieSection = viewChild(BesoinTypologie);
  private readonly locale = inject(LOCALE_ID);

  /** The last check of the floor by a solve, running or finished; `null` before any. */
  protected readonly verification = signal<StaffingVerification | null>(null);
  /** The adults typed in; `null` checks the floor the summary shows, less the minors. */
  protected readonly adultsToCheck = signal<number | null>(null);
  /** The minors typed in, aged sixteen on the first day; `null` for none. */
  protected readonly minorsToCheck = signal<number | null>(null);
  /** The time the solve is given at most, in seconds; `null` for the server's default. */
  protected readonly secondsToCheck = signal<number | null>(null);
  /** The default (ADR 0098): the exact bound shows at once, a solve of a made-up team confirms; unticked, the bound alone answers. */
  protected readonly byCalculation = signal(true);
  protected readonly avance = reglagesAvances();
  protected readonly verificationErreur = signal('');
  /** Raised from the click to the server's answer: a double click cannot start two checks. */
  protected readonly verificationEnvoi = signal(false);
  protected readonly verificationRunning = computed(() => this.verification()?.etat === 'EN_COURS');
  private pollTimer: ReturnType<typeof setTimeout> | undefined;
  /** Set when the screen is left: a read still in flight then schedules nothing more. */
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      clearTimeout(this.pollTimer);
    });
    // `?onglet=besoin&section=…` lands on a section below the figures:
    // the plan by typologie or the volumetry. A landing, not a
    // view: obeyed once, then dropped from the address, so coming back to the
    // tab does not scroll again.
    consumeQueryParam('section', (section) =>
      section === 'typologie' || section === 'volumetrie'
        ? this.scrollToSectionOnceLoaded(SECTION_IDS[section])
        : undefined,
    );
  }

  /** Reads the edition's last check once the screen is up, and follows it if it still runs. */
  ngOnInit(): void {
    void this.readVerification();
  }

  /**
   * Scrolls to a section once the three tables above it have their figures: the
   * section starts where they end, and scrolling while they still load lands
   * on what they push down a moment later.
   */
  private scrollToSectionOnceLoaded(id: string): Promise<void> {
    return new Promise((resolve) => {
      const loaded = effect(
        () => {
          const typologie = this.typologieSection();
          if (
            this.staffing.isLoading() ||
            this.margin.isLoading() ||
            !typologie ||
            typologie.loading()
          ) {
            return;
          }
          loaded.destroy();
          afterNextRender(
            () => {
              document.getElementById(id)?.scrollIntoView({ block: 'start' });
              resolve();
            },
            { injector: this.injector },
          );
        },
        { injector: this.injector },
      );
    });
  }

  /**
   * What one animateur may work during the week the workload bound was proved
   * on. Read straight from the payload: it used to be a browser-side division
   * of an event-wide capacity by the number of weeks, which only ever
   * reconstructed the weekly ceiling and hid the fact that a week the event
   * barely touches offers far less than it.
   */
  protected readonly heuresParSemaine = computed(
    () => this.summary()?.capaciteHeuresParAnimateur ?? 0,
  );

  /** Hours the busiest week has to cover — the numerator of the workload bound. */
  protected readonly heuresSemaineCritique = computed(
    () => this.summary()?.semaineCritique?.heures ?? 0,
  );

  /**
   * The projection line, shown only when it says something the bounds do not:
   * an availability nobody declared cannot be projected, and a projection
   * equal to the floor would only repeat it.
   */
  protected readonly projectionLabel = computed(() => {
    const summary = this.summary();
    if (
      !summary?.indisponibilitesDeclarees ||
      summary.minimumAvecIndisponibilites <= summary.minimumTotal
    ) {
      return '';
    }
    const projete = summary.minimumAvecIndisponibilites;
    const minimum = summary.minimumTotal;
    return $localize`:@@staffing.projection.description:Avec les indisponibilités déclarées, il faudrait ${projete}:projete: personnes pour un besoin de ${minimum}:minimum: — une projection, pas une borne : les recrues à venir sont supposées aussi souvent indisponibles.`;
  });

  protected readonly competence = computed<CompetenceStaffing | null>(
    () => this.summary()?.parCompetence ?? null,
  );

  /**
   * Which of the two referentials the seats are built from is still empty,
   * named — the server used to answer an all-zero summary for a missing stand,
   * a missing créneau and a missing animateur alike, and the screen blamed the
   * créneaux every time. A missing animateur is not listed here: the bounds
   * above are proven without one, and the bottleneck card says it.
   */
  protected readonly referentielsManquantsLabel = computed(() => {
    const manquants = this.summary()?.referentielsManquants ?? [];
    const phrases: string[] = [];
    if (manquants.includes('STANDS')) {
      phrases.push(
        $localize`:@@staffing.noStands:Aucun stand saisi pour le moment : sans stand, il n'y a aucun siège à pourvoir.`,
      );
    }
    if (manquants.includes('CRENEAUX')) {
      phrases.push(
        $localize`:@@staffing.noCreneaux:Aucun créneau saisi pour le moment : sans créneau, il n'y a aucun siège à pourvoir.`,
      );
    }
    return phrases.join(' ');
  });

  /**
   * How the shared polyvalent reserve reads against the shortfalls — an
   * indication, never a recruitment figure: a polyvalent covers any typologie
   * but only one seat at a time.
   */
  protected readonly reserveLabel = computed(() => {
    const competence = this.competence();
    if (!competence) {
      return '';
    }
    const polyvalents = competence.polyvalents;
    const manque = competence.manqueTotal;
    const manqueRenforts = competence.manquePolyvalents;
    if (manqueRenforts > 0) {
      // The reserve cannot be offered against its own shortage: the pool that
      // just came up short IS the pool of reinforcements.
      return $localize`:@@staffing.competence.shortfallOnReserve:${manque}:manque: places de plus que de spécialistes sur les typologies ci-dessous, dont ${manqueRenforts}:renforts: sur la typologie polyvalente elle-même : ce vivier est celui des renforts, rien ne peut absorber celui-là.`;
    }
    if (manque === 0) {
      return polyvalents === 0
        ? $localize`:@@staffing.competence.noBottleneck:Aucun goulot : chaque typologie compte au moins autant de spécialistes que sa borne.`
        : $localize`:@@staffing.competence.noBottleneckWithReserve:Aucun goulot : chaque typologie compte au moins autant de spécialistes que sa borne, et ${polyvalents}:reserve: polyvalents restent mobilisables en renfort sur n'importe laquelle.`;
    }
    if (!competence.typologiePolyvalenteDefinie) {
      // A reserve of zero because no typologie carries the polyvalent flag is not a
      // shortage of backup: there is no such notion in this référentiel.
      return $localize`:@@staffing.competence.shortfallWithoutPolyvalent:${manque}:manque: places de plus que de spécialistes sur les typologies ci-dessous. Aucune typologie n'est marquée « polyvalente » : il n'existe aucun renfort pour les absorber.`;
    }
    if (manque <= polyvalents) {
      return $localize`:@@staffing.competence.absorbable:${manque}:manque: places de plus que de spécialistes, cumulées sur les typologies ci-dessous. Les ${polyvalents}:reserve: polyvalents peuvent y répondre en renfort, mais chacun ne couvre qu'un siège à la fois.`;
    }
    return $localize`:@@staffing.competence.shortfall:${manque}:manque: places de plus que de spécialistes, cumulées sur les typologies ci-dessous, pour seulement ${polyvalents}:reserve: polyvalents en renfort : la réserve est plus mince que le cumul des manques.`;
  });

  protected readonly siegesNonAttribuesLabel = computed(() => {
    const sieges = this.competence()?.siegesNonAttribues ?? 0;
    return $localize`:@@staffing.competence.unattributed:${sieges}:count: sièges appartiennent à des stands proposant plusieurs typologies : l'un ou l'autre vivier peut les tenir, donc aucune typologie ne les revendique ici.`;
  });

  /**
   * The opposite of the line above, and a far louder one: a stand declaring no
   * typologie at all can only be held by a polyvalent — and by nobody when the
   * referential marks none.
   */
  protected readonly siegesReservesLabel = computed(() => {
    const competence = this.competence();
    const sieges = competence?.siegesReservesAuxPolyvalents ?? 0;
    return competence?.typologiePolyvalenteDefinie
      ? $localize`:@@staffing.competence.polyvalentsOnly:${sieges}:count: sièges appartiennent à des stands ne proposant aucune typologie : seuls les polyvalents peuvent les tenir, ils sont donc comptés dans la ligne de la typologie polyvalente.`
      : $localize`:@@staffing.competence.nobodyEligible:${sieges}:count: sièges appartiennent à des stands sans typologie, et aucune typologie n'est marquée « polyvalente » : personne ne peut les tenir. Renseignez la typologie de ces stands.`;
  });

  /** This game category against its past editions: the gap in %, « pas d'historique » without two of them. */
  protected historyFor(ligne: TypologieStaffing): {
    ecart: string;
    titre: string;
    alerte: boolean;
  } {
    const histoire = this.historique()?.parTypologie.find((h) => h.typologie === ligne.typologie);
    if (histoire?.ecart == null || histoire.ratioReference == null) {
      return {
        ecart: $localize`:@@staffing.historique.aucun:pas d'historique`,
        titre: $localize`:@@staffing.historique.aucun.titre:Moins de deux éditions passées documentent cette typologie.`,
        alerte: false,
      };
    }
    const format = new Intl.NumberFormat(intlLocale(), {
      style: 'percent',
      maximumFractionDigits: 0,
      signDisplay: 'exceptZero',
    });
    const perTenHours = (ratio: number) =>
      new Intl.NumberFormat(intlLocale(), { maximumFractionDigits: 1 }).format(ratio * 10);
    return {
      ecart: format.format(histoire.ecart),
      titre: $localize`:@@staffing.historique.titre:${perTenHours(histoire.ratio)}:courant: compétent(s) pour 10 h à pourvoir, contre ${perTenHours(histoire.ratioReference)}:reference: en médiane sur ${histoire.editionsReference.join(', ')}:editions:`,
      alerte: histoire.alerte,
    };
  }

  /** The previous edition's absence rate and lost hours on this game category, « — » without one. */
  protected previousFor(ligne: TypologieStaffing): string {
    const mesure = mesurePrecedente(this.precedente(), ligne.typologie, ligne.label);
    return mesure ? resumePrecedent(mesure.counts) : '—';
  }

  /**
   * On the icon itself rather than in the template: `MatIcon` sets its own
   * `aria-hidden`, which drops the tooltip's `aria-describedby` — the label
   * has to be carried explicitly. Same trap as the shell's icon buttons.
   */
  protected readonly polyvalentTooltip = $localize`:@@staffing.competence.polyvalentTooltip:Typologie des polyvalents : ils peuvent tenir n'importe quel stand, mais ne comptent comme spécialistes que dans les compétences qu'ils déclarent.`;

  protected jourCritiqueLabel(jour: JourStaffing): string {
    const date = jour.date;
    const numero = jour.jour;
    const standsOuverts = jour.standsOuverts;
    return $localize`:@@staffing.busiestDay:Journée la plus chargée : J${numero}:jour: · ${date}:date: (${standsOuverts}:count: stands ouverts)`;
  }

  /** True for the bound that set the retained minimum, highlighted in the list. */
  protected estBorneRetenue(borne: StaffingSummary['borneRetenue']): boolean {
    return this.summary()?.borneRetenue === borne;
  }

  /** Days one animateur may work in an ISO week — six, art. L3132-1. */
  protected joursTravaillesMax(): number {
    return this.summary()?.joursTravaillesMaxParSemaine ?? 0;
  }

  /** The ISO week both weekly bounds were proved on, named for the reader. */
  protected semaineCritiqueLabel(): string {
    const semaine = this.summary()?.semaineCritique;
    if (!semaine) {
      return '';
    }
    const label = semaine.semaine;
    const jours = semaine.jours;
    const joursTravaillables = semaine.joursTravaillables;
    return $localize`:@@staffing.criticalWeek:Semaine la plus chargée : ${label}:semaine: · ${jours}:jours: jours d'événement, dont ${joursTravaillables}:travaillables: travaillables par personne`;
  }

  /** A typologie whose bound exceeds the animateurs declaring it: the bottleneck. */
  protected estGoulot(ligne: TypologieStaffing): boolean {
    return ligne.manque > 0;
  }

  /** The cap on days in a row the floor was proved under, named; empty when the hard rule is off. */
  protected readonly consecutiveCapLabel = computed(() => {
    const cap = this.summary()?.joursConsecutifsMax;
    return cap
      ? $localize`:@@staffing.sequenceBound.cap:et au plus ${cap}:plafond: jours d'affilée`
      : $localize`:@@staffing.sequenceBound.noCap:sans plafond obligatoire de jours d'affilée`;
  });

  /**
   * How many typologies each recruit carries on average for the floor to be
   * reachable at all — said only when the rows add up to more than the floor.
   */
  protected readonly cumulLabel = computed(() => {
    const summary = this.summary();
    const cumul = summary?.parCompetence.planchersCumules ?? 0;
    const minimum = summary?.minimumTotal ?? 0;
    if (minimum <= 0 || cumul <= minimum) {
      return '';
    }
    const moyenne = formatNumber(cumul / minimum, this.locale, '1.0-1');
    return $localize`:@@staffing.competence.cumul:Sans personne qui cumule deux typologies, il faudrait ${cumul}:cumul: personnes. Pour s'en tenir à ${minimum}:minimum:, chaque recrue doit en porter ${moyenne}:moyenne: en moyenne.`;
  });

  /** A week whose declared days off exceed what it can absorb. */
  protected isWeekOverBudget(semaine: SemaineStaffing): boolean {
    return semaine.indisponibilitesAuDela > semaine.budgetIndisponibilites;
  }

  /** A day where more people declared themselves off than the day can spare. */
  protected isDayOverTolerance(jour: JourStaffing): boolean {
    const total = this.summary()?.parCompetence.animateursTotal ?? 0;
    return total > 0 && total - jour.disponibles > jour.absentsMax;
  }

  protected setAdults(valeur: FigureInput): void {
    this.adultsToCheck.set(readFigure(valeur));
  }

  protected setMinors(valeur: FigureInput): void {
    this.minorsToCheck.set(readFigure(valeur));
  }

  protected setSeconds(valeur: FigureInput): void {
    this.secondsToCheck.set(readFigure(valeur));
  }

  protected async lancerVerification(): Promise<void> {
    if (this.verificationEnvoi()) {
      return;
    }
    this.verificationEnvoi.set(true);
    this.verificationErreur.set('');
    try {
      this.verification.set(
        await this.analysesApi.verifyStaffing({
          majeurs: this.adultsToCheck(),
          mineurs: this.minorsToCheck(),
          dureeSecondes: this.secondsToCheck(),
          calcul: this.byCalculation(),
        }),
      );
      this.schedulePoll();
    } catch (error) {
      this.verificationErreur.set(errorMessage(error));
    } finally {
      this.verificationEnvoi.set(false);
    }
  }

  /**
   * What an empty « Majeurs » field means, as the server reads it: the floor
   * less the minors typed in, so the team checked is the floor and not more.
   */
  protected readonly adultsPlaceholder = computed(() => {
    const floor = this.summary()?.minimumTotal ?? 0;
    return `${Math.max(floor - (this.minorsToCheck() ?? 0), 0)}`;
  });

  /** Who the running check staffs the seats with. */
  protected readonly verificationTeam = computed(() => {
    const verification = this.verification();
    return verification ? teamLabel(verification) : '';
  });

  /** The hard rules the best plan still breaks, as the result names them. */
  protected readonly verificationLabel = computed(() => {
    const verification = this.verification();
    if (!verification || verification.etat === 'EN_COURS') {
      return '';
    }
    if (verification.etat === 'ECHEC') {
      return verification.erreur ?? '';
    }
    const team = teamLabel(verification);
    if (verification.methode === 'BORNE') {
      const minimum = verification.minimum ?? 0;
      return verification.realisable
        ? $localize`:@@staffing.verification.borneOk:Avec ${team}:equipe:, le minimum exact (au moins ${minimum}:minimum: personnes) est atteint. C'est une condition nécessaire : seul un calcul confirme qu'un plan existe.`
        : $localize`:@@staffing.verification.borneKo:Avec ${team}:equipe:, le minimum exact est de ${minimum}:minimum: personnes : l'effectif ne suffit pas.`;
    }
    const duree = verification.dureeSecondes ?? 0;
    if (verification.realisable) {
      return $localize`:@@staffing.verification.ok:Avec ${team}:equipe:, tous les sièges sont pourvus sans enfreindre aucune règle obligatoire (calcul de ${duree}:duree: s).`;
    }
    const vides = verification.siegesNonPourvus ?? 0;
    return $localize`:@@staffing.verification.ko:Avec ${team}:equipe:, aucun plan complet trouvé en ${duree}:duree: s (${vides}:vides: sièges vides ou un écart à une règle obligatoire). Ce n'est pas une preuve : essayez avec plus de monde ou plus de temps.`;
  });

  /**
   * When the running check was started and the latest it can end — its start
   * plus the time it is given — as the clock reads them, so nobody watches
   * the bar without knowing when to come back.
   */
  protected readonly verificationHoraires = computed(() => {
    const verification = this.verification();
    if (verification?.etat !== 'EN_COURS') {
      return '';
    }
    const debut = new Date(verification.lanceeLe);
    const fin = new Date(debut.getTime() + verification.plafondSecondes * 1000);
    const format = { hour: '2-digit', minute: '2-digit' } as const;
    const commencee = debut.toLocaleTimeString(intlLocale(), format);
    const latestEnd = fin.toLocaleTimeString(intlLocale(), format);
    return $localize`:@@staffing.verification.horaires:Commencée à ${commencee}:debut: ; fin au plus tard à ${latestEnd}:fin:.`;
  });

  /**
   * Reads the edition's last check, then follows it while it runs. A read
   * that fails while the check runs is a hiccup, not its end: it says so and
   * tries again, instead of leaving the screen on a check that finished long ago.
   */
  private async readVerification(): Promise<void> {
    try {
      this.verification.set(await this.analysesApi.staffingVerification());
      this.verificationErreur.set('');
    } catch (error) {
      this.verificationErreur.set(errorMessage(error));
    }
    this.schedulePoll();
  }

  /** A check takes minutes: re-read every few seconds while it runs, and stop with the screen. */
  private schedulePoll(): void {
    clearTimeout(this.pollTimer);
    if (!this.destroyed && this.verification()?.etat === 'EN_COURS') {
      this.pollTimer = setTimeout(() => void this.readVerification(), 3000);
    }
  }
}

/** What a number field hands over: a figure, its text, or nothing. */
type FigureInput = number | string | null;

/** A figure typed in a number field, `null` when the field is empty or unreadable. */
function readFigure(valeur: FigureInput): number | null {
  const figure = valeur === null || valeur === '' ? null : Number(valeur);
  return figure !== null && Number.isFinite(figure) ? figure : null;
}
