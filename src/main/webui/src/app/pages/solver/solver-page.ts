import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  computed,
  effect,
  inject,
  linkedSignal,
  OnInit,
  signal,
  untracked,
  ViewEncapsulation,
} from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { focusApresSuppression } from '../../core/focus-apres-suppression';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { reglagesAvances } from '../../core/reglages-avances';
import { ReglagesAvancesToggle } from '../../shared/reglages-avances';
import { MachineCalculApi } from '../../core/api/machine-calcul-api';
import { MatDialog } from '@angular/material/dialog';
import { PlanningApi } from '../../core/api/planning-api';
import { libelleJour } from '../../core/horaire-stand';
import { intlLocale } from '../../core/locale';
import {
  CauseInfaisabilite,
  ChangementAffectation,
  FeasibilityReport,
  ImpactPublication,
  ImpactValidations,
  KeptReading,
  MachineCalcul,
  PerimetreReplanification,
  ScoreSentence,
  PlanningDiagnostic,
  PreviousPlan,
  Reamorcage,
  ReamorcageEffectue,
  ResultatSolveIncremental,
  StatistiquesIncremental,
} from '../../core/models';
import { PlanningResolutionStore } from '../../core/planning-resolution.store';
import { PlanningStateService } from '../../core/planning-state.service';
import { ProblemesStore } from '../../core/problemes.store';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { compareCodeUnits } from '../../core/string-order';
import {
  JobResults,
  SolverJobService,
  auteursLabel,
  extraireDiagnostic,
  extraireImpactPublication,
  extraireImpactValidations,
  extrairePlanPrecedent,
  extraireReamorcage,
  formatDuration,
} from '../../core/solver-job.service';
import { SolverSettingsService } from '../../core/solver-settings.service';
import { ValidationsStore } from '../../core/validations.store';
import { ValidationBanner } from '../../shared/validation-banner';
import { ConfirmService } from '../../shared/confirm-dialog';
import { ModifiedFormsRegistry } from '../../core/formulaires-modifies';
import { FeasibilityBanner, HardIssue } from '../../shared/feasibility-banner';
import { causesRestantesMessage } from '../../shared/feasibility-messages';
import { OutputPanel } from '../../shared/output-panel';
import { ProblemSummaryBanner } from '../../shared/problem-summary-banner';
import { StatusMessage } from '../../shared/status-message';
import { IncrementalResult } from './incremental-result';
import { ReplanificationData, ReplanificationDialog } from './replanification-dialog';
import { RouterLink } from '@angular/router';
import { EtatEditionStore } from '../../core/etat-edition.store';
import { ScoreCurveCard } from './score-curve-card';
import { SolveInputsCard } from './solve-inputs';
import { SolveRecap } from './solve-recap';
import { SolverQueue } from './solver-queue';
import { errorPrefix } from '../../core/error-message';
import { SessionStore } from '../../core/session.store';
import { VoirPlanningButton } from '../../shared/voir-planning-button';
import { consumeQueryParam } from '../../core/view-query-params';
import { PALETTE_ACTION_PARAM } from '../../core/keyboard-shortcuts';

/**
 * A constraint's raw score string looks like `-14hard/0medium/0soft`
 * ({@link https://timefold.ai HardMediumSoftScore#toString}); extracts the
 * leading hard component so still-violated hard rules can be picked out of a
 * {@link PlanningDiagnostic.contraintes} list, which (unlike `ConstraintView`
 * on the Contraintes page) doesn't carry the constraint's `niveau`.
 */
function hardPart(score: string): number {
  const match = /^(-?\d+)hard/.exec(score);
  return match ? Number(match[1]) : 0;
}

/** What the page says while its own solve runs. Called lazily: `$localize` only sees the loaded translation then. */
function submittedMessage(): string {
  return $localize`:@@solver.submitted:Calcul en cours sur le serveur ; le résultat sera analysé automatiquement. Vous pouvez continuer à naviguer.`;
}

/** Blocking causes spelled out in the confirmation before eliding: a wall of text is not read. */
const MAX_BLOQUANTES_CITEES = 3;

/**
 * The blocking causes as the confirmation's second paragraph. The server
 * already wrote each sentence, and already ranked them worst first; what is
 * decided here is how many of them a dialog can carry — the rest are counted,
 * and the Problèmes screen holds the full list.
 */
function detailCausesBloquantes(bloquantes: readonly CauseInfaisabilite[]): string {
  const citees = bloquantes
    .slice(0, MAX_BLOQUANTES_CITEES)
    .map((cause) => cause.message)
    .join(' ');
  const restantes = bloquantes.length - MAX_BLOQUANTES_CITEES;
  return restantes > 0 ? `${citees} ${causesRestantesMessage(restantes)}` : citees;
}

/**
 * « Calculer », a tab of the Planning page (the former Solveur page):
 * launches the background solve job and receives its result,
 * whoever started it. The server always analyzes the solve result as part of
 * the same job (see {@code SolverJobService.submitSolve} on the backend), so
 * there is no separate analyze action and no client-side chaining to keep in
 * sync. Seeding the database lives on the Data setup page, emptying it on the
 * Debug page.
 *
 * <p>An orchestrator: the queue, the score curve, the volumetry, the recap
 * and the incremental diff are each a component of their own next door; the
 * solve budget is set on « Paramètres › Calcul ». What stays here is what the result handler has to write, and the two
 * ways of launching a solve — « Calculer » and « Corriger », starting over
 * being a box of the first one's confirmation.</p>
 *
 * <p>The <b>diffusion</b> is no longer one of them (issue #320): exporting the
 * documents and publishing to the animateurs moved to « Export & publication »,
 * so this screen only solves. The link at the end of the page is the step
 * after, not a card of it.</p>
 */
