// What the page still owns once its cards became components: the result
// handler it registers on `SolverJobService` (`applySolveResult`, reached
// through the real handler and not called directly), the three ways of
// launching a solve, and `raisonVerrou`, the sentence that says why the
// buttons are dead. The cards test themselves next door — `score-curve-card`,
// `publication-panel`, `solve-recap`, `solver-queue`,
// `solver-volumetry`, `incremental-result` — and render here for real, on the
// same mocks.

import { provideSession } from '../../core/testing/session';
import { provideZonelessChangeDetection, signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AnalysesApi } from '../../core/api/analyses-api';
import { MachineCalculApi } from '../../core/api/machine-calcul-api';
import { PlanningApi } from '../../core/api/planning-api';
import { PlanSnapshotStore } from '../../core/plan-snapshot.store';
import { NotificationService } from '../../core/notification.service';
import { PlanningResolutionStore } from '../../core/planning-resolution.store';
import { PlanningStateService } from '../../core/planning-state.service';
import { ProblemesStore } from '../../core/problemes.store';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { SolverJobService, TrackedJob } from '../../core/solver-job.service';
import { SolverSettingsService } from '../../core/solver-settings.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { RunningStaffingCheck } from '../../core/solver-stream';
import { ValidationsStore } from '../../core/validations.store';
import { ModifiedFormsRegistry, UnsavedEntry } from '../../core/formulaires-modifies';
import {
  CauseInfaisabilite,
  ChangementAffectation,
  ConstraintsView,
  ConstraintDiagnostic,
  FeasibilityReport,
  MachineCalcul,
  JobView,
  PlanningDiagnostic,
  PreviousPlan,
  ResultatSolveIncremental,
  ScoreSentence,
  ScoreTrace,
  StatistiquesIncremental,
} from '../../core/models';
import { ReplanificationDialog } from './replanification-dialog';
import { SolverPage } from './solver-page';
import { seedStore } from '../../core/testing/seed-store';
import { EtatEditionStore } from '../../core/etat-edition.store';
import { etatEditionVide } from '../../core/testing/etat-edition';

function contrainte(name: string, score: string, matchCount = 1): ConstraintDiagnostic {
  return { name, score, matchCount, violations: [] };
}

function report(): FeasibilityReport {
  return {
    feasible: false,
    manqueAnimateurs: 2,
    causes: [],
    totalCauses: 0,
    causesCritiques: 0,
    causesElevees: 0,
    message: 'Non réalisable.',
  };
}

function diagnostic(overrides: Partial<PlanningDiagnostic> = {}): PlanningDiagnostic {
  return {
    score: '-3hard/0medium/-120soft',
    postesNonPourvus: 4,
    contraintes: [],
    faisabilite: null,
    hardScore: -3,
    contraintesAdHocEnCause: [],
    scoreHorsPlancher: '-3hard/0medium/-120soft',
    plancherMedium: 0,
    plancherSoft: 0,
    pivotEcarts: [],
    lecture: [],
    ...overrides,
  };
}

/** The compute machine view; `configured: false` is an instance without one. */
function machine(overrides: Partial<MachineCalcul> = {}): MachineCalcul {
  return {
    configured: false,
    remoteByDefault: false,
    ...overrides,
  };
}

function statistiques(): StatistiquesIncremental {
  return {
    postesTotal: 200,
    postesFiges: 180,
    postesLiberes: 20,
    postesLiberesManuellement: 2,
    postesNouveaux: 0,
    postesPasses: 0,
  };
}

function changement(standId: string): ChangementAffectation {
  return {
    standId,
    standNom: standId,
    creneauId: 1,
    date: '2026-08-01',
    heureDebut: '10:00',
    heureFin: '12:00',
    avant: ['Alice'],
    apres: ['Bob'],
  };
}

/** What `SolverJobService.activeJob` holds: a job rebased on local time. */
function tracked(overrides: Partial<TrackedJob> = {}): TrackedJob {
  return {
    id: 'j1',
    type: 'SOLVE',
    label: 'Calcul',
    startedAtMs: Date.now(),
    mine: true,
    editionId: 'festival-2026',
    editionNom: 'Festival 2026',
    secondsLimit: 600,
    ...overrides,
  };
}

/** What `listJobs()` returns: the server view, with its completion timestamp. */
function jobView(overrides: Partial<JobView> = {}): JobView {
  return {
    id: 'j1',
    type: 'SOLVE',
    status: 'COMPLETED',
    editionId: 'festival-2026',
    editionNom: 'Festival 2026',
    secondsLimit: 600,
    submittedAt: '2026-08-01T11:00:00Z',
    startedAt: '2026-08-01T11:00:00Z',
    finishedAt: '2026-08-01T12:00:00Z',
    elapsedSeconds: 3600,
    error: null,
    result: null,
    ...overrides,
  };
}

/** A sentence of a reading, told apart by its words. */
function phrase(texte: string): ScoreSentence {
  return { sujet: 'VERDICT', niveau: 'INFO', texte, liens: [] };
}

function incrementalResult(): ResultatSolveIncremental {
  return {
    diagnostic: diagnostic({ hardScore: 0 }),
    statistiques: statistiques(),
    changements: [changement('tir'), changement('quilles')],
    previousPlan: null,
  };
}

