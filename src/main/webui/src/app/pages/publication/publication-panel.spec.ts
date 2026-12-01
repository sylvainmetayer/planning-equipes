// Publishing (retour utilisateur, #333). Tens of seconds used to pass with no
// sign at all, on the one action that writes to real people — and the natural
// reflex in front of a screen that says nothing is to click again. The
// documents moved to their own tab (documents-panel.spec.ts).

import { provideSession } from '../../core/testing/session';
import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PlanningApi } from '../../core/api/planning-api';
import { EditionStore } from '../../core/edition.store';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { PublicationPanel } from './publication-panel';
import { PhaseEditionActions } from '../../shared/phase-edition-actions';

const phaseRefresh = vi.fn().mockResolvedValue(undefined);

function recipient(partiel: Record<string, unknown>): Record<string, unknown> {
  return {
    animateurId: 'a1',
    nomAffiche: 'Alice Martin',
    email: 'alice@example.org',
    premiereDiffusion: false,
    changements: ['samedi 11/07 : Cirque 14h-18h (nouveau)'],
    demandes: [],
    ajouts: 1,
    retraits: 0,
    deplacements: 0,
    mineur: false,
    reporte: false,
    confirmation: null,
    confirmeLe: null,
    jours: ['2026-07-11'],
    ...partiel,
  };
}