@Component({
  selector: 'app-solver-page',
  imports: [
    ReglagesAvancesToggle,
    VoirPlanningButton,
    MatProgressBarModule,
    StatusMessage,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    FeasibilityBanner,
    ProblemSummaryBanner,
    OutputPanel,
    SolverQueue,
    ScoreCurveCard,
    IncrementalResult,
    SolveRecap,
    SolveInputsCard,
    ValidationBanner,
    RouterLink,
    MatButtonToggleModule,
  ],
  templateUrl: './solver-page.html',
  styleUrls: ['./solver.css', './replanification.css', './score-curve.css'],
  // Global by design (AGENTS.md): loaded with the route, unscoped like the partial it was.
  encapsulation: ViewEncapsulation.None,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SolverPage implements OnInit {
  /**
   * Where the solve runs, the compute machine, the score curve once the solve
   * is over and the volumetry: read when a solve surprises, folded otherwise.
   */
  protected readonly avance = reglagesAvances();

  protected readonly output = signal('');
  protected readonly feasibility = signal<FeasibilityReport | null>(null);
  protected readonly hardScore = signal<number | null>(null);
  /** Full score of the last solve, the half of the comparison of issue #274 that this page produced. */
  protected readonly score = signal<string | null>(null);
  /** The same score net of its floors (issue #495), for the recap. */
  protected readonly scoreHorsPlancher = signal<string | null>(null);
  /**
   * The reading of the solve that just landed here, comparison included; null
   * until one lands, and again once the plan it describes is no longer the
   * persisted one — the previous plan restored, or a newer stored analysis.
   */
  private readonly solveReading = signal<ScoreSentence[] | null>(null);
  /**
   * Which stored analysis the solve's reading stands for. The one on screen
   * when the solve landed is older (`before`); the first different one to
   * arrive is the solve's own (`bound`); any after that one supersedes the
   * reading, which then gives way to it.
   */
  private readingAnchor: { before: string | null; bound: boolean; own: string | null } | null =
    null;
  /**
   * What the recap reads out: the solve that just landed, or — on a visit
   * after it — the reading of the last stored analysis, which has no
   * comparison since « the plan before » no longer means anything.
   */
  protected readonly reading = computed(
    () => this.solveReading() ?? this.problemes.constraints()?.lecture ?? null,
  );
  protected readonly hardIssues = signal<HardIssue[]>([]);
  /** Bumped when a solve lands: « Ce calcul tiendra compte de » re-reads its counts. */
  protected readonly solvesLanded = signal(0);
  protected readonly arretEnCours = signal(false);

  /**
   * When this edition was last published, or null. The diffusion itself moved
   * to « Export & publication » (issue #320), but « Recommencer de zéro » still
   * has to warn that starting cold may disturb people already informed — so
   * the page keeps reading this one date, once, and nothing else of the
   * publication.
   */
  private readonly lastPublishedAt = signal<string | null>(null);

  /**
   * Result of the last incremental re-solve (issue #86), cleared as soon as a
   * full solve replaces the whole plan: the diff would then describe a
   * planning that no longer exists.
   */
  protected readonly incrementalStats = signal<StatistiquesIncremental | null>(null);
  protected readonly incrementalChangements = signal<ChangementAffectation[]>([]);
  private readonly confirmedMovedIds = signal<string[]>([]);
  /** Named from the referential on screen; an id it lost stays an id. */
  protected readonly incrementalConfirmedMoved = computed(() => {
    const byId = new Map(this.store.animateurs().map((each) => [each.id, each]));
    return this.confirmedMovedIds().map((id) => {
      const animateur = byId.get(id);
      return animateur ? `${animateur.prenom ?? ''} ${animateur.nom ?? ''}`.trim() : id;
    });
  });

  /**
   * What the last solve replaced (issue #274). A solve announcing only its own
   * score let an operator re-solve a good plan, read "0 hard" and leave with a
   * worse planning without ever being told; this is what makes the trade
   * legible. Null when there is nothing to compare against — first solve of an
   * edition, or a score that could not be established.
   */
  protected readonly planPrecedent = signal<PreviousPlan | null>(null);

  /* ----------------------------- Compute machine -- ---------------------------- */

  /** The worker of ADR 0086; null until read, and nothing of it shows unless `configured`. */
  protected readonly machine = signal<MachineCalcul | null>(null);
  protected readonly machineConfiguree = computed(() => this.machine()?.configured === true);
  protected readonly remoteByDefault = computed(() => this.machine()?.remoteByDefault ?? false);
  /** « Sur la machine de calcul » for the next full solve; follows the instance default until chosen. */
  protected readonly distant = linkedSignal(() => this.remoteByDefault());

  /** Where the running solve stands on the compute machine, said beside its state. */
  protected readonly etapeDistante = computed(() => {
    const job = this.jobs.activeJob();
    if (job?.remoteStage === 'PREPARING') {
      return $localize`:@@solver.distant.preparation:Préparation de la machine de calcul… le temps de calcul ne court pas encore.`;
    }
    return job?.remote
      ? $localize`:@@solver.distant.calcul:Calcul en cours sur la machine de calcul.`
      : '';
  });

  private readonly etatEdition = inject(EtatEditionStore);
  /**
   * A game category less well staffed than in the past editions, read from the
   * edition's state the shell already loads: a reminder, never a question asked
   * before the solve.
   */
  protected readonly rappelHistorique = computed(() => {
    const count = this.etatEdition.etat()?.besoin.typologiesEnRetrait ?? 0;
    return count > 0
      ? $localize`:@@solver.historique.rappel:Pour information : ${count}:count: typologie(s) moins bien dotée(s) que lors des éditions passées.`
      : null;
  });

  /** Said under « Calculer le planning »: the instance's ceiling, so nobody waits in front of the screen. */
  protected readonly dureeAnnoncee = computed(() => {
    const minutes = Math.max(1, Math.ceil(this.solverSettings.secondsLimit() / 60));
    return $localize`:@@solver.duree.annonce:Jusqu'à ${minutes}:minutes: min ; vous pouvez travailler ailleurs, vous serez prévenu à la fin.`;
  });

  /** Who launched and who stopped the last run, said with its result. */
  protected readonly auteursDernierCalcul = signal('');

  /** Raised from the click to the server's answer: a double click cannot plan the same run twice. */
  protected readonly lancement = signal(false);

  /** The server-side lock, not a local flag: it also covers other browsers. */
  protected readonly solverBusy = computed(() => this.jobs.solverBusy());

  /**
   * What « Réglages avancés » unfolds here: where to compute (an instance with
   * a machine) and the score curve once a run is over (the card draws nothing
   * without a curve). Neither: no button.
   */
  protected readonly avanceUtile = computed(
    () =>
      this.machineConfiguree() || (!this.solverBusy() && this.jobs.scoreTraceEdition() !== null),
  );

  /**
   * The two solve buttons say what the click will actually do. While the
   * solver is busy they plan the run instead of being greyed out — the whole
   * point being to prepare the next edition without waiting in front of the
   * screen.
   */
  protected readonly libelleSolve = computed(() =>
    this.solverBusy()
      ? $localize`:@@solver.planifierSolve:Planifier le calcul`
      : $localize`:@@solver.solve:Calculer le planning`,
  );
  protected readonly libelleIncremental = computed(() =>
    this.solverBusy()
      ? $localize`:@@solver.planifierIncremental:Planifier la correction`
      : $localize`:@@solver.incremental:Corriger après un changement`,
  );

  /* ------------------------------ Point de départ ----------------------------- */

  /**
   * Seats the persisted plan holds — what « Calculer le planning » will start
   * from (issue #174). Read from the server, not derived from the last job of
   * this browser: a plan solved from another tab, restored from a snapshot, or
   * imported is a starting point too.
   */
  protected readonly affectationsEnregistrees = signal<number | null>(null);

  /**
   * True when a plan exists to start from: what makes « Recommencer de zéro »
   * a choice at all, and the relecture banner worth showing.
   */
  protected readonly planEnregistre = computed(() => (this.affectationsEnregistrees() ?? 0) > 0);

  /** Under the buttons: where the next calculation starts, said before the click rather than after. */
  protected readonly pointDeDepart = computed(() => {
    const affectations = this.affectationsEnregistrees();
    if (affectations === null) {
      return '';
    }
    if (affectations === 0) {
      return $localize`:@@solver.depart.aucun:Aucun plan enregistré : le calcul part de zéro.`;
    }
    const resoluLe = this.resolution.resolution()?.resoluLe;
    const quand = resoluLe ? new Date(resoluLe).toLocaleString(intlLocale()) : '';
    return quand
      ? $localize`:@@solver.depart.planDate:« Calculer le planning » repart du plan enregistré le ${quand}:date: (${affectations}:count: affectations) ; les verrouillages et le passé figé sont respectés.`
      : $localize`:@@solver.depart.plan:« Calculer le planning » repart du plan enregistré (${affectations}:count: affectations) ; les verrouillages et le passé figé sont respectés.`;
  });

  /** Where the last finished full solve started from, for the recap. */
  protected readonly reamorcageEffectue = signal<ReamorcageEffectue | null>(null);

  /** Whom the last finished solve would disturb, against the published plan. */
  protected readonly impactPublication = signal<ImpactPublication | null>(null);

  /** The readings the last finished solve withdrew, when it withdrew any. */
  protected readonly impactValidations = signal<ImpactValidations | null>(null);

  /**
   * "Fin estimée" of the run in progress: its start time plus the duration it
   * was submitted with. An upper bound — the solver stops earlier when its
   * unimproved-seconds budget runs out, and anyone can stop it by hand.
   * Empty when nothing runs, or when the server reported no limit for it.
   */
  protected readonly estimatedEnd = computed(() => {
    const end = this.jobs.estimatedEndMs();
    return end === null ? '' : new Date(end).toLocaleTimeString(intlLocale());
  });
  protected readonly estimatedRemaining = computed(() => {
    const remaining = this.jobs.remainingSeconds();
    return remaining === null ? '' : formatDuration(remaining);
  });

  /** Completion time of the most recent finished solve job, if any has ever run. */
  protected readonly lastRunAt = signal<string | null>(null);

  /**
   * « Plan faisable depuis … » (issue #764): the first usable plan is often
   * reached minutes before the run ends, and the rest is polishing nobody
   * saw the point of waiting for. Said in one sentence while the solve runs,
   * with the duration ticking; empty until the plan is feasible, so a run
   * still filling seats announces nothing.
   */
  protected readonly planFaisableDepuis = computed(() => {
    const depuis = this.jobs.feasibleSinceSeconds();
    if (depuis === null || !this.solverBusy()) {
      return '';
    }
    return $localize`:@@solver.faisable.depuis:Plan faisable depuis ${formatDuration(depuis)}:duree: : le calcul améliore maintenant la qualité (équité, souhaits, continuité).`;
  });

  /** What the live region says once the running plan turns feasible — no ticking duration in it. */
  protected readonly annonceFaisable = computed(() =>
    this.planFaisableDepuis()
      ? $localize`:@@solver.faisable.annonce:Plan faisable : « Arrêter et garder ce plan » le garde dès maintenant.`
      : '',
  );

  protected readonly resolution = inject(PlanningResolutionStore);
  /** When the persisted plan was solved: what « Corriger » shows the changes since. */
  private readonly solvedAt = computed(() => this.resolution.resolution()?.resoluLe ?? '');

  /**
   * « Relire » opens the first day of the grid nobody has accepted yet — the
   * next one to read; every day read, or no grid known, the Journée picks its
   * own.
   */
  protected readonly relireParams = computed<Record<string, string>>(() => {
    const accepted = this.validations.acceptedDays();
    const next = [...new Set(this.store.creneaux().map((creneau) => creneau.date))]
      .sort(compareCodeUnits)
      .find((date) => !accepted.has(date));
    const params: Record<string, string> = {};
    if (next) {
      params['date'] = next;
    }
    return params;
  });

  /**
   * Aggregate of the pre-solve capacity causes and of the last analysis' still
   * violated rules, summarised in the banner at the top of the page and detailed
   * on the Problèmes page.
   */
  protected readonly problemes = inject(ProblemesStore);

  private readonly planningApi = inject(PlanningApi);
  private readonly planningState = inject(PlanningStateService);
  private readonly jobs = inject(SolverJobService);
  private readonly solverSettings = inject(SolverSettingsService);
  private readonly confirm = inject(ConfirmService);
  private readonly modifiedForms = inject(ModifiedFormsRegistry);
  private readonly dialog = inject(MatDialog);
  private readonly crud = inject(ReferenceCrudService);
  private readonly validations = inject(ValidationsStore);
  private readonly store = inject(ReferenceDataStore);
  private readonly machineApi = inject(MachineCalculApi);
  private readonly session = inject(SessionStore);
  private readonly hote = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  /** A lecteur of this edition: the launch card says who computes instead of offering it. */
  protected readonly lectureSeule = this.session.lectureSeule;

  constructor() {
    // Instance settings: read once, nothing on this screen changes them.
    void this.loadMachine();
    void this.problemes.reload();
    void this.crud.reload();
    void this.validations.reload();
    // Results are pushed by the job service, whoever started the job: a solve
    // launched from another browser also lands here when it completes, already
    // analyzed. Both kinds of solve land here: a full one carries a bare
    // diagnostic, an incremental one wraps it (issue #86). Registered
    // separately because they are two job types server-side, and unregistered
    // together on destroy — this page is lazy-loaded and rebuilt on every
    // navigation, so a handler left behind would stack one more copy per visit.
    const surResultatSolve = (result: JobResults['SOLVE'] | null): void => {
      const diagnostic = extraireDiagnostic(result);
      if (diagnostic) {
        this.applySolveResult(diagnostic);
      }
      this.applyIncrementalResult(result);
      this.planPrecedent.set(extrairePlanPrecedent(result));
      this.reamorcageEffectue.set(extraireReamorcage(result));
      this.impactPublication.set(extraireImpactPublication(result));
      this.impactValidations.set(extraireImpactValidations(result));
      // The banner comments on the plan the solve just rewrote, and that solve
      // may have withdrawn readings: re-read rather than leave a stale count.
      void this.validations.reload();
      this.solvesLanded.update((count) => count + 1);
      void this.loadLastRun();
      void this.loadStartingPoint();
      // The solve rewrote both problem sources server-side (fresh feasibility
      // input and a new constraint analysis): re-read them for the summary.
      void this.problemes.reload();
    };
    // « Lancer le calcul » of the palette: this tab's own « Calculer », its
    // questions included — asked once the plan in place is counted, since
    // whether to ask depends on it.
    consumeQueryParam(PALETTE_ACTION_PARAM, async (action) => {
      if (action !== 'calculer' || this.lectureSeule()) {
        return;
      }
      await this.loadStartingPoint();
      await this.onTimefoldSolve();
    });
    const desabonner = [
      this.jobs.onResult('SOLVE', surResultatSolve),
      this.jobs.onResult('SOLVE_INCREMENTAL', surResultatSolve),
    ];
    inject(DestroyRef).onDestroy(() => desabonner.forEach((retirer) => retirer()));
    // The solve's reading stands until a newer stored analysis supersedes it:
    // one analysis later — the solve's own comes first — the plan was
    // re-analysed, restored or rewritten, and the comparison no longer holds.
    effect(() => {
      const analysedAt = this.problemes.constraints()?.analysedAt ?? null;
      untracked(() => this.followStoredAnalysis(analysedAt));
    });
    // A solve that ends without a result (refused, failed) leaves nothing to
    // replace « Calcul en cours… »: the notification says why, not this line.
    effect(() => {
      if (!this.jobs.activeJob() && this.output() === submittedMessage()) {
        this.output.set('');
      }
    });
    // Explains why the solver buttons are locked when the job comes from
    // somewhere else (another tab, another browser, a private window).
    effect(() => {
      const job = this.jobs.activeJob();
      if (job && !job.mine) {
        const description = untracked(() => this.jobs.activeJobDescription());
        this.output.set(
          $localize`:@@solver.lockedByOther:${description}:description: La saisie est suspendue pendant le calcul.`,
        );
      }
    });
  }

  ngOnInit(): void {
    void this.loadLastRun();
    void this.loadLastPublication();
    void this.loadStartingPoint();
    // The card that reads the curve is only created once the fold is open, and
    // the fold is only offered once a curve is held: without this read, a
    // browser the stream does not reach could never get to the last run's curve.
    void this.jobs.chargerCourbeScore();
  }

  /** Shared with the Contraintes screen: see `ProblemesStore.alerteReglesLegales`. */
  protected readonly alerteReglesLegales = computed(() => this.problemes.alerteReglesLegales());

  /**
   * Why the solver actions are greyed out, in words. A disabled button with no
   * explanation is the classic dead end: the user clicks, nothing happens, and
   * nothing says a run started from another browser is holding the lock.
   */
  protected readonly raisonVerrou = computed(() => {
    if (!this.solverBusy()) {
      return '';
    }
    return this.jobs.activeJob()
      ? this.jobs.activeJobDescription()
      : $localize`:@@solver.locked.unknown:L'état du calcul n'est pas encore connu : les actions se débloquent dès la première réponse du serveur.`;
  });

  /**
   * Progress of the running job, as a share of the budget it was given —
   * derived from the estimated end rather than from `secondsLimit` alone.
   */
  protected readonly progression = computed(() => {
    const job = this.jobs.activeJob();
    const end = this.jobs.estimatedEndMs();
    const restant = this.jobs.remainingSeconds();
    if (!job || end === null || restant === null) {
      return null;
    }
    const total = Math.max(1, Math.round((end - job.startedAtMs) / 1000));
    return Math.min(100, Math.max(0, Math.round(((total - restant) / total) * 100)));
  });

  /**
   * Incremental re-solve (issue #86): the server restarts from the persisted
   * plan, pins whatever a late change did not invalidate and the perimeter
   * does not re-open, then re-fills only the rest — on a short budget. The
   * result says exactly which crews moved.
   */
  protected async onSolveIncremental(): Promise<void> {
    if (this.lancement()) {
      return;
    }
    this.lancement.set(true);
    try {
      await this.lancerIncremental();
    } finally {
      this.lancement.set(false);
    }
  }

  private async lancerIncremental(): Promise<void> {
    if (
      !(await this.confirmUnsavedEntries()) ||
      !(await this.confirmerCausesBloquantes()) ||
      !(await this.confirmInterruptCheck())
    ) {
      return;
    }
    // The dialog shows what changed since the plan before asking what else
    // to re-open (issue #719): the perimeter is chosen knowing the changes.
    const scope = await firstValueFrom(
      this.dialog
        .open<ReplanificationDialog, ReplanificationData, PerimetreReplanification>(
          ReplanificationDialog,
          {
            width: '640px',
            data: { depuis: this.solvedAt() },
          },
        )
        .afterClosed(),
    );
    if (!scope) {
      return;
    }
    // Busy solver: plan it instead of refusing. Read once, before the await, so
    // the message and the request agree even if the solver frees up meanwhile
    // (the server then simply starts it at once).
    const enFile = this.jobs.solverBusy();
    this.output.set(
      enFile
        ? $localize`:@@solver.incremental.planning:Planification de la replanification incrémentale...`
        : $localize`:@@solver.incremental.submitting:Envoi du calcul incrémental...`,
    );
    try {
      // No duration passed on purpose: the server applies its own short budget,
      // an order of magnitude under the full-solve one.
      await this.jobs.submitSolveIncremental(scope as PerimetreReplanification, undefined, enFile);
      this.output.set(
        enFile
          ? $localize`:@@solver.incremental.planned:Replanification planifiée : elle démarrera d'elle-même sur cette édition dès que la tâche en cours sera terminée.`
          : $localize`:@@solver.incremental.submitted:Replanification incrémentale en cours : seuls les sièges rouverts sont recalculés.`,
      );
    } catch (error) {
      this.output.set(errorPrefix(error));
    }
  }

  /**
   * Fills — or clears — the "what moved" panel from a finished SOLVE result.
   * A full solve answers a bare diagnostic, which carries neither field: the
   * union is narrowed by looking for them rather than by the job type, because
   * both types arrive through the same handler.
   */
  private applyIncrementalResult(result: JobResults['SOLVE'] | null): void {
    const incremental = result as Partial<ResultatSolveIncremental> | null;
    if (incremental?.statistiques && Array.isArray(incremental.changements)) {
      this.incrementalStats.set(incremental.statistiques);
      this.incrementalChangements.set(incremental.changements);
      this.confirmedMovedIds.set(incremental.confirmedMoved ?? []);
      return;
    }
    this.incrementalStats.set(null);
    this.incrementalChangements.set([]);
    this.confirmedMovedIds.set([]);
  }

  /** The recap put the previous plan back: the comparison described a plan that is no longer the persisted one. */
  protected onPlanPrecedentRestaure(message: string): void {
    this.planPrecedent.set(null);
    this.output.set(message);
    // The reading described the plan just thrown away: the stored analysis of
    // the restored one takes over, once re-read.
    this.dropSolveReading();
    void this.problemes.reload();
  }

  private dropSolveReading(): void {
    this.solveReading.set(null);
    this.readingAnchor = null;
  }

  /** See `readingAnchor`: binds the solve's own analysis, and drops the reading on the next one. */
  private followStoredAnalysis(analysedAt: string | null): void {
    const anchor = this.readingAnchor;
    if (anchor === null || this.solveReading() === null) {
      return;
    }
    if (!anchor.bound) {
      if (analysedAt !== anchor.before) {
        anchor.bound = true;
        anchor.own = analysedAt;
      }
      return;
    }
    if (analysedAt !== anchor.own) {
      this.dropSolveReading();
    }
  }

  /** Read once: a solve never changes when the plan was last published. */
  private async loadLastPublication(): Promise<void> {
    try {
      const apercu = await this.planningApi.publicationPreview();
      this.lastPublishedAt.set(apercu.dernierePublicationLe ?? null);
    } catch {
      // Nothing published, or the read failed: the confirmation simply says
      // less rather than refusing to open.
      this.lastPublishedAt.set(null);
    }
  }

  /**
   * « Recommencer de zéro » (issue #174), ticked in « Calculer »'s
   * confirmation: the one gesture that can lose the plan already reached, so
   * it says so and asks again. Never offered without a plan — « Calculer le
   * planning » already starts cold then.
   */
  private async confirmColdStart(): Promise<boolean> {
    const affectations = this.affectationsEnregistrees() ?? 0;
    const publishedAt = this.lastPublishedAt();
    const message = $localize`:@@solver.aFroid.confirm.message:Le plan enregistré (${affectations}:count: affectations) ne servira pas de point de départ : le calcul repart de rien et peut finir en dessous.`;
    const avertissement = publishedAt
      ? ' ' +
        $localize`:@@solver.aFroid.confirm.publie:Un planning a été publié le ${new Date(publishedAt).toLocaleString(intlLocale())}:date: : repartir de zéro peut bousculer beaucoup de personnes déjà prévenues.`
      : '';
    const relectures = await this.relecturesAFroid();
    return this.confirm.ask({
      title: $localize`:@@solver.aFroid.confirm.title:Recommencer de zéro ?`,
      message: message + avertissement + relectures,
      confirmLabel: $localize`:@@solver.aFroid.confirm.action:Recommencer de zéro`,
      danger: true,
    });
  }

  /**
   * What starting over does to the « relu et accepté » (ADR 0069), said where
   * the question arises: every reviewed day it recomputes loses its reading,
   * and the ones it keeps are named with why — a reading believed gone and
   * still there passes off as read a plan nobody reopened. Empty on an edition
   * nobody reviews, and when the kept readings cannot be read: the
   * confirmation then says what it said before rather than a guess.
   */
  private async relecturesAFroid(): Promise<string> {
    const relues = this.validations.progression()?.joursValides ?? [];
    if (relues.length === 0) {
      return '';
    }
    let gardees: KeptReading[];
    try {
      gardees = (await this.validations.keptByColdStart()).filter((lecture) =>
        relues.includes(lecture.jour),
      );
    } catch {
      return '';
    }
    const retirees = relues.length - gardees.length;
    let phrase = '';
    if (retirees > 0) {
      phrase +=
        ' ' +
        $localize`:@@solver.aFroid.confirm.relectures:${retirees}:count: journée(s) relue(s) perdront leur relecture.`;
    }
    if (gardees.length > 0) {
      const jours = gardees
        .map((lecture) =>
          lecture.motif === 'PASSE'
            ? $localize`:@@solver.aFroid.confirm.gardee.passee:${libelleJour(lecture.jour)}:jour: (déjà travaillée)`
            : $localize`:@@solver.aFroid.confirm.gardee.verrouillee:${libelleJour(lecture.jour)}:jour: (verrouillée)`,
        )
        .join(', ');
      phrase +=
        ' ' +
        $localize`:@@solver.aFroid.confirm.gardees:Gardent leur relecture, le calcul n'y touchant pas : ${jours}:jours:.`;
    }
    return phrase;
  }

  /**
   * « Calculer » (Q50): the whole solve, from the plan in place when there is
   * one — locks and the frozen past kept. With a plan, it asks first, and the
   * question carries the box « Recommencer de zéro »: ticked, the cold start
   * asks once more, in its own words, before throwing the plan away. Without
   * a plan there is nothing to lose and nothing to choose: it launches.
   */
  protected async onTimefoldSolve(): Promise<void> {
    if (this.lancement()) {
      return;
    }
    this.lancement.set(true);
    try {
      await this.lancerCalcul();
    } finally {
      this.lancement.set(false);
    }
  }

  private async lancerCalcul(): Promise<void> {
    if (
      !(await this.confirmUnsavedEntries()) ||
      !(await this.confirmerCausesBloquantes()) ||
      !(await this.confirmInterruptCheck())
    ) {
      return;
    }
    const reamorcage = await this.chooseStart();
    if (reamorcage !== null) {
      await this.lancerSolve(reamorcage);
    }
  }

  /** Where « Calculer » starts from, asked when a plan exists; null when the reader backed out. */
  private async chooseStart(): Promise<Reamorcage | null> {
    if (!this.planEnregistre()) {
      return 'AUTO';
    }
    const choix = await this.confirm.askWithOption({
      title: $localize`:@@solver.calculer.confirm.title:Calculer le planning ?`,
      message: this.pointDeDepart(),
      confirmLabel: $localize`:@@solver.calculer.confirm.action:Calculer`,
      option: {
        label: $localize`:@@solver.calculer.confirm.zero:Recommencer de zéro : ignorer le plan enregistré, au risque de perdre la qualité déjà atteinte`,
        checked: false,
      },
    });
    if (choix === null) {
      return null;
    }
    if (!choix.checked) {
      return 'AUTO';
    }
    return (await this.confirmColdStart()) ? 'AUCUN' : null;
  }

  /**
   * Asks before solving past an entry typed and not saved — a long form open
   * in another tab, or a draft a navigation left behind: the solve reads the
   * referential as it is saved, and would silently go without it. Nothing
   * unsaved, nothing asked: the button behaves as it always did.
   */
  private confirmUnsavedEntries(): Promise<boolean> {
    const entries = this.modifiedForms.unsavedEntries();
    if (entries.length === 0) {
      return Promise.resolve(true);
    }
    return this.confirm.ask({
      title: $localize`:@@solver.saisies.confirm.title:Calculer sans la saisie en cours ?`,
      message: $localize`:@@solver.saisies.confirm.message:Une saisie n'est pas enregistrée ; le calcul ne la verra pas. Calculer quand même ?`,
      detail: Promise.resolve(
        $localize`:@@solver.saisies.confirm.detail:Non enregistré : ${entries.map((entry) => entry.label).join(', ')}:liste:.`,
      ),
      confirmLabel: $localize`:@@solver.saisies.confirm.action:Calculer quand même`,
    });
  }

  /**
   * Asks before spending solver time on a problem that cannot come out at zero
   * hard (issue #30): a contradiction between two hand-entered exceptions, or a
   * forced assignment nobody can honour. The run is machine time the organiser
   * gets nothing out of, and the cause only shows once it is over, as a hard
   * score they then have to decipher.
   *
   * Asks, never refuses — the banner's own doctrine. Launching anyway is a
   * legitimate thing to want: the rest of the plan still improves, and the
   * blocking cause may be one the organiser has decided to live with.
   *
   * A shortfall of animateurs asks nothing: see `causesBloquantes`.
   */
  /**
   * A staffing check shares the solver: a solve that starts interrupts it, so
   * the operator is told before, never after.
   */
  private async confirmInterruptCheck(): Promise<boolean> {
    const verification = this.jobs.verification();
    if (!verification) {
      return true;
    }
    const effectif = verification.effectif;
    return (
      (await this.confirm.ask({
        title: $localize`:@@solver.verification.confirm.title:Interrompre la vérification du besoin ?`,
        message: $localize`:@@solver.verification.confirm.message:Une vérification du besoin tourne avec ${effectif}:effectif: personnes. Un seul calcul tourne à la fois : lancer ce calcul l'interrompra, et la vérification se terminera en échec.`,
        confirmLabel: $localize`:@@solver.verification.confirm.action:Lancer et interrompre`,
        danger: true,
      })) === true
    );
  }

  private async confirmerCausesBloquantes(): Promise<boolean> {
    const bloquantes = this.problemes.causesBloquantes();
    if (bloquantes.length === 0) {
      return true;
    }
    const message =
      bloquantes.length === 1
        ? $localize`:@@solver.bloquantes.confirm.message.une:Un problème rend ce planning impossible à calculer sans écart : le calcul finira avec des écarts aux règles obligatoires quel que soit le temps qu'il tourne.`
        : $localize`:@@solver.bloquantes.confirm.message.plusieurs:${bloquantes.length}:count: problèmes rendent ce planning impossible à calculer sans écart : le calcul finira avec des écarts aux règles obligatoires quel que soit le temps qu'il tourne.`;
    return (
      (await this.confirm.ask({
        title: $localize`:@@solver.bloquantes.confirm.title:Lancer malgré un problème bloquant ?`,
        message,
        detail: Promise.resolve(detailCausesBloquantes(bloquantes)),
        confirmLabel: $localize`:@@solver.bloquantes.confirm.action:Lancer quand même`,
        danger: true,
      })) === true
    );
  }

  private async lancerSolve(reamorcage: Reamorcage): Promise<void> {
    const enFile = this.jobs.solverBusy();
    this.output.set(
      enFile
        ? $localize`:@@solver.planning:Planification du calcul...`
        : $localize`:@@solver.submitting:Envoi du calcul en arrière-plan...`,
    );
    this.feasibility.set(null);
    this.hardScore.set(null);
    this.hardIssues.set([]);
    try {
      // The problem is built server-side from the reference data: no planning is
      // uploaded, so even a very large scenario can be solved without hitting the
      // HTTP body limit (which would fail with a network error). A planned solve
      // builds it when it starts, not now — the edition can keep being prepared.
      // No duration either: the server applies the instance's budget —
      // duration and plateau — to whoever launches.
      await this.jobs.submitSolveFromReferenceData(
        undefined,
        enFile,
        reamorcage,
        this.machineConfiguree() ? this.distant() : undefined,
      );
      this.output.set(
        enFile
          ? $localize`:@@solver.planned:Calcul planifié : il démarrera de lui-même sur cette édition dès que la tâche en cours sera terminée.`
          : submittedMessage(),
      );
    } catch (error) {
      this.output.set(errorPrefix(error));
    }
  }

  /**
   * Stops the running solver job, whoever started it — the partial result is
   * still analysed and persisted. Replaces the former toolbar-wide monitor:
   * this page already shows the progress, the button now lives next to it.
   */
  protected async onArreterSolveur(): Promise<void> {
    const job = this.jobs.activeJob();
    if (!job) {
      return;
    }
    await this.stopJob({
      title: $localize`:@@solver.arreter:Arrêter le calcul`,
      message: $localize`:@@solver.arreterConfirm:Arrêter ${job.label}:jobLabel: en cours ? Le résultat partiel sera tout de même analysé et enregistré.`,
      confirmLabel: $localize`:@@solver.arreter:Arrêter le calcul`,
      danger: true,
    });
  }

  /**
   * « Arrêter et garder ce plan » (issue #764): the same stop as
   * {@link onArreterSolveur} — the solver keeps the best plan it reached, and
   * the job analyses and stores it — worded for a plan already feasible, where
   * what is given up is quality, not seats.
   */
  protected async onStopAndKeep(): Promise<void> {
    await this.stopJob({
      title: $localize`:@@solver.faisable.arreter:Arrêter et garder ce plan`,
      message: $localize`:@@solver.faisable.arreterConfirm:Arrêter le calcul maintenant ? Le plan faisable atteint sera analysé et enregistré ; seule sa qualité restait à améliorer.`,
      confirmLabel: $localize`:@@solver.faisable.arreter:Arrêter et garder ce plan`,
    });
  }

  /** The one stop flow both buttons share: ask, then cancel the running job, reporting a refusal. */
  private async stopJob(dialog: Parameters<ConfirmService['ask']>[0]): Promise<void> {
    const job = this.jobs.activeJob();
    if (!job || this.arretEnCours()) {
      return;
    }
    if (!(await this.confirm.ask(dialog))) {
      return;
    }
    this.arretEnCours.set(true);
    try {
      await this.jobs.cancel(job.id);
      // The stop button leaves with the solve: the focus goes to the launch it gives back.
      focusApresSuppression(this.hote.nativeElement, '.solver-modes button', this.injector);
    } catch (error) {
      this.output.set(errorPrefix(error));
    } finally {
      this.arretEnCours.set(false);
    }
  }

  /** Best-effort: without an answer the screen stays as it is, as on an instance without a machine. */
  protected async loadMachine(): Promise<void> {
    // The compute machine is the administrators' (`/api/machine-calcul`).
    await this.session.ready();
    if (!this.session.isAdmin()) {
      return;
    }
    try {
      this.machine.set(await this.machineApi.read());
    } catch {
      // Keep the last view rather than blanking the choice.
    }
  }

  /** Best-effort like {@link loadLastRun}: without it the line under the buttons simply stays empty. */
  private async loadStartingPoint(): Promise<void> {
    try {
      const statut: { assignments?: number } = await this.planningApi.persistedCount();
      this.affectationsEnregistrees.set(
        typeof statut.assignments === 'number' ? statut.assignments : null,
      );
      await this.resolution.reload();
    } catch {
      this.affectationsEnregistrees.set(null);
    }
  }

  private async loadLastRun(): Promise<void> {
    try {
      const jobs = await this.jobs.listJobs();
      // listJobs() is submitted-desc and jobs never overlap (single solver
      // lock), so the first entry with a finishedAt is the most recent run.
      const dernier = jobs.find((job) => job.finishedAt);
      this.lastRunAt.set(dernier?.finishedAt ?? null);
      this.auteursDernierCalcul.set(dernier ? auteursLabel(dernier) : '');
    } catch {
      this.lastRunAt.set(null); // best-effort: the page still works without history
      this.auteursDernierCalcul.set('');
    }
  }

  private applySolveResult(diagnostic: PlanningDiagnostic): void {
    // The solved planning is not part of the job result (it can be dozens of
    // MB); dedicated screens (calendars, exports) load it lazily from
    // /api/planning/persisted instead. Dropping the cached planning here makes
    // sure they pick up the freshly solved one rather than a stale in-memory copy.
    this.planningState.set(null);
    this.feasibility.set(diagnostic.faisabilite);
    this.hardScore.set(diagnostic.hardScore);
    this.score.set(diagnostic.score);
    this.scoreHorsPlancher.set(diagnostic.scoreHorsPlancher ?? null);
    this.solveReading.set(diagnostic.lecture ?? null);
    this.readingAnchor = {
      before: untracked(() => this.problemes.constraints()?.analysedAt ?? null),
      bound: false,
      own: null,
    };
    const hardIssues = diagnostic.contraintes
      .filter((constraint) => hardPart(constraint.score) < 0)
      .map((constraint) => ({ name: constraint.name, matchCount: constraint.matchCount }));
    this.hardIssues.set(hardIssues);
    // A sentence, never the serialised diagnostic (issue #589). Everything an
    // organiser looks for in it is already read just above and shown by
    // `solve-recap`, `score-curve-card` and `feasibility-banner`; dumping the
    // JSON here also chased away the last state or error message, which shares
    // this one panel. The full object stays available on the Débogage page.
    this.output.set(
      diagnostic.faisabilite?.feasible === false
        ? $localize`:@@solver.solved.infeasible:Calcul terminé : le planning n'est pas encore faisable, les écarts sont détaillés ci-dessus.`
        : $localize`:@@solver.solved.feasible:Calcul terminé : le planning est faisable.`,
    );
    // SolverJobService.reportFinishedJob already raised the feasibility
    // notification (it must run whether or not this page is mounted); this
    // only updates the on-page state.
  }
}
