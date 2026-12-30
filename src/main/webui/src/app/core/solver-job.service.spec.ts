import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from './api.service';
import { EditionStore } from './edition.store';
import { NotificationService } from './notification.service';
import { SolverJobService } from './solver-job.service';
import type { JobView } from './models';

const POLL_INTERVAL_MS = 2000;

function job(overrides: Partial<JobView> = {}): JobView {
  return {
    id: 'job-1',
    type: 'SOLVE',
    status: 'RUNNING',
    editionId: 'ed-1',
    editionNom: 'Année 2026',
    secondsLimit: 30,
    submittedAt: '2026-07-01T10:00:00Z',
    startedAt: '2026-07-01T10:00:00Z',
    finishedAt: null,
    elapsedSeconds: 3,
    error: null,
    result: null,
    ...overrides,
  };
}

/**
 * Fake ApiService driving the poll loop: `activeResponses` is consumed one
 * entry per `/api/jobs/active` call, so a test can script "running, then idle".
 */
class FakeApi {
  activeResponses: { status: number; body: JobView | null }[] = [];
  jobsById: Record<string, JobView> = {};
  /** What `/api/jobs/file` answers: the solves planned behind the running one. */
  file: JobView[] = [];
  /** Next answer of a submit: a JobView to return, or an error to throw. */
  postResult: JobView | HttpErrorResponse | null = null;

  getResponse = vi.fn(() =>
    Promise.resolve(this.activeResponses.shift() ?? { status: 204, body: null }),
  );
  get = vi.fn((url: string) => {
    if (url === '/api/jobs/file') {
      return Promise.resolve(this.file);
    }
    const id = url.replace('/api/jobs/', '');
    if (!(id in this.jobsById)) {
      return Promise.reject(new Error(`Unexpected GET ${url}`));
    }
    return Promise.resolve(this.jobsById[id]);
  });
  postPreservingHttpError = vi.fn((_url: string, _payload?: unknown) => {
    if (this.postResult instanceof HttpErrorResponse) {
      return Promise.reject(this.postResult);
    }
    return Promise.resolve(this.postResult);
  });
  /** `GET /api/jobs/{id}` keeping its status: an unknown job is the 404 of a restarted server. */
  getPreservingHttpError = vi.fn((url: string) => {
    const id = url.replace('/api/jobs/', '');
    return id in this.jobsById
      ? Promise.resolve(this.jobsById[id])
      : Promise.reject(new HttpErrorResponse({ status: 404 }));
  });
  delete = vi.fn(() => Promise.resolve(undefined));
}

/** What a finished solve reports when a test does not care about its payload. */
const DEFAULT_JOB_RESULT = { score: '0hard/0medium/0soft' };

/** 409 the server answers when something already covers this run. */
function conflict(view: JobView): HttpErrorResponse {
  return new HttpErrorResponse({ status: 409, error: view });
}

/** Answers "a job is running" for as many polls as a test needs. */
function alwaysRunning(api: FakeApi, view: JobView = job()): void {
  api.getResponse = vi.fn(() => Promise.resolve({ status: 200, body: view }));
}