describe('SolverPage', () => {
  const activeJob = signal<TrackedJob | null>(null);
  const solverBusy = signal(false);
  const editingLocked = signal(false);
  /** A staffing check holding the cores — a solve launched now interrupts it. */
  const verification = signal<RunningStaffingCheck | null>(null);
  /** The live score curve of issue #304, already narrowed to this edition. */
  const scoreTraceEdition = signal<ScoreTrace | null>(null);
  /** Handlers the page registers per job type, so the tests can push a result. */
  const handlers = new Map<string, ((result: unknown) => void)[]>();

  /** How long the running plan has been feasible, null while it is not (issue #764). */
  const feasibleSince = signal<number | null>(null);
  /** The running solve's end at the latest, null when unknown. */
  const estimatedEnd = signal<number | null>(null);

  const jobs = {
    activeJob,
    solverBusy: () => solverBusy(),
    feasibleSinceSeconds: () => feasibleSince(),
    editingLocked: () => editingLocked(),
    verification: () => verification(),
    file: () => [],
    perdus: () => [],
    scoreTraceEdition,
    chargerCourbeScore: vi.fn(() => Promise.resolve(undefined)),
    activeJobDescription: vi.fn(() => 'Un calcul est en cours (autre navigateur).'),
    estimatedEndMs: () => estimatedEnd(),
    remainingSeconds: () => (estimatedEnd() === null ? null : 192),
    cancel: vi.fn(() => Promise.resolve()),
    listJobs: vi.fn(),
    submitSolveFromReferenceData: vi.fn(() => Promise.resolve({})),
    onResult: vi.fn((type: string, handler: (result: unknown) => void) => {
      handlers.set(type, [...(handlers.get(type) ?? []), handler]);
      return () =>
        handlers.set(
          type,
          (handlers.get(type) ?? []).filter((entry) => entry !== handler),
        );
    }),
  };
  const planningApi = {
    solveInputs: vi.fn(() =>
      Promise.resolve({
        locks: 2,
        adjustments: 0,
        consignes: [{ date: '2026-08-02', motif: 'Canicule' }],
        pendingDeclarations: 1,
        disabledRules: 0,
        changesSinceSolve: 3,
        solvedAt: null,
      }),
    ),
    persistedCount: vi.fn(),
    publicationPreview: vi.fn(),
    publish: vi.fn(),
    exportGlobalPdf: vi.fn(),
    exportBundle: vi.fn(),
  };
  const planningState = { set: vi.fn(), require: vi.fn() };
  const machineApi = { read: vi.fn() };
  const solverSettings = {
    refresh: vi.fn(),
    secondsLimit: () => 600,
    effectivePlateauSeconds: () => 0,
    bounds: () => null,
  };
  const notifications = { notify: vi.fn() };
  const confirm = { ask: vi.fn(), askWithOption: vi.fn() };
  const modifiedForms = { unsavedEntries: vi.fn((): UnsavedEntry[] => []) };
  const dialog = { open: vi.fn(() => ({ afterClosed: () => ({ subscribe: vi.fn() }) })) };
  const crud = { reload: vi.fn(), reportError: vi.fn() };
  // `resolution()` and `problemes()` are bound by the template, which does
  // render here: `TestBed` auto-detects changes, so an incomplete mock would
  // throw during change detection instead of failing an assertion.
  const resolution = { dataStale: () => false, resolution: () => null, reload: vi.fn() };
  const causesBloquantes = signal<CauseInfaisabilite[]>([]);
  /** The stored analysis, which a solve's own reading gives way to once superseded. */
  const constraints = signal<ConstraintsView | null>(null);
  const problemes = {
    reload: vi.fn(),
    alerteReglesLegales: () => '',
    constraints,
    alertePausesSansRelais: () => '',
    comptage: () => ({ total: 0 }),
    problemes: () => [],
    causesBloquantes,
  };

  beforeEach(() => {
    handlers.clear();
    activeJob.set(null);
    solverBusy.set(false);
    editingLocked.set(false);
    verification.set(null);
    scoreTraceEdition.set(null);
    estimatedEnd.set(null);
    causesBloquantes.set([]);
    constraints.set(null);
    for (const stub of [
      jobs.listJobs,
      jobs.submitSolveFromReferenceData,
      jobs.onResult,
      jobs.chargerCourbeScore,
      jobs.activeJobDescription,
      planningApi.persistedCount,
      planningApi.publicationPreview,
      planningApi.publish,
      planningApi.exportGlobalPdf,
      planningApi.exportBundle,
      planningState.set,
      planningState.require,
      solverSettings.refresh,
      notifications.notify,
      confirm.ask,
      confirm.askWithOption,
      crud.reload,
      crud.reportError,
      resolution.reload,
      problemes.reload,
    ]) {
      stub.mockClear();
    }
    machineApi.read.mockReset();
    machineApi.read.mockResolvedValue(machine());
    jobs.listJobs.mockResolvedValue([]);
    planningApi.persistedCount.mockResolvedValue({});
    planningApi.publicationPreview.mockResolvedValue({});
    solverSettings.refresh.mockResolvedValue(undefined);
    crud.reload.mockResolvedValue(undefined);
    resolution.reload.mockResolvedValue(undefined);
    problemes.reload.mockResolvedValue(undefined);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        // The page links to « Export & publication » since issue #320.
        provideRouter([]),
        provideSession(),
        { provide: PlanningApi, useValue: planningApi },
        { provide: MachineCalculApi, useValue: machineApi },
        { provide: SolverJobService, useValue: jobs },
        { provide: PlanningStateService, useValue: planningState },
        { provide: SolverSettingsService, useValue: solverSettings },
        { provide: NotificationService, useValue: notifications },
        { provide: ConfirmService, useValue: confirm },
        { provide: ModifiedFormsRegistry, useValue: modifiedForms },
        { provide: MatDialog, useValue: dialog },
        { provide: ReferenceCrudService, useValue: crud },
        { provide: PlanningResolutionStore, useValue: resolution },
        { provide: ProblemesStore, useValue: problemes },
        // « Dernières versions du plan » reads the history and the snapshots.
        { provide: AnalysesApi, useValue: { kpiHistory: vi.fn(() => Promise.resolve([])) } },
        {
          provide: PlanSnapshotStore,
          useValue: { snapshots: signal([]), reload: vi.fn(() => Promise.resolve(undefined)) },
        },
      ],
    });
  });

  let fixture: ComponentFixture<SolverPage>;

  function createPage(): SolverPage {
    fixture = TestBed.createComponent(SolverPage);
    return fixture.componentInstance;
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  /** Pushes a job result the way `SolverJobService` does, whoever started the job. */
  function pushResult(type: 'SOLVE' | 'SOLVE_INCREMENTAL', result: unknown): void {
    for (const handler of handlers.get(type) ?? []) {
      handler(result);
    }
  }

  /** A stored analysis carrying one sentence, analysed at `analysedAt`. */
  function stored(analysedAt: string, texte: string): ConstraintsView {
    return {
      analysedAt,
      scoreGlobal: null,
      postesNonPourvus: null,
      faisabilite: null,
      hardScore: null,
      contraintes: [],
      contraintesAdHocEnCause: [],
      scoreHorsPlancher: null,
      plancherMedium: null,
      plancherSoft: null,
      pivotEcarts: [],
      lecture: [phrase(texte)],
      planChangedSince: false,
    };
  }

  /** The order of the page, and the words on it (issue #719). */
  describe('the page as it reads', () => {
    it('puts the buttons first, then what the solve receives, the blocking warnings staying above', async () => {
      createPage();
      await fixture.whenStable();

      const order = Array.from(
        racine().querySelectorAll('app-feasibility-banner, app-solve-inputs, .solver-modes'),
      ).map((element) => element.tagName.toLowerCase());
      expect(order).toEqual(['app-feasibility-banner', 'ul', 'app-solve-inputs']);
    });

    // Q50: « Calculer » and « Corriger »; starting over is a box of the first one's confirmation.
    it('says what each of the two buttons does on the page, not in a tooltip', async () => {
      createPage();
      await fixture.whenStable();

      const modes = Array.from(racine().querySelectorAll('.solver-modes li'));
      expect(modes).toHaveLength(2);
      for (const mode of modes) {
        const button = mode.querySelector('button')!;
        const phrase = racine().querySelector(`#${button.getAttribute('aria-describedby')}`);
        expect(phrase?.textContent?.trim()).not.toBe('');
        expect(button.hasAttribute('mattooltip')).toBe(false);
      }
      expect(modes[0].textContent).toContain('passé figé respectés');
      expect(modes[1].textContent).toContain('Ne rouvre que ce que les changements ont invalidé');
      expect(racine().textContent).not.toContain('Recommencer de zéro');
    });

    it('reminds, for information only, a game category less well staffed than in past editions', async () => {
      createPage();
      await fixture.whenStable();
      expect(racine().textContent).not.toContain('moins bien dotée');

      seedStore(
        TestBed.inject(EtatEditionStore),
        'etat',
        etatEditionVide({
          besoin: {
            animateurs: 40,
            minimum: 32,
            manque: 0,
            typologiesEnRetrait: 2,
            statut: 'INFO',
          },
        }),
      );
      fixture.detectChanges();
      await fixture.whenStable();

      const mode = racine().querySelector('.solver-modes li')!;
      expect(mode.textContent).toContain(
        'Pour information : 2 typologie(s) moins bien dotée(s) que lors des éditions passées.',
      );
      expect(mode.querySelector('a')?.getAttribute('href')).toBe('/diagnostic?onglet=besoin');
      // Nothing to confirm: the button stays as it was.
      expect(mode.querySelector('button')?.disabled).toBe(false);
    });

    // A tab of the Planning page now: the page's title is the Planning's.
    it('names no « Calcul » page any more, and no search space', async () => {
      createPage();
      await fixture.whenStable();

      expect(racine().querySelector('h1')).toBeNull();
      expect(racine().textContent).not.toMatch(/Solveur/);
      expect(racine().textContent).not.toContain('espace de recherche');
    });

    // The relecture's progress no longer waits for a solve run from this browser.
    it('shows where the relecture stands as soon as a plan exists, and not before', async () => {
      persistedCount(0);
      createPage();
      await fixture.whenStable();
      expect(racine().querySelector('app-validation-banner')).toBeNull();

      fixture.destroy();
      persistedCount(12);
      createPage();
      await vi.waitFor(async () => {
        await fixture.whenStable();
        expect(racine().querySelector('app-validation-banner')).not.toBeNull();
      });
    });

    it('says who launched and who stopped the last run', async () => {
      jobs.listJobs.mockResolvedValue([
        jobView({
          finishedAt: '2026-08-01T11:10:00Z',
          lancePar: 'Marie',
          arretePar: 'Paul',
          arreteLe: '2026-08-01T11:09:00Z',
        }),
      ]);
      createPage();
      await vi.waitFor(async () => {
        await fixture.whenStable();
        expect(racine().textContent).toContain('Lancé par Marie.');
      });

      expect(racine().textContent).toMatch(/Arrêté par Paul à \d{2}[:h]\d{2}\./);
    });

    it('puts the plan, its reading and its publication one click away after a run', async () => {
      jobs.listJobs.mockResolvedValue([jobView()]);
      createPage();
      await vi.waitFor(async () => {
        await fixture.whenStable();
        expect(racine().querySelector('a[href="/publication"]')).not.toBeNull();
      });

      const labels = Array.from(racine().querySelectorAll('mat-card-actions a')).map((each) =>
        each.textContent!.trim(),
      );
      expect(labels).toEqual(
        expect.arrayContaining([
          'view_dayVoir le planning',
          'fact_checkRelire',
          'outgoing_mailPublier',
        ]),
      );
    });

    it('shows « Corriger » what changed since the plan before asking for a perimeter', async () => {
      const page = createPage();
      dialog.open.mockClear();

      // The dialog never closes here: only what it was opened with matters.
      void page['onSolveIncremental']();
      await vi.waitFor(() => expect(dialog.open).toHaveBeenCalledOnce());

      expect(dialog.open).toHaveBeenCalledWith(
        ReplanificationDialog,
        expect.objectContaining({ data: { depuis: '' } }),
      );
    });
  });

  describe("the solve's reading", () => {
    it('stands over its own stored analysis, and gives way to the next one', async () => {
      constraints.set(stored('2026-07-01T10:00:00Z', 'avant'));
      const page = createPage();
      await fixture.whenStable();
      expect(page['reading']()?.[0].texte).toBe('avant');

      pushResult('SOLVE', diagnostic({ lecture: [phrase('comparée')] }));
      await fixture.whenStable();
      expect(page['reading']()?.[0].texte).toBe('comparée');

      // The re-read after the solve brings the solve's own analysis: the
      // reading with its comparison still stands.
      constraints.set(stored('2026-07-01T11:00:00Z', 'la même sans comparaison'));
      await fixture.whenStable();
      expect(page['reading']()?.[0].texte).toBe('comparée');

      // A later analysis — the plan re-analysed or rewritten since.
      constraints.set(stored('2026-07-01T12:00:00Z', 'plus récente'));
      await fixture.whenStable();
      expect(page['reading']()?.[0].texte).toBe('plus récente');
    });

    it('gives way to the stored analysis once the previous plan is restored', async () => {
      constraints.set(stored('2026-07-01T10:00:00Z', 'stockée'));
      const page = createPage();
      pushResult('SOLVE', diagnostic({ lecture: [phrase('comparée')] }));
      await fixture.whenStable();
      expect(page['reading']()?.[0].texte).toBe('comparée');
      problemes.reload.mockClear();

      page['onPlanPrecedentRestaure']('Plan restauré.');
      await fixture.whenStable();

      expect(page['reading']()?.[0].texte).toBe('stockée');
      expect(problemes.reload).toHaveBeenCalledOnce();
    });
  });

  describe('applying a solve result', () => {
    // The page subscribes to both job types: a solve launched from another
    // browser lands here too, already analysed.
    it('listens to both a full solve and an incremental one', () => {
      createPage();

      expect(jobs.onResult).toHaveBeenCalledTimes(2);
      expect(handlers.get('SOLVE')).toHaveLength(1);
      expect(handlers.get('SOLVE_INCREMENTAL')).toHaveLength(1);
    });

    // The solved planning is not in the job result (it can weigh dozens of MB):
    // dropping the cached one is what makes the calendars re-read the fresh
    // plan instead of a stale in-memory copy.
    it('drops the cached planning so the display screens re-read the fresh one', () => {
      const page = createPage();

      pushResult('SOLVE', diagnostic());

      expect(planningState.set).toHaveBeenCalledExactlyOnceWith(null);
      expect(page['hardScore']()).toBe(-3);
    });

    it('keeps the feasibility report the diagnostic carries', () => {
      const page = createPage();

      pushResult('SOLVE', diagnostic({ faisabilite: report() }));

      expect(page['feasibility']()?.manqueAnimateurs).toBe(2);
    });

    // `ConstraintDiagnostic` carries no `niveau`, unlike the Contraintes page:
    // the hard part of the raw score string is the only discriminator.
    it('keeps only the constraints with a negative hard part', () => {
      const page = createPage();

      pushResult(
        'SOLVE',
        diagnostic({
          contraintes: [
            contrainte('reposObligatoire', '-14hard/0medium/0soft', 14),
            contrainte('equiteHeures', '0hard/0medium/-120soft', 30),
            contrainte('couverture', '0hard/-2medium/0soft', 2),
          ],
        }),
      );

      expect(page['hardIssues']()).toEqual([{ name: 'reposObligatoire', matchCount: 14 }]);
    });

    it('reports no hard issue on a plan that satisfies every hard rule', () => {
      const page = createPage();

      pushResult(
        'SOLVE',
        diagnostic({ contraintes: [contrainte('equiteHeures', '0hard/0medium/-120soft')] }),
      );

      expect(page['hardIssues']()).toEqual([]);
    });

    /**
     * Issue #589: the output panel is a state line, never the serialised
     * diagnostic. Everything an organiser looks for in it is read by the cards
     * above, and the dump chased away the last state or error message, which
     * shares that one panel.
     */
    it('says the solve is over instead of dumping the diagnostic in the output panel', () => {
      const page = createPage();

      pushResult('SOLVE', diagnostic({ score: '-3hard/0medium/-120soft' }));

      expect(page['output']()).not.toContain('postesNonPourvus');
      expect(page['output']()).not.toContain('-3hard/0medium/-120soft');
      expect(page['output']()).not.toContain('{');
      expect(page['output']()).toContain('Calcul terminé');
    });

    /** The sentence says which of the two it was, since the panel no longer shows the numbers. */
    it('distinguishes a feasible plan from one that is not yet', () => {
      const page = createPage();

      pushResult('SOLVE', diagnostic({ faisabilite: { ...report(), feasible: false } }));
      expect(page['output']()).toContain("n'est pas encore faisable");

      pushResult('SOLVE', diagnostic({ faisabilite: { ...report(), feasible: true } }));
      expect(page['output']()).toContain('est faisable');
    });

    it('re-reads the problem sources the solve rewrote server-side', () => {
      createPage();
      problemes.reload.mockClear();

      pushResult('SOLVE', diagnostic());

      expect(problemes.reload).toHaveBeenCalledOnce();
    });

    // This page is lazy-loaded and rebuilt on every navigation: a handler left
    // behind would stack one more copy per visit, and every stale copy would
    // keep writing into a component nobody looks at.
    it('unregisters both handlers when the page is destroyed', () => {
      createPage();
      expect(handlers.get('SOLVE')).toHaveLength(1);

      fixture.destroy();

      expect(handlers.get('SOLVE')).toEqual([]);
      expect(handlers.get('SOLVE_INCREMENTAL')).toEqual([]);
    });

    it('leaves nothing behind that would still react after the page is gone', () => {
      createPage();
      fixture.destroy();
      planningState.set.mockClear();

      pushResult('SOLVE', diagnostic());

      expect(planningState.set).not.toHaveBeenCalled();
    });

    it('ignores a result carrying no diagnostic at all', () => {
      const page = createPage();

      pushResult('SOLVE', null);

      expect(planningState.set).not.toHaveBeenCalled();
      expect(page['hardScore']()).toBeNull();
    });
  });

  describe('applying an incremental result', () => {
    // An incremental result wraps the diagnostic (issue #86) instead of being
    // one: both shapes have to land in the same state.
    it('unwraps the diagnostic an incremental result carries', () => {
      const page = createPage();

      pushResult('SOLVE_INCREMENTAL', incrementalResult());

      expect(page['hardScore']()).toBe(0);
      expect(planningState.set).toHaveBeenCalledExactlyOnceWith(null);
    });

    it('keeps the crews that moved, with the statistics that frame them', () => {
      const page = createPage();

      pushResult('SOLVE_INCREMENTAL', incrementalResult());

      expect(page['incrementalStats']()?.postesLiberes).toBe(20);
      expect(page['incrementalChangements']().map((row) => row.standId)).toEqual([
        'tir',
        'quilles',
      ]);
    });

    // The diff would otherwise describe a planning that no longer exists.
    it('clears the incremental diff as soon as a full solve replaces the plan', () => {
      const page = createPage();
      pushResult('SOLVE_INCREMENTAL', incrementalResult());
      expect(page['incrementalStats']()).not.toBeNull();

      pushResult('SOLVE', diagnostic());

      expect(page['incrementalStats']()).toBeNull();
      expect(page['incrementalChangements']()).toEqual([]);
    });
  });

  // Issue #274: a solve announced its own score and never the one it
  // replaced, so re-solving a good plan read as a success — "0 hard" — while
  // costing medium points nobody was shown.
  describe('the plan a solve replaced', () => {
    const resultat = (previousPlan: PreviousPlan | null): unknown => ({
      diagnostic: diagnostic({ score: '0hard/-7434medium/-564soft', hardScore: 0 }),
      previousPlan,
    });

    it('compares the score before and after the solve', () => {
      const page = createPage();

      pushResult(
        'SOLVE',
        resultat({ snapshotId: 12, score: '0hard/-6232medium/-920soft', degraded: true }),
      );

      expect(page['planPrecedent']()?.score).toBe('0hard/-6232medium/-920soft');
      expect(page['score']()).toBe('0hard/-7434medium/-564soft');
      expect(page['planPrecedent']()?.degraded).toBe(true);
    });

    // The whole point is to be believed: flagging a solve that improved things
    // would train the user to ignore the flag.
    it('flags nothing when the solve improved the plan', () => {
      const page = createPage();

      pushResult(
        'SOLVE',
        resultat({ snapshotId: 12, score: '0hard/-9000medium/-999soft', degraded: false }),
      );

      expect(page['planPrecedent']()?.degraded).toBe(false);
    });

    it('keeps the snapshot to go back to even when its score is unknown', () => {
      const page = createPage();

      pushResult('SOLVE', resultat({ snapshotId: 12, score: null, degraded: false }));

      expect(page['planPrecedent']()?.snapshotId).toBe(12);
      expect(page['planPrecedent']()?.score).toBeNull();
    });

    it('keeps no previous plan on the first solve of an edition', () => {
      const page = createPage();

      pushResult('SOLVE', resultat(null));

      expect(page['planPrecedent']()).toBeNull();
    });

    // A job that finished before this shipped answers a bare diagnostic: it
    // must still display, minus the comparison.
    it('still displays a result carrying no previous plan at all', () => {
      const page = createPage();

      pushResult('SOLVE', diagnostic({ hardScore: 0 }));

      expect(page['hardScore']()).toBe(0);
      expect(page['planPrecedent']()).toBeNull();
    });
  });

  /** Persisted-plan count the page reads at load and after every result. */
  function persistedCount(assignments: number | null): void {
    planningApi.persistedCount.mockResolvedValue(assignments === null ? {} : { assignments });
  }

  /**
   * Where a full solve starts from (issue #174): said before the click, said
   * again in the recap, and the only cold start there is asks first.
   */
  describe('where the solve starts from', () => {
    it('announces a cold start, and offers no « Recommencer de zéro », without a plan', async () => {
      persistedCount(0);
      const page = createPage();
      await fixture.whenStable();

      expect(page['pointDeDepart']()).toContain('Aucun plan enregistré');
      expect(page['planEnregistre']()).toBe(false);
    });

    it('announces the saved plan it will restart from', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();

      expect(page['pointDeDepart']()).toContain('12 affectations');
      expect(page['pointDeDepart']()).toContain('repart du plan enregistré');
      expect(page['planEnregistre']()).toBe(true);
    });

    it('says nothing rather than something wrong when the count cannot be read', async () => {
      persistedCount(null);
      const page = createPage();
      await fixture.whenStable();

      expect(page['pointDeDepart']()).toBe('');
      expect(page['planEnregistre']()).toBe(false);
    });

    // The recap puts these in words (`solve-recap.spec.ts`); the page's part
    // is to pick them out of the result, and to hold nothing on a payload from
    // before the feature.
    it('keeps where the solve started from, and whom it would disturb', () => {
      const page = createPage();

      pushResult('SOLVE', {
        diagnostic: diagnostic({ hardScore: 0 }),
        previousPlan: null,
        reamorcage: { mode: 'PLAN_COURANT', postes: 10, postesLiberes: 2, postesPasses: 0 },
        impactPublication: { personnes: 12, publieLe: '2026-09-01T10:00:00Z' },
      });
      expect(page['reamorcageEffectue']()).toEqual({
        mode: 'PLAN_COURANT',
        postes: 10,
        postesLiberes: 2,
        postesPasses: 0,
      });
      expect(page['impactPublication']()).toEqual({
        personnes: 12,
        publieLe: '2026-09-01T10:00:00Z',
      });

      pushResult('SOLVE', diagnostic({ hardScore: 0 }));
      expect(page['reamorcageEffectue']()).toBeNull();
      expect(page['impactPublication']()).toBeNull();
    });

    // The diffusion moved to « Export & publication » (issue #320): this page
    // solves, and nothing here reads who would be informed. The panel reads it
    // when that screen opens, which is after the solve by construction.
    it('reads the last publication once, and never again after a solve', async () => {
      createPage();
      await vi.waitFor(() => expect(planningApi.publicationPreview).toHaveBeenCalledOnce());

      pushResult('SOLVE', diagnostic());

      // The date only feeds the « Recommencer de zéro » warning, and a solve
      // does not change when the plan was last published.
      expect(planningApi.publicationPreview).toHaveBeenCalledOnce();
    });

    it('says under the button how long it may take, and that one may work elsewhere', async () => {
      createPage();
      await fixture.whenStable();

      expect(racine().querySelector('.solver-modes li')?.textContent).toContain(
        "Jusqu'à 10 min ; vous pouvez travailler ailleurs, vous serez prévenu à la fin.",
      );
    });

    it('lets a double click plan the run once, and greys the buttons until the server answered', async () => {
      persistedCount(0);
      let repondre: (valeur: object) => void = () => undefined;
      jobs.submitSolveFromReferenceData.mockImplementationOnce(
        () => new Promise<object>((resolve) => (repondre = resolve)),
      );
      const page = createPage();
      await fixture.whenStable();

      const premier = page['onTimefoldSolve']();
      const second = page['onTimefoldSolve']();
      await fixture.whenStable();
      const boutons = Array.from(
        racine().querySelectorAll<HTMLButtonElement>('.solver-modes button'),
      );
      expect(boutons.every((bouton) => bouton.disabled)).toBe(true);

      repondre({});
      await Promise.all([premier, second]);
      await fixture.whenStable();

      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledOnce();
      expect(boutons.some((bouton) => bouton.disabled)).toBe(false);
    });

    it('takes « Calcul en cours » back when the solve ends without a result', async () => {
      persistedCount(0);
      jobs.submitSolveFromReferenceData.mockImplementationOnce(() => {
        activeJob.set(tracked());
        return Promise.resolve({});
      });
      const page = createPage();
      await fixture.whenStable();

      await page['onTimefoldSolve']();
      await fixture.whenStable();
      expect(page['output']()).toContain('Calcul en cours sur le serveur');

      activeJob.set(null);
      await fixture.whenStable();
      expect(page['output']()).toBe('');
    });

    it('sends the default start with the everyday button, and nothing else', async () => {
      const page = createPage();

      await page['onTimefoldSolve']();

      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUTO',
        undefined,
      );
    });

    it('launches without asking when there is no plan to lose', async () => {
      persistedCount(0);
      const page = createPage();
      await fixture.whenStable();

      await page['onTimefoldSolve']();

      expect(confirm.askWithOption).not.toHaveBeenCalled();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUTO',
        undefined,
      );
    });

    it('asks with the box « Recommencer de zéro » unticked, and keeps the plan when left so', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();
      confirm.askWithOption.mockResolvedValueOnce({ checked: false });

      await page['onTimefoldSolve']();

      expect(confirm.askWithOption).toHaveBeenCalledWith(
        expect.objectContaining({
          title: 'Calculer le planning ?',
          message: expect.stringContaining('12 affectations'),
          option: expect.objectContaining({
            label: expect.stringContaining('Recommencer de zéro'),
            checked: false,
          }),
        }),
      );
      expect(confirm.ask).not.toHaveBeenCalled();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUTO',
        undefined,
      );
    });

    it('launches nothing when the confirmation is dismissed', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();
      confirm.askWithOption.mockResolvedValueOnce(null);

      await page['onTimefoldSolve']();

      expect(jobs.submitSolveFromReferenceData).not.toHaveBeenCalled();
    });

    it('asks again before starting over from scratch, and does nothing when refused', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();
      confirm.askWithOption.mockResolvedValueOnce({ checked: true });
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      expect(confirm.ask).toHaveBeenCalledWith(
        expect.objectContaining({ title: 'Recommencer de zéro ?', danger: true }),
      );
      expect(jobs.submitSolveFromReferenceData).not.toHaveBeenCalled();
    });

    it('asks before interrupting a running staffing check, and launches nothing when refused', async () => {
      persistedCount(12);
      verification.set({
        editionId: 'E1',
        id: 3,
        effectif: 153,
        lanceeLe: '2026-10-02T06:55:39Z',
        plafondSecondes: 480,
      });
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      expect(confirm.ask).toHaveBeenCalledWith(
        expect.objectContaining({ title: 'Interrompre la vérification du besoin ?', danger: true }),
      );
      expect(jobs.submitSolveFromReferenceData).not.toHaveBeenCalled();
    });

    it('starts cold, by name, once the user ticked the box and confirmed', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();
      confirm.askWithOption.mockResolvedValueOnce({ checked: true });
      confirm.ask.mockResolvedValueOnce(true);

      await page['onTimefoldSolve']();

      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUCUN',
        undefined,
      );
    });

    // ADR 0069: the reviewed days a cold start keeps are named before it runs.
    it('says which reviewed days starting over keeps, and how many lose their review', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();
      const validations = TestBed.inject(ValidationsStore);
      vi.spyOn(validations, 'progression').mockReturnValue({
        journees: 4,
        journeesValidees: 3,
        joursValides: ['2026-07-08', '2026-07-09', '2026-07-10'],
      });
      vi.spyOn(validations, 'keptByColdStart').mockResolvedValue([
        { jour: '2026-07-08', motif: 'PASSE' },
        { jour: '2026-07-10', motif: 'VERROU' },
      ]);
      confirm.askWithOption.mockResolvedValueOnce({ checked: true });
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      const message = (confirm.ask.mock.calls[0][0] as { message: string }).message;
      expect(message).toContain('1 journée(s) relue(s) perdront leur relecture.');
      expect(message).toContain('08/07 (déjà travaillée)');
      expect(message).toContain('10/07 (verrouillée)');
    });

    it('says nothing of reviews on an edition nobody reviews', async () => {
      persistedCount(12);
      const page = createPage();
      await fixture.whenStable();
      const validations = TestBed.inject(ValidationsStore);
      vi.spyOn(validations, 'progression').mockReturnValue({
        journees: 4,
        journeesValidees: 0,
        joursValides: [],
      });
      const kept = vi.spyOn(validations, 'keptByColdStart');
      confirm.askWithOption.mockResolvedValueOnce({ checked: true });
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      expect(kept).not.toHaveBeenCalled();
      expect((confirm.ask.mock.calls[0][0] as { message: string }).message).not.toContain(
        'relecture',
      );
    });
  });

  // Issue #30: a run that cannot come out at zero hard is machine time the
  // organiser gets nothing out of, and the cause only shows once it is over.
  describe('before spending solver time on an impossible problem', () => {
    const bloquante: CauseInfaisabilite = {
      type: 'CONTRAINTES_AD_HOC_CONTRADICTOIRES',
      severite: 'CRITIQUE',
      message: "L'ajustement C01 contredit un autre ajustement.",
      creneauId: null,
      date: null,
      heureDebut: null,
      heureFin: null,
      standIds: [],
      contrainteIds: ['C01'],
      demande: 0,
      capacite: 0,
      manque: 0,
    };

    it('does not ask when nothing blocks', async () => {
      const page = createPage();
      await fixture.whenStable();

      await page['onTimefoldSolve']();

      expect(confirm.ask).not.toHaveBeenCalled();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalled();
    });

    it('names the blocking cause and does nothing when refused', async () => {
      causesBloquantes.set([bloquante]);
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      expect(confirm.ask).toHaveBeenCalledWith(
        expect.objectContaining({ title: 'Lancer malgré un problème bloquant ?', danger: true }),
      );
      await expect(confirm.ask.mock.calls.at(-1)![0].detail).resolves.toContain('C01');
      expect(jobs.submitSolveFromReferenceData).not.toHaveBeenCalled();
    });

    // A dialog is not the Problèmes screen: three sentences, then a count.
    it('spells out three causes and counts the rest', async () => {
      causesBloquantes.set(
        ['C01', 'C02', 'C03', 'C04', 'C05'].map((id) => ({
          ...bloquante,
          message: `L'ajustement ${id} contredit un autre ajustement.`,
          contrainteIds: [id],
        })),
      );
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      const detail = await confirm.ask.mock.calls.at(-1)![0].detail;
      expect(detail).toContain('C01');
      expect(detail).toContain('C03');
      expect(detail).not.toContain('C04');
      expect(detail).toContain('2');
    });

    it('launches anyway once the user said so', async () => {
      causesBloquantes.set([bloquante]);
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(true);

      await page['onTimefoldSolve']();

      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUTO',
        undefined,
      );
    });

    // Two dialogs on one click would be one too many: the blocking question
    // comes first, and « Calculer » asks its own only after it.
    it('asks it before the start question, and stops there when refused', async () => {
      causesBloquantes.set([bloquante]);
      planningApi.persistedCount.mockResolvedValue({ assignments: 12 });
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      expect(confirm.ask).toHaveBeenCalledTimes(1);
      expect(confirm.askWithOption).not.toHaveBeenCalled();
      expect(jobs.submitSolveFromReferenceData).not.toHaveBeenCalled();
    });
  });

  describe('an entry typed and not saved', () => {
    afterEach(() => modifiedForms.unsavedEntries.mockReturnValue([]));

    it('asks before solving without it, names it, and does nothing when refused', async () => {
      modifiedForms.unsavedEntries.mockReturnValue([{ key: 'k', label: 'la fiche du stand S1' }]);
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(false);

      await page['onTimefoldSolve']();

      expect(confirm.ask).toHaveBeenCalledWith(
        expect.objectContaining({ title: 'Calculer sans la saisie en cours ?' }),
      );
      await expect(confirm.ask.mock.calls.at(-1)![0].detail).resolves.toContain(
        'la fiche du stand S1',
      );
      expect(jobs.submitSolveFromReferenceData).not.toHaveBeenCalled();
    });

    it('solves once the user said so', async () => {
      modifiedForms.unsavedEntries.mockReturnValue([{ key: 'k', label: 'un nouveau stand' }]);
      const page = createPage();
      await fixture.whenStable();
      confirm.ask.mockResolvedValueOnce(true);

      await page['onTimefoldSolve']();

      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUTO',
        undefined,
      );
    });

    it('changes nothing when nothing is being typed', async () => {
      const page = createPage();
      await fixture.whenStable();

      await page['onTimefoldSolve']();

      expect(confirm.ask).not.toHaveBeenCalled();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalled();
    });
  });

  describe('the first feasible plan (issue #764)', () => {
    // The plan is usable minutes before the run ends; the page says so while
    // the solve goes on, and offers to keep that plan rather than wait.
    it('says nothing while the running plan is not feasible yet', () => {
      solverBusy.set(true);
      activeJob.set(tracked());
      feasibleSince.set(null);
      const page = createPage();

      expect(page['planFaisableDepuis']()).toBe('');
    });

    it('announces how long the plan has been feasible, while the solve runs', () => {
      solverBusy.set(true);
      activeJob.set(tracked({ feasibleAtSeconds: 42 }));
      feasibleSince.set(75);
      const page = createPage();

      expect(page['planFaisableDepuis']()).toContain('Plan faisable depuis');
      expect(page['planFaisableDepuis']()).toContain('1m 15s');
    });

    // A screen reader hears the turning point once, never the duration that
    // ticks every second — nor the countdown to the end at the latest.
    it('speaks the feasible plan once, and never the ticking durations', async () => {
      solverBusy.set(true);
      activeJob.set(tracked({ feasibleAtSeconds: 42 }));
      feasibleSince.set(75);
      estimatedEnd.set(Date.now() + 192_000);
      createPage();
      await fixture.whenStable();
      const racine = fixture.nativeElement as HTMLElement;
      const region = racine.querySelector('p.visually-hidden[role="status"]')!;
      const annonce = region.textContent!.trim();

      feasibleSince.set(76);
      await fixture.whenStable();

      expect(annonce).toContain('Plan faisable');
      expect(annonce).not.toContain('1m 15s');
      expect(region.textContent!.trim()).toBe(annonce);
      expect(racine.textContent).toContain('Fin au plus tard');
      expect(racine.querySelector('[aria-live]:not([aria-live="off"])')).toBeNull();
    });

    it('falls silent once the solve is over', () => {
      solverBusy.set(false);
      activeJob.set(null);
      feasibleSince.set(75);
      const page = createPage();

      expect(page['planFaisableDepuis']()).toBe('');
    });

    it('« Arrêter et garder ce plan » stops the job once confirmed', async () => {
      solverBusy.set(true);
      activeJob.set(tracked({ feasibleAtSeconds: 42 }));
      feasibleSince.set(75);
      confirm.ask.mockResolvedValueOnce(true);
      const page = createPage();

      await page['onStopAndKeep']();

      expect(confirm.ask).toHaveBeenCalledWith(
        expect.objectContaining({ title: 'Arrêter et garder ce plan' }),
      );
      expect(jobs.cancel).toHaveBeenCalledWith('j1');
    });

    it('hands the focus to « Calculer le planning » once stopped, the stop button leaving with the solve', async () => {
      solverBusy.set(true);
      activeJob.set(tracked({ feasibleAtSeconds: 42 }));
      confirm.ask.mockResolvedValueOnce(true);
      const page = createPage();
      await fixture.whenStable();

      await page['onArreterSolveur']();
      solverBusy.set(false);
      await fixture.whenStable();

      expect(document.activeElement).toBe(racine().querySelector('.solver-modes button'));
    });

    it('« Arrêter et garder ce plan » does nothing when the stop is declined', async () => {
      solverBusy.set(true);
      activeJob.set(tracked({ feasibleAtSeconds: 42 }));
      feasibleSince.set(75);
      confirm.ask.mockResolvedValueOnce(false);
      const page = createPage();
      const before = jobs.cancel.mock.calls.length;

      await page['onStopAndKeep']();

      expect(jobs.cancel.mock.calls).toHaveLength(before);
    });
  });

  describe('why the solver actions are locked', () => {
    // A disabled button with no explanation is the classic dead end: the user
    // clicks, nothing happens, and nothing says another browser holds the lock.
    it('says nothing while nothing holds the lock', () => {
      const page = createPage();

      expect(page['raisonVerrou']()).toBe('');
    });

    it('names a running job, whoever started it', () => {
      solverBusy.set(true);
      activeJob.set(tracked());
      const page = createPage();

      expect(page['raisonVerrou']()).toBe('Un calcul est en cours (autre navigateur).');
    });

    // Pessimistic before the first server answer: the service reports busy
    // while it does not know yet, and the page has to say so rather than name
    // a job it cannot describe.
    it('explains the unknown state before the first server answer', () => {
      solverBusy.set(true);
      activeJob.set(null);
      const page = createPage();

      expect(page['raisonVerrou']()).toContain("n'est pas encore connu");
    });

    // The export moved to « Export & publication » (issue #320), and with it
    // the only reason this page could be blocked by something other than the
    // solver: the lock reason is now the solver's, and only the solver's.
    it('names nothing but the solver, now that the exports left the page', () => {
      const page = createPage();

      expect(page['raisonVerrou']()).toBe('');
    });

    it('goes back to silence once the job ends', () => {
      solverBusy.set(true);
      activeJob.set(tracked());
      const page = createPage();
      expect(page['raisonVerrou']()).not.toBe('');

      solverBusy.set(false);
      activeJob.set(null);

      expect(page['raisonVerrou']()).toBe('');
    });
  });

  describe('the last completed run', () => {
    // `listJobs()` is submitted-desc and jobs never overlap, so the first
    // entry with a finishedAt is the most recent run.
    it('takes the most recent finished job', async () => {
      jobs.listJobs.mockResolvedValue([
        jobView({ id: 'running', status: 'RUNNING', finishedAt: null }),
        jobView({ id: 'done', finishedAt: '2026-08-01T12:00:00Z' }),
        jobView({ id: 'older', finishedAt: '2026-07-01T12:00:00Z' }),
      ]);

      const page = createPage();
      await vi.waitFor(() => expect(page['lastRunAt']()).not.toBeNull());

      expect(page['lastRunAt']()).toBe('2026-08-01T12:00:00Z');
    });

    it('reports no run when none has ever finished', async () => {
      jobs.listJobs.mockResolvedValue([jobView({ status: 'RUNNING', finishedAt: null })]);

      const page = createPage();
      await vi.waitFor(() => expect(jobs.listJobs).toHaveBeenCalled());

      expect(page['lastRunAt']()).toBeNull();
    });

    // Best-effort: the page still works without the history.
    it('survives a history the server refuses to serve', async () => {
      jobs.listJobs.mockRejectedValue(new Error('Historique indisponible.'));

      const page = createPage();
      await vi.waitFor(() => expect(jobs.listJobs).toHaveBeenCalled());

      expect(page['lastRunAt']()).toBeNull();
      expect(notifications.notify).not.toHaveBeenCalled();
    });

    it('re-reads the history after a solve lands', async () => {
      createPage();
      await vi.waitFor(() => expect(jobs.listJobs).toHaveBeenCalledOnce());

      pushResult('SOLVE', diagnostic());

      expect(jobs.listJobs).toHaveBeenCalledTimes(2);
    });
  });

  describe('a job started somewhere else', () => {
    // `TestBed.tick()` and not an awaited microtask: the explanation is written
    // by an `effect`, which only runs on a change-detection pass. Awaiting a
    // promise lets the assertion run before the effect ever fires, which makes
    // the negative test below vacuous — it passed against a mutant that wrote
    // the message for my own jobs too.
    it('explains the lock in the output panel when the job is not mine', () => {
      const page = createPage();

      activeJob.set(tracked({ mine: false }));
      TestBed.tick();

      expect(page['output']()).toContain('La saisie est suspendue pendant le calcul.');
      expect(page['output']()).toContain('autre navigateur');
    });

    it('says nothing when the running job is mine', () => {
      const page = createPage();

      activeJob.set(tracked({ mine: true }));
      TestBed.tick();

      expect(page['output']()).toBe('');
    });
  });

  describe('« Réglages avancés »', () => {
    const bouton = () => racine().querySelector('app-reglages-avances button');

    it('is not offered when it would unfold nothing', async () => {
      createPage();
      await fixture.whenStable();

      expect(bouton()).toBeNull();
    });

    // The card that would read it lives behind the button: the page reads it.
    it('reads the last curve itself, the card being folded away', async () => {
      createPage();
      await fixture.whenStable();

      expect(jobs.chargerCourbeScore).toHaveBeenCalled();
    });

    it('is offered once a finished run left a curve', async () => {
      createPage();
      scoreTraceEdition.set({
        jobId: 'j',
        editionId: 'festival-2026',
        generation: 1,
        intervalleMs: 1000,
        dureeMs: 1000,
        termine: true,
        points: [{ tempsMs: 0, hard: 0, medium: 0, soft: 0 }],
      });
      await fixture.whenStable();

      expect(bouton()).not.toBeNull();
    });

    it('is offered on an instance with a compute machine', async () => {
      machineApi.read.mockResolvedValue(machine({ configured: true }));
      createPage();
      await fixture.whenStable();

      expect(bouton()).not.toBeNull();
    });
  });

  // ADR 0086: a full solve may run on a compute machine instead of here.
  describe('the compute machine', () => {
    it('shows nothing of it on an instance without one, and sends no choice', async () => {
      const page = createPage();
      await fixture.whenStable();

      expect(racine().querySelector('mat-button-toggle-group.solver-lieu')).toBeNull();
      await page['onTimefoldSolve']();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenCalledWith(
        undefined,
        false,
        'AUTO',
        undefined,
      );
    });

    it('preselects the instance default and sends the choice made', async () => {
      machineApi.read.mockResolvedValue(machine({ configured: true, remoteByDefault: true }));
      const page = createPage();
      await fixture.whenStable();
      // Where the solve runs is folded under « Réglages avancés » (ADR 0090).
      page['avance'].basculer();
      await fixture.whenStable();

      expect(racine().querySelector('mat-button-toggle-group.solver-lieu')).not.toBeNull();
      await page['onTimefoldSolve']();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenLastCalledWith(
        undefined,
        false,
        'AUTO',
        true,
      );

      page['distant'].set(false);
      await page['onTimefoldSolve']();
      expect(jobs.submitSolveFromReferenceData).toHaveBeenLastCalledWith(
        undefined,
        false,
        'AUTO',
        false,
      );
    });

    it('shows the place toggle, folded, once it differs from the default', async () => {
      machineApi.read.mockResolvedValue(machine({ configured: true, remoteByDefault: true }));
      const page = createPage();
      await fixture.whenStable();
      expect(racine().querySelector('mat-button-toggle-group.solver-lieu')).toBeNull();

      page['distant'].set(false);
      await fixture.whenStable();
      expect(racine().querySelector('mat-button-toggle-group.solver-lieu')).not.toBeNull();
    });

    it('says the machine is being prepared while the job waits for it', async () => {
      const page = createPage();
      activeJob.set(tracked({ remote: true, remoteStage: 'PREPARING' }));
      await fixture.whenStable();

      expect(page['etapeDistante']()).toContain('Préparation de la machine de calcul');
      expect(racine().textContent).toContain('Préparation de la machine de calcul');

      activeJob.set(tracked({ remote: true, remoteStage: 'SOLVING' }));
      expect(page['etapeDistante']()).toBe('Calcul en cours sur la machine de calcul.');
    });

    it('reads the worker settings once, not on every job', async () => {
      createPage();
      await fixture.whenStable();

      activeJob.set(tracked());
      TestBed.tick();
      await fixture.whenStable();

      expect(machineApi.read).toHaveBeenCalledTimes(1);
    });
  });
});