describe('PublicationPanel', () => {
  const planningApi = {
    publicationPreview: vi.fn(),
    publish: vi.fn(),
    publicationProgress: vi.fn(),
    plannedPublication: vi.fn(),
    schedulePublication: vi.fn(),
    cancelPlannedPublication: vi.fn(),
    sendPlannedPublicationNow: vi.fn(),
  };
  const confirm = { ask: vi.fn() };
  const editingLocked = signal(false);
  const editionInactive = signal(false);

  const apercuPret = {
    jamaisPublie: false,
    planVide: false,
    solveEnCours: false,
    dernierePublicationLe: null,
    nombreConcernes: 3,
    journeesNonValidees: 0,
    destinataires: [],
    envoisEnEchec: 0,
    siegesVides: 0,
    ecartsObligatoires: 0,
    contactAbsent: false,
  };

  let fixture: ComponentFixture<PublicationPanel>;
  /** Everything the panel said to the page's output panel, in order. */
  let messages: string[];
  let published: number;

  beforeEach(() => {
    editingLocked.set(false);
    editionInactive.set(false);
    for (const stub of [
      planningApi.publicationPreview,
      planningApi.publish,
      planningApi.publicationProgress,
      planningApi.plannedPublication,
      planningApi.schedulePublication,
      planningApi.cancelPlannedPublication,
      planningApi.sendPlannedPublicationNow,
      confirm.ask,
    ]) {
      stub.mockReset();
    }
    planningApi.plannedPublication.mockResolvedValue({ planifiee: null, fuseau: 'Europe/Paris' });
    planningApi.publicationPreview.mockResolvedValue({});
    planningApi.publicationProgress.mockResolvedValue({
      enCours: false,
      depuis: null,
      envoyes: 0,
      total: 0,
    });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: PlanningApi, useValue: planningApi },
        { provide: EditionStore, useValue: { inactive: editionInactive } },
        { provide: ConfirmService, useValue: confirm },
        { provide: SolverJobService, useValue: { editingLocked: () => editingLocked() } },
        { provide: PhaseEditionActions, useValue: { refresh: phaseRefresh } },
        // An administrator: the link to activate the edition is theirs.
        provideSession(),
      ],
    });
  });

  function createPanel(): PublicationPanel {
    fixture = TestBed.createComponent(PublicationPanel);
    messages = [];
    published = 0;
    fixture.componentInstance.reported.subscribe((message) => messages.push(message));
    fixture.componentInstance.published.subscribe(() => published++);
    return fixture.componentInstance;
  }

  /** A publication that hangs until the test lets it finish. */
  function envoiSuspendu(): { terminer: () => void } {
    let finish = (): void => undefined;
    planningApi.publish.mockImplementation(
      () =>
        new Promise((resolve) => {
          finish = () =>
            resolve({ envoyes: 3, sansEmail: [], echecs: [], differes: [], envoiLance: false });
        }),
    );
    return { terminer: () => finish() };
  }

  async function panelPret(): Promise<PublicationPanel> {
    planningApi.publicationPreview.mockResolvedValue(apercuPret);
    const panel = createPanel();
    await vi.waitFor(() => expect(panel['publishable']()).toBe(true));
    return panel;
  }

  it('says the last look as counts with links, and never blocks the button', async () => {
    planningApi.publicationPreview.mockResolvedValue({
      ...apercuPret,
      siegesVides: 4,
      ecartsObligatoires: 2,
      contactAbsent: true,
    });
    const panel = createPanel();
    await vi.waitFor(() => expect(panel['publishable']()).toBe(true));
    fixture.detectChanges();

    expect(planningApi.publicationPreview).toHaveBeenCalledWith(true);
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('4 siège(s) vide(s)');
    expect(root.textContent).toContain('2 écart(s) aux règles obligatoires');
    expect(root.querySelector('a[href="/diagnostic?onglet=problemes"]')).not.toBeNull();
    expect(root.querySelector('a[href^="/parametres?onglet=edition"]')).not.toBeNull();
    expect(root.querySelector('button')!.disabled).toBe(false);
  });

  it('shows no line of the last look when every count is zero', async () => {
    await panelPret();
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).not.toContain('siège(s) vide(s)');
    expect(root.textContent).not.toContain('règles obligatoires');
    expect(root.textContent).not.toContain('Aucun numéro de contact');
  });

  it('blocks the button and says why when the edition is not the active one', async () => {
    editionInactive.set(true);
    await panelPret();
    fixture.detectChanges();

    const root = fixture.nativeElement as HTMLElement;
    const button = root.querySelector('button')!;
    expect(button.disabled).toBe(true);
    expect(button.getAttribute('aria-describedby')).toBe('publier-edition-inactive');
    expect(root.querySelector('#publier-edition-inactive')!.textContent).toContain(
      "Cette édition n'est pas active",
    );
    expect(root.querySelector('a[href="/editions"]')).not.toBeNull();
  });

  // The palette's « Publier le planning » is this button, never a shortcut
  // around it: the same confirmation, the same guards.
  it("runs the button's own gesture for the palette action, confirmation and guards included", async () => {
    planningApi.publicationPreview.mockResolvedValue(apercuPret);
    confirm.ask.mockResolvedValue(false);
    await TestBed.inject(Router).navigateByUrl('/?action=publier');

    createPanel();

    await vi.waitFor(() => expect(confirm.ask).toHaveBeenCalledOnce());
    expect(planningApi.publish).not.toHaveBeenCalled();
  });

  it('does nothing for the palette action where the button is disabled', async () => {
    editionInactive.set(true);
    planningApi.publicationPreview.mockResolvedValue(apercuPret);
    await TestBed.inject(Router).navigateByUrl('/?action=publier');

    createPanel();

    await vi.waitFor(() => expect(planningApi.publicationPreview).toHaveBeenCalledTimes(2));
    expect(confirm.ask).not.toHaveBeenCalled();
  });

  it('reads who is concerned when it appears', async () => {
    createPanel();

    await vi.waitFor(() => expect(planningApi.publicationPreview).toHaveBeenCalledOnce());
  });

  it('says a send is under way, and how many people it concerns', async () => {
    confirm.ask.mockResolvedValue(true);
    const envoi = envoiSuspendu();
    const panel = await panelPret();

    const publication = panel['publish']();
    await vi.waitFor(() => expect(planningApi.publish).toHaveBeenCalledTimes(1));

    expect(panel['busy']()).toBe(true);
    // The count is frozen at the start: the preview reloads at the end and
    // would otherwise fall to zero in the middle of the sentence.
    expect(panel['recipientsInFlight']()).toBe(3);

    envoi.terminer();
    await publication;
    // Publishing moved the edition to Publiée: the phase is read again.
    expect(phaseRefresh).toHaveBeenCalled();
    expect(panel['busy']()).toBe(false);
    // And the preview was re-read once the mail went out.
    expect(planningApi.publicationPreview).toHaveBeenCalledTimes(2);
  });

  it('shows the bar only after the confirmation, with the server count', async () => {
    let confirmer = (): void => undefined;
    confirm.ask.mockImplementation(
      () =>
        new Promise<boolean>((resolve) => {
          confirmer = () => resolve(true);
        }),
    );
    const envoi = envoiSuspendu();
    const panel = await panelPret();
    planningApi.publicationProgress.mockResolvedValue({
      enCours: true,
      depuis: '2026-07-01T12:02:00Z',
      envoyes: 63,
      total: 150,
    });
    const publication = panel['publish']();
    await vi.waitFor(() => expect(confirm.ask).toHaveBeenCalledTimes(1));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('mat-progress-bar')).toBeNull();

    confirmer();
    await vi.waitFor(() => expect(panel['progressLabel']()).toContain('63'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('mat-progress-bar')).not.toBeNull();
    expect(panel['progressLabel']()).toBe('63 / 150 envoyés');

    planningApi.publicationProgress.mockResolvedValue({
      enCours: false,
      depuis: null,
      envoyes: 0,
      total: 0,
    });
    envoi.terminer();
    await publication;
  });

  it('keeps reading the progress after « envoi lancé » and reloads when the background send ends', async () => {
    confirm.ask.mockResolvedValue(true);
    planningApi.publish.mockResolvedValue({
      snapshotId: 7,
      publieLe: '2026-07-01T12:00:00Z',
      envoyes: 0,
      sansEmail: [],
      echecs: [],
      differes: [],
      envoiLance: true,
    });
    const panel = await panelPret();
    planningApi.publicationProgress
      .mockResolvedValueOnce({
        enCours: true,
        depuis: '2026-07-01T12:00:00Z',
        envoyes: 63,
        total: 150,
      })
      .mockResolvedValue({ enCours: false, depuis: null, envoyes: 0, total: 0 });

    const plannedReadsBefore = planningApi.plannedPublication.mock.calls.length;

    await panel['publish']();

    expect(messages.at(-1)).toContain('Envoi lancé');
    // The request is over, the send is not: the bar stays until the server says it ended.
    await vi.waitFor(() => expect(panel['progressLabel']()).toBe('63 / 150 envoyés'));
    await vi.waitFor(() => expect(panel['progress']()).toBeNull(), { timeout: 4000 });
    await vi.waitFor(() => expect(published).toBe(2));
    // The end is said as an ordinary send says it, and the planned state was read again after the launch.
    expect(messages.at(-1)).toContain('personne(s) prévenue(s)');
    expect(planningApi.plannedPublication.mock.calls.length).toBeGreaterThan(plannedReadsBefore);
  });

  it('is inert while the send is in flight, rather than firing a second wave', async () => {
    confirm.ask.mockResolvedValue(true);
    const envoi = envoiSuspendu();
    const panel = await panelPret();
    const publication = panel['publish']();
    await vi.waitFor(() => expect(planningApi.publish).toHaveBeenCalledTimes(1));

    await panel['publish']();

    // Real mail to real people: a second click must not send it twice.
    expect(planningApi.publish).toHaveBeenCalledTimes(1);
    envoi.terminer();
    await publication;
  });

  it('is already inert while the confirmation is on screen', async () => {
    // The window the guard used to leave open: the flag was raised only after
    // the confirmation, so a second click opened a second dialog — and two
    // confirmations meant two waves of mail.
    let confirmer = (): void => undefined;
    confirm.ask.mockImplementation(
      () =>
        new Promise<boolean>((resolve) => {
          confirmer = () => resolve(true);
        }),
    );
    const envoi = envoiSuspendu();
    const panel = await panelPret();

    const publication = panel['publish']();
    await vi.waitFor(() => expect(confirm.ask).toHaveBeenCalledTimes(1));
    expect(panel['busy']()).toBe(true);

    await panel['publish']();
    expect(confirm.ask).toHaveBeenCalledTimes(1);

    confirmer();
    await vi.waitFor(() => expect(planningApi.publish).toHaveBeenCalledTimes(1));
    envoi.terminer();
    await publication;
  });

  it('releases the button when the confirmation is declined', async () => {
    confirm.ask.mockResolvedValue(false);
    const panel = await panelPret();

    await panel['publish']();

    expect(planningApi.publish).not.toHaveBeenCalled();
    expect(panel['busy']()).toBe(false);
  });

  it('releases the button when the send fails', async () => {
    confirm.ask.mockResolvedValue(true);
    planningApi.publish.mockRejectedValue(new Error('SMTP injoignable'));
    const panel = await panelPret();

    await panel['publish']();

    // Otherwise a failed send would leave the action locked until reload,
    // with no way to try again.
    expect(panel['busy']()).toBe(false);
    expect(messages.at(-1)).toContain('SMTP injoignable');
  });

  it('stays silent rather than announcing a count it could not read', async () => {
    planningApi.publicationPreview.mockRejectedValue(new Error('HTTP 500'));
    const panel = createPanel();

    await vi.waitFor(() => expect(planningApi.publicationPreview).toHaveBeenCalled());
    await fixture.whenStable();

    expect(panel['publishable']()).toBe(false);
    expect(fixture.componentInstance.preview()).toBeNull();
  });

  /* -------------------------- The review table --------------------------- */

  async function panelWith(destinataires: Record<string, unknown>[]): Promise<PublicationPanel> {
    planningApi.publicationPreview.mockResolvedValue({
      ...apercuPret,
      nombreConcernes: destinataires.length,
      destinataires,
    });
    const panel = createPanel();
    await vi.waitFor(() => expect(panel['rows']()).toHaveLength(destinataires.length));
    return panel;
  }

  describe('review table', () => {
    it('publishes to everybody, with no one left out', async () => {
      confirm.ask.mockResolvedValue(true);
      planningApi.publish.mockResolvedValue({
        envoyes: 2,
        sansEmail: [],
        echecs: [],
        differes: [],
        envoiLance: false,
      });
      const panel = await panelWith([
        recipient({}),
        recipient({ animateurId: 'a2', nomAffiche: 'Bruno Petit' }),
      ]);

      expect(panel['notifiedCount']()).toBe(2);
      expect(panel['publishSentence']()).toContain('met à jour leur espace');

      await panel['publish']();

      expect(planningApi.publish).toHaveBeenCalledExactlyOnceWith();
      // The table under the panel is told to read the new states.
      expect(published).toBe(1);
    });

    it('says one person in the singular, never « aux 1 personne(s) »', async () => {
      const panel = await panelWith([recipient({})]);

      expect(panel['publishSentence']()).toContain('à la personne dont il a changé');
    });

    it('folds the minor changes away without excluding them', async () => {
      const panel = await panelWith([
        recipient({}),
        recipient({ animateurId: 'a2', mineur: true, ajouts: 0, deplacements: 1 }),
      ]);

      expect(panel['minorCount']()).toBe(1);
      panel['toggleMinorFilter'](true);

      expect(panel['rows']()).toHaveLength(1);
      // Hiding is looking, not deciding: both people are still to be notified.
      expect(panel['notifiedCount']()).toBe(2);
    });

    it('puts the biggest change first when asked to', async () => {
      const panel = await panelWith([
        recipient({}),
        recipient({ animateurId: 'a2', ajouts: 3, retraits: 1 }),
      ]);

      panel['chooseSort']('ampleur');

      expect(panel['rows']().map((ligne) => ligne.animateurId)).toEqual(['a2', 'a1']);
    });
  });

  describe('Prévenir plus tard', () => {
    const pendingSend = {
      planifiee: {
        id: 1,
        snapshotId: 4,
        envoyerLe: '2026-12-02T08:00:00Z',
        cibles: null,
        etat: 'EN_ATTENTE',
        envoyes: null,
        echecs: null,
        etatLe: '2026-12-01T20:00:00Z',
      },
      fuseau: 'Europe/Paris',
    };

    it('publishes now and plans the messages for the time typed, in the instance zone', async () => {
      confirm.ask.mockResolvedValue(true);
      planningApi.schedulePublication.mockResolvedValue(pendingSend);
      const panel = await panelPret();
      panel['later'].set(true);
      panel['laterAt'].set('2026-12-02T09:00');

      await panel['publish']();

      expect(planningApi.schedulePublication).toHaveBeenCalledWith({ quand: '2026-12-02T09:00' });
      // Nothing was sent now: the immediate publication is not the one that runs.
      expect(planningApi.publish).not.toHaveBeenCalled();
      expect(panel['planned']()).toEqual(pendingSend);
      expect(published).toBe(1);
    });

    it('says the zone the time is read in beside the field', async () => {
      const panel = await panelPret();
      await vi.waitFor(() => expect(panel['zoneName']()).toBe('Europe/Paris'));
      panel['later'].set(true);
      fixture.detectChanges();

      expect(fixture.nativeElement.textContent).toContain('Europe/Paris');
    });

    it('shows the pending send and withdraws it', async () => {
      planningApi.plannedPublication.mockResolvedValue(pendingSend);
      planningApi.cancelPlannedPublication.mockResolvedValue({
        planifiee: { ...pendingSend.planifiee, etat: 'ANNULEE' },
        fuseau: 'Europe/Paris',
      });
      const panel = await panelPret();
      await vi.waitFor(() => expect(panel['plannedPending']()).toBe(true));
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('Messages planifiés');

      await panel['cancelPlanned']();

      expect(planningApi.cancelPlannedPublication).toHaveBeenCalledOnce();
      expect(panel['plannedPending']()).toBe(false);
    });

    it('brings the pending send forward after a confirmation', async () => {
      planningApi.plannedPublication.mockResolvedValue(pendingSend);
      planningApi.sendPlannedPublicationNow.mockResolvedValue({
        planifiee: { ...pendingSend.planifiee, etat: 'ENVOYEE', envoyes: 3, echecs: 0 },
        fuseau: 'Europe/Paris',
      });
      confirm.ask.mockResolvedValue(true);
      const panel = await panelPret();
      await vi.waitFor(() => expect(panel['plannedPending']()).toBe(true));

      await panel['sendPlannedNow']();

      expect(planningApi.sendPlannedPublicationNow).toHaveBeenCalledOnce();
      expect(panel['plannedSentence']()).toContain('effectué');
    });
  });
});