describe('SolverJobService', () => {
  let service: SolverJobService;
  let api: FakeApi;
  let notifications: {
    notify: ReturnType<typeof vi.fn>;
    notifyFeasibility: ReturnType<typeof vi.fn>;
    requestDesktopPermission: ReturnType<typeof vi.fn>;
  };
  /** What EditionStore reports as the edition this browser works on. */
  let editionCourante: { id: string } | null;

  beforeEach(() => {
    vi.useFakeTimers();
    api = new FakeApi();
    notifications = {
      notify: vi.fn(),
      notifyFeasibility: vi.fn(),
      requestDesktopPermission: vi.fn(),
    };
    editionCourante = { id: 'ed-1' };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        SolverJobService,
        { provide: ApiService, useValue: api },
        { provide: EditionStore, useValue: { courant: () => editionCourante } },
        { provide: NotificationService, useValue: notifications },
      ],
    });
    service = TestBed.inject(SolverJobService);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  /** Plays "a job is running", then "the solver is idle", so a job completes. */
  async function runJobToCompletion(
    result: unknown = DEFAULT_JOB_RESULT,
    status: JobView['status'] = 'COMPLETED',
  ): Promise<void> {
    api.activeResponses = [
      { status: 200, body: job() },
      { status: 204, body: null },
    ];
    api.jobsById['job-1'] = job({ status, finishedAt: '2026-07-01T10:00:30Z', result });
    service.start();
    await vi.advanceTimersByTimeAsync(0);
    await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);
    await vi.advanceTimersByTimeAsync(0);
  }

  describe('onResult', () => {
    it('dispatches the payload of a finished job to every registered handler', async () => {
      const first = vi.fn();
      const second = vi.fn();
      service.onResult('SOLVE', first);
      service.onResult('SOLVE', second);

      await runJobToCompletion({ score: '0hard/0medium/0soft', postesNonPourvus: 0 });

      expect(first).toHaveBeenCalledTimes(1);
      expect(second).toHaveBeenCalledTimes(1);
      expect(first.mock.calls[0][0]).toEqual({ score: '0hard/0medium/0soft', postesNonPourvus: 0 });
    });

    it('stops dispatching to a handler once its returned disposer is called', async () => {
      const kept = vi.fn();
      const disposed = vi.fn();
      service.onResult('SOLVE', kept);
      const stop = service.onResult('SOLVE', disposed);

      stop();
      await runJobToCompletion();

      expect(kept).toHaveBeenCalledTimes(1);
      expect(disposed).not.toHaveBeenCalled();
    });

    it('never dispatches to a handler registered for another job type', async () => {
      const incremental = vi.fn();
      service.onResult('SOLVE_INCREMENTAL', incremental);

      await runJobToCompletion();

      expect(incremental).not.toHaveBeenCalled();
    });
  });

  describe('what the end of a job says', () => {
    const latest = () => notifications.notify.mock.calls.at(-1)![0];

    it('counts the empty seats in words, never the raw score', async () => {
      await runJobToCompletion({ score: '-2hard/0medium/0soft', postesNonPourvus: 2 });

      expect(latest().title).toContain(' : terminé en ');
      expect(latest().message).toBe('2 siège(s) non pourvu(s).');
    });

    it('says so when every seat is held', async () => {
      await runJobToCompletion({ score: '0hard/0medium/0soft', postesNonPourvus: 0 });

      expect(latest().message).toBe('Tous les sièges sont pourvus.');
    });

    it.each<[JobView['status'], string]>([
      ['FAILED', 'échec'],
      ['CANCELLED', 'annulation'],
      ['INTERROMPU', 'arrêt du serveur'],
    ])('names a %s job without agreeing with its label', async (status, libelle) => {
      await runJobToCompletion(null, status);

      expect(latest().title).toMatch(new RegExp(` : ${libelle}$`));
    });
  });

  describe('file d’attente', () => {
    it('publie la file telle que le serveur la rapporte', async () => {
      api.activeResponses = [{ status: 200, body: job() }];
      api.file = [
        job({ id: 'job-2', status: 'QUEUED', editionId: 'ed-2', editionNom: 'Canicule' }),
      ];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.file().map((planifie) => planifie.id)).toEqual(['job-2']);
    });

    it('une tâche planifiée ne prend pas le solveur et ne verrouille pas sa saisie', async () => {
      // Le job en cours porte sur une AUTRE édition que celle du navigateur :
      // c'est tout l'intérêt de la file, préparer ed-1 pendant que ed-2 tourne.
      api.activeResponses = [{ status: 200, body: job({ id: 'job-2', editionId: 'ed-2' }) }];
      api.file = [job({ id: 'job-3', status: 'QUEUED', editionId: 'ed-1' })];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.activeJob()?.id).toBe('job-2');
      // La tâche planifiée sur ed-1 ne gèle pas la saisie de ed-1.
      expect(service.editingLocked()).toBe(false);
    });

    it('demande explicitement la mise en file et n’adopte pas la tâche planifiée', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      api.postResult = job({ id: 'job-9', status: 'QUEUED' });

      const planifie = await service.submitSolveFromReferenceData(120, true);

      expect(api.postPreservingHttpError.mock.calls[0][0]).toContain('enFile=true');
      expect(planifie.status).toBe('QUEUED');
      // Planifiée n'est pas démarrée : rien ne doit prendre la place du job actif.
      expect(service.activeJob()).toBeNull();
    });

    it('sends where to solve only when asked, beside the start point', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      api.postResult = job({ id: 'job-9', status: 'QUEUED' });

      await service.submitSolveFromReferenceData(undefined, false, 'AUCUN', true);
      await service.submitSolveFromReferenceData(undefined, false);

      expect(api.postPreservingHttpError.mock.calls[0][0]).toBe(
        '/api/solve/async/reference-data?reamorcage=AUCUN&distant=true',
      );
      expect(api.postPreservingHttpError.mock.calls[1][0]).toBe('/api/solve/async/reference-data');
    });

    it('starts no end estimate while the compute machine is being prepared', async () => {
      api.activeResponses = [
        {
          status: 200,
          body: job({ id: 'job-3', status: 'RUNNING', remote: true, remoteStage: 'PREPARING' }),
        },
      ];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.activeJob()?.remoteStage).toBe('PREPARING');
      expect(service.estimatedEndMs()).toBeNull();
    });

    it('reconnaît comme sienne la tâche qu’elle a planifiée quand elle démarre', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      api.postResult = job({ id: 'job-9', status: 'QUEUED' });
      // A server that just answered QUEUED also lists that job in its queue:
      // without this the fake contradicts itself, and the poll pace derived
      // from the queue would read "nothing pending".
      api.file = [job({ id: 'job-9', status: 'QUEUED' })];
      await service.submitSolveFromReferenceData(120, true);

      // Le serveur la promeut : elle arrive par le poll, pas par un submit.
      api.activeResponses = [{ status: 200, body: job({ id: 'job-9', status: 'RUNNING' }) }];
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);

      expect(service.activeJob()?.id).toBe('job-9');
      // Sans quoi l'IHM annoncerait un démarrage « depuis une autre session ».
      expect(service.activeJob()?.mine).toBe(true);
    });

    it('distingue « déjà en cours » de « déjà planifiée » sur un 409', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      api.postResult = conflict(job({ id: 'job-2', status: 'RUNNING' }));
      await expect(service.submitSolveFromReferenceData(120)).rejects.toThrow(/déjà en cours/);

      // Le 409 « en cours » a fait découvrir job-2 : c'est voulu, il tient
      // vraiment le solveur.
      expect(service.activeJob()?.id).toBe('job-2');

      api.postResult = conflict(job({ id: 'job-3', status: 'QUEUED' }));
      await expect(service.submitSolveFromReferenceData(120, true)).rejects.toThrow(
        /déjà planifiée/,
      );
      // Une tâche seulement planifiée, elle, ne prend la place de personne.
      expect(service.activeJob()?.id).toBe('job-2');
    });

    it('shows the sentence of a 409 that is not a job — the instance quota — and adopts nothing', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      notifications.notify.mockClear();
      const quota =
        'Cette instance limite le calcul à 12 résolutions par heure. Prochaine résolution possible à 14:32.';
      api.postResult = new HttpErrorResponse({ status: 409, error: { message: quota } });

      await expect(service.submitSolveFromReferenceData(120)).rejects.toThrow(quota);
      await expect(
        service.submitSolveIncremental({ animateurIds: [], jours: [], standIds: [] }),
      ).rejects.toThrow(quota);

      // Taken for a job, the refusal would have installed a phantom run.
      expect(service.activeJob()).toBeNull();
      expect(notifications.notify).toHaveBeenCalledTimes(2);
      expect(notifications.notify.mock.calls[0][0].message).toBe(quota);
      expect(notifications.notify.mock.calls[0][0].variant).toBe('error');
    });

    it('shows the queue cap refusal as it is worded, without inventing an edition', async () => {
      api.activeResponses = [{ status: 200, body: job() }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      const cap =
        "Cette instance limite la file d'attente du solveur à 2 résolutions planifiées. Attendez qu'une résolution démarre, ou retirez-en une de la file.";
      api.postResult = new HttpErrorResponse({ status: 409, error: { message: cap } });

      await expect(service.submitSolveFromReferenceData(120, true)).rejects.toThrow(cap);
      expect(service.activeJob()?.id).toBe('job-1');
    });

    it('signale tout refus par une notification, pas seulement par l’erreur rendue', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      notifications.notify.mockClear();
      api.postResult = conflict(job({ id: 'job-3', status: 'QUEUED', editionNom: 'Canicule' }));

      await expect(service.submitSolveFromReferenceData(120, true)).rejects.toThrow();

      // Sans elle, le bouton refusé est indiscernable d'un bouton sans effet :
      // le message n'apparaîtrait qu'au bas de la page de résolution.
      expect(notifications.notify).toHaveBeenCalledTimes(1);
      const notifiee = notifications.notify.mock.calls[0][0];
      expect(notifiee.variant).toBe('error');
      expect(notifiee.message).toMatch(/déjà planifiée/);
      expect(notifiee.message).toContain('Canicule');
    });
  });

  describe('solverBusy', () => {
    it('is pessimistic until the server has answered once', () => {
      expect(service.solverBusy()).toBe(true);
    });

    it('is false once the server reports an idle solver', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.solverBusy()).toBe(false);
    });

    it('is true while the server reports a running job', async () => {
      api.activeResponses = [{ status: 200, body: job() }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.solverBusy()).toBe(true);
      expect(service.activeJob()?.id).toBe('job-1');
    });
  });

  describe('editingLocked', () => {
    it('locks while the running job works on the edition this browser is on', async () => {
      api.activeResponses = [{ status: 200, body: job({ editionId: 'ed-1' }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.editingLocked()).toBe(true);
    });

    it('does not lock when the job works on another edition', async () => {
      api.activeResponses = [{ status: 200, body: job({ editionId: 'ed-2' }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.editingLocked()).toBe(false);
      expect(service.solverBusy()).toBe(true);
    });

    it('stays pessimistic when the job does not say which edition it works on', async () => {
      api.activeResponses = [{ status: 200, body: job({ editionId: null, editionNom: null }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.editingLocked()).toBe(true);
    });

    it('stays pessimistic while the current edition is not known yet', async () => {
      editionCourante = null;
      api.activeResponses = [{ status: 200, body: job({ editionId: 'ed-2' }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.editingLocked()).toBe(true);
    });

    it('is idle-unlocked once the server has answered, like solverBusy', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.editingLocked()).toBe(false);
    });
  });

  describe('une édition hors des droits du lecteur', () => {
    const masque = (): JobView =>
      job({ editionId: null, editionNom: null, editionVisible: false, lancePar: null });

    it('ne gèle pas la saisie : le serveur dit que le calcul ne la concerne pas', async () => {
      api.activeResponses = [{ status: 200, body: masque() }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.solverBusy()).toBe(true);
      expect(service.editingLocked()).toBe(false);
    });

    it('le dit sans nommer d’édition, ni « ? »', async () => {
      api.activeResponses = [{ status: 200, body: masque() }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.activeJobDescription()).toBe(
        'Un calcul occupe le moteur pour une autre édition ; vos saisies restent ouvertes.',
      );
    });

    it('un calcul sans édition sans ce drapeau reste pessimiste', async () => {
      api.activeResponses = [{ status: 200, body: job({ editionId: null, editionNom: null }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.editingLocked()).toBe(true);
    });
  });

  describe('qui a lancé, qui a arrêté', () => {
    it('nomme le compte qui a lancé le calcul en cours', async () => {
      api.activeResponses = [{ status: 200, body: job({ lancePar: 'Marie' }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(service.activeJobDescription()).toContain('Lancé par Marie.');
    });

    it('nomme, dans la notification de fin, celui qui l’a lancé et celui qui l’a arrêté', async () => {
      api.activeResponses = [
        { status: 200, body: job({ lancePar: 'Marie' }) },
        { status: 204, body: null },
      ];
      api.jobsById['job-1'] = job({
        status: 'CANCELLED',
        lancePar: 'Marie',
        arretePar: 'Paul',
        arreteLe: '2026-07-01T10:00:30Z',
        finishedAt: '2026-07-01T10:00:31Z',
      });
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);
      await vi.advanceTimersByTimeAsync(0);

      const message = notifications.notify.mock.calls.at(-1)?.[0].message as string;
      expect(message).toContain('Lancé par Marie.');
      expect(message).toMatch(/Arrêté par Paul à \d{2}[:h]\d{2}\./);
    });
  });

  describe('une tâche planifiée qui disparaît', () => {
    async function planifierPuisPerdre(): Promise<void> {
      api.activeResponses = [{ status: 200, body: job({ id: 'job-1' }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      api.postResult = job({ id: 'job-9', status: 'QUEUED' });
      api.file = [job({ id: 'job-9', status: 'QUEUED' })];
      await service.submitSolveFromReferenceData(120, true);
      expect(service.file()).toHaveLength(1);
      // The server restarted: no queue any more, and it no longer knows job-9.
      api.file = [];
      api.activeResponses = [{ status: 204, body: null }];
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);
      await vi.advanceTimersByTimeAsync(0);
    }

    it('est signalée, avec de quoi la planifier de nouveau', async () => {
      await planifierPuisPerdre();

      expect(service.perdus().map((perdu) => perdu.id)).toEqual(['job-9']);
      expect(
        notifications.notify.mock.calls.some(([option]) =>
          option.title.includes('planification perdue'),
        ),
      ).toBe(true);

      api.postResult = job({ id: 'job-10', status: 'QUEUED' });
      await service.replanifier(service.perdus()[0]);

      expect(service.perdus()).toEqual([]);
      expect(api.postPreservingHttpError.mock.calls.at(-1)?.[0]).toContain('enFile=true');
    });

    it('n’est pas signalée quand le serveur la connaît encore, finie', async () => {
      api.jobsById['job-9'] = job({
        id: 'job-9',
        status: 'COMPLETED',
        finishedAt: '2026-07-01T10:01:00Z',
      });
      await planifierPuisPerdre();

      expect(service.perdus()).toEqual([]);
    });

    it('n’est pas signalée quand on l’a retirée soi-même de la file', async () => {
      api.activeResponses = [{ status: 200, body: job({ id: 'job-1' }) }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      api.postResult = job({ id: 'job-9', status: 'QUEUED' });
      api.file = [job({ id: 'job-9', status: 'QUEUED' })];
      await service.submitSolveFromReferenceData(120, true);
      api.file = [];

      await service.retirerDeLaFile('job-9');
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);

      expect(service.perdus()).toEqual([]);
    });
  });

  describe('un serveur qui ne répond plus', () => {
    it('le dit après 45 s de silence et fige la barre au lieu de la mener à 100 %', async () => {
      api.getResponse = vi.fn(() =>
        Promise.resolve({ status: 200, body: job({ secondsLimit: 300 }) }),
      );
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      expect(service.serverSilentMessage()).toBe('');

      api.getResponse = vi.fn(() => Promise.reject(new Error('réseau')));
      await vi.advanceTimersByTimeAsync(40_000);
      expect(service.serverSilentSinceMs()).toBeNull();

      await vi.advanceTimersByTimeAsync(10_000);
      expect(service.serverSilentSinceMs()).not.toBeNull();
      expect(service.serverSilentMessage()).toMatch(
        /ne répond plus depuis .*l'issue du calcul s'affichera à son retour/,
      );
      const frozen = service.remainingSeconds();
      await vi.advanceTimersByTimeAsync(30_000);

      expect(service.remainingSeconds()).toBe(frozen);
    });

    it('se tait dès que le serveur répond de nouveau', async () => {
      api.getResponse = vi.fn(() =>
        Promise.resolve({ status: 200, body: job({ secondsLimit: 300 }) }),
      );
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      api.getResponse = vi.fn(() => Promise.reject(new Error('réseau')));
      await vi.advanceTimersByTimeAsync(50_000);
      expect(service.serverSilentMessage()).not.toBe('');

      alwaysRunning(api, job({ secondsLimit: 300 }));
      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);

      expect(service.serverSilentMessage()).toBe('');
    });
  });

  describe('une vérification du besoin qui se termine', () => {
    it('est notifiée, avec un lien vers son résultat, où que se trouve le lecteur', () => {
      const ecoute = service['stream']['listener'];
      const runningJob = {
        editionId: 'ed-1',
        id: 4,
        effectif: 20,
        lanceeLe: '2026-07-01T10:00:00Z',
        plafondSecondes: 600,
      };

      ecoute.onState({ active: null, file: [], verification: runningJob });
      expect(notifications.notify).not.toHaveBeenCalled();
      ecoute.onState({ active: null, file: [], verification: null });

      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          title: 'Vérification du besoin terminée',
          lien: expect.objectContaining({
            route: '/diagnostic',
            queryParams: { onglet: 'besoin' },
          }),
        }),
      );
    });
  });

  describe('duration ticker', () => {
    it('does not tick while the solver is idle', async () => {
      api.activeResponses = [{ status: 204, body: null }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      const before = service.now();
      await vi.advanceTimersByTimeAsync(5000);

      expect(service.now()).toBe(before);
    });

    it('ticks every second while a job is running', async () => {
      api.activeResponses = [{ status: 200, body: job() }];
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      const before = service.now();
      await vi.advanceTimersByTimeAsync(3000);

      expect(service.now()).toBeGreaterThan(before);
    });

    // The service is root-provided: a shell destroyed by an expired session
    // stops it, and the clock a running job started must not outlive that.
    it('stops the clock when the loop is stopped, even with a job still running', async () => {
      api.getResponse = vi.fn(() => Promise.resolve({ status: 200, body: job() }));
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      await vi.advanceTimersByTimeAsync(1000);

      service.stop();
      const atStop = service.now();
      await vi.advanceTimersByTimeAsync(5000);

      expect(service.now()).toBe(atStop);
    });

    it('does not let a poll landing after the stop start the clock again', async () => {
      let answer: () => void = () => undefined;
      api.getResponse = vi.fn(
        () =>
          new Promise<{ status: number; body: JobView | null }>((resolve) => {
            answer = () => resolve({ status: 200, body: job() });
          }),
      );
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      service.stop();
      answer();
      await vi.advanceTimersByTimeAsync(0);
      const atStop = service.now();
      await vi.advanceTimersByTimeAsync(5000);

      expect(service.now()).toBe(atStop);
    });
  });

  describe('polling loop', () => {
    it('stops querying the server once the loop is stopped', async () => {
      api.getResponse = vi.fn(() => Promise.resolve({ status: 204, body: null }));
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      const afterStart = api.getResponse.mock.calls.length;

      service.stop();
      await vi.advanceTimersByTimeAsync(10 * 60 * 1000);

      expect(api.getResponse.mock.calls).toHaveLength(afterStart);
    });

    it('can be restarted after a stop, as a new shell would', async () => {
      api.getResponse = vi.fn(() => Promise.resolve({ status: 204, body: null }));
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      service.stop();
      const afterStop = api.getResponse.mock.calls.length;

      service.start();
      await vi.advanceTimersByTimeAsync(0);

      expect(api.getResponse.mock.calls.length).toBeGreaterThan(afterStop);
    });

    it('polls every two seconds while a job runs', async () => {
      alwaysRunning(api);
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      const afterStart = api.getResponse.mock.calls.length;

      await vi.advanceTimersByTimeAsync(6000);

      expect(api.getResponse.mock.calls.length - afterStart).toBe(3);
    });

    it('backs off to one poll every thirty seconds while the solver is idle', async () => {
      api.getResponse = vi.fn(() => Promise.resolve({ status: 204, body: null }));
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      const afterStart = api.getResponse.mock.calls.length;

      await vi.advanceTimersByTimeAsync(6000);
      expect(api.getResponse.mock.calls.length - afterStart).toBe(0);

      await vi.advanceTimersByTimeAsync(30_000);
      expect(api.getResponse.mock.calls.length - afterStart).toBe(1);
    });

    it('speeds back up as soon as a job is picked up', async () => {
      api.activeResponses = [
        { status: 204, body: null },
        { status: 200, body: job() },
      ];
      const responses = api.activeResponses;
      api.getResponse = vi.fn(() =>
        Promise.resolve(responses.shift() ?? { status: 200, body: job() }),
      );
      service.start();
      await vi.advanceTimersByTimeAsync(0);

      // Idle: the next poll only happens after the slow interval.
      await vi.advanceTimersByTimeAsync(30_000);
      const afterPickup = api.getResponse.mock.calls.length;

      // A job is running now, so the loop must be back to the fast interval.
      await vi.advanceTimersByTimeAsync(4000);

      expect(api.getResponse.mock.calls.length - afterPickup).toBe(2);
    });

    it('reloads the queue only when the identity of the active job changes', async () => {
      alwaysRunning(api);
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      const afterFirstPoll = api.get.mock.calls.filter(([url]) => url === '/api/jobs/file').length;

      await vi.advanceTimersByTimeAsync(6000);

      const later = api.get.mock.calls.filter(([url]) => url === '/api/jobs/file').length;
      expect(afterFirstPoll).toBe(1);
      expect(later).toBe(afterFirstPoll);
    });

    it('reloads the queue when another job takes the solver', async () => {
      const responses = [
        { status: 200, body: job({ id: 'job-1' }) },
        { status: 200, body: job({ id: 'job-2' }) },
      ];
      api.getResponse = vi.fn(() =>
        Promise.resolve(responses.shift() ?? { status: 200, body: job({ id: 'job-2' }) }),
      );
      api.jobsById['job-1'] = job({ id: 'job-1', status: 'COMPLETED' });
      service.start();
      await vi.advanceTimersByTimeAsync(0);
      const afterFirstPoll = api.get.mock.calls.filter(([url]) => url === '/api/jobs/file').length;

      await vi.advanceTimersByTimeAsync(POLL_INTERVAL_MS);
      await vi.advanceTimersByTimeAsync(0);

      const later = api.get.mock.calls.filter(([url]) => url === '/api/jobs/file').length;
      expect(later).toBe(afterFirstPoll + 1);
    });
  });
});
