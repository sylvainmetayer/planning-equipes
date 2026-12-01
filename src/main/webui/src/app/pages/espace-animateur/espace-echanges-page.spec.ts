// Orchestration of the échange form of the espace animateur (issue #165).
//
// `espace-animateur.service.spec.ts` covers the transport and
// `echange-brouillon.spec.ts` the pure draft rules; what was untested is the
// page that ties them together — picking a colleague, turning a picked seat
// into a draft, submitting the batch, and how every outcome is announced to an
// animateur who is not an admin and has no console to read.
//
// The first half creates the component without rendering it. The second one
// renders it, for one rule that lives entirely in the template: once the foire
// is closed, every action must disappear — proposing, accepting, declining,
// cancelling — while the lists stay readable. A stale button there lets an
// animateur act on a planning the organisation considers frozen.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../core/api.service';
import { EspaceAnimateurService } from '../../core/espace-animateur.service';
import { NotificationService } from '../../core/notification.service';
import {
  DemandeEchangeView,
  EspaceAnimateurView,
  PosteAnimateurView,
  NatureEchange,
  StatutDemandeEchange,
  SuggestionEchangeView,
  SuggestionsEchangeView,
} from '../../core/models';
import { EspaceEchangesPage } from './espace-echanges-page';

function poste(overrides: Partial<PosteAnimateurView> = {}): PosteAnimateurView {
  return {
    creneauId: 1,
    date: '2026-08-01',
    heureDebut: '10:00',
    heureFin: '12:00',
    standId: 'tir',
    standNom: 'Tir à la corde',
    coequipiers: [],
    emplacementNom: null,
    emplacementLatitude: null,
    emplacementLongitude: null,
    typologieId: 'CONSTRUCTION',
    typologieLibelle: 'Jeux de construction',
    ...overrides,
  };
}

function view(overrides: Partial<EspaceAnimateurView> = {}): EspaceAnimateurView {
  return {
    signalements: [],
    signalementsActifs: true,
    collecteOuverte: false,
    collecteFermeLe: null,
    dernierEnvoi: null,
    mailAnnonce: null,
    motOrganisation: null,
    representantLegalAttendu: false,
    joursRepos: [],
    animateurId: 'alice',
    prenom: 'Alice',
    nom: 'Martin',
    publieLe: '2026-07-01T10:00:00Z',
    foireOuverte: true,
    postes: [poste()],
    collegues: [{ id: 'bob', nomComplet: 'Bob Durand' }],
    statutConfirmation: 'NON_VU',
    confirmeLe: null,
    foireOuvreLe: null,
    foireFermeLe: null,
    abonnementToken: 'abo-1',
    consignes: [],
    closures: [],
    changements: [],
    changementsLe: null,
    dateDuJourFigee: null,
    heureDuJourFigee: null,
    pauses: [],
    editionNom: 'Édition de test',
    editionDebut: null,
    editionFin: null,
    ...overrides,
  };
}

function demande(
  id: string,
  statut: StatutDemandeEchange,
  overrides: Partial<DemandeEchangeView> = {},
): DemandeEchangeView {
  return {
    id,
    creneauId: 1,
    date: '2026-08-01',
    heureDebut: '10:00',
    heureFin: '12:00',
    standId: 'tir',
    standNom: 'Tir à la corde',
    demandeurId: 'alice',
    demandeurNom: 'Alice Martin',
    cibleId: 'bob',
    cibleNom: 'Bob Durand',
    creneauCibleId: null,
    dateCible: null,
    heureDebutCible: null,
    heureFinCible: null,
    standCibleId: null,
    standCibleNom: null,
    motif: null,
    statut,
    prevalidationOk: true,
    // Both are part of the payload the server always sends, and the page reads
    // them together: undefined would let a fixture pass what the API cannot.
    decideLe: null,
    communiqueeLe: null,
    ...overrides,
  } as DemandeEchangeView;
}

function suggestions(
  trouvees: SuggestionEchangeView[],
  overrides: Partial<SuggestionsEchangeView> = {},
): SuggestionsEchangeView {
  return {
    creneauId: 1,
    standId: 'tir',
    optionsEligibles: trouvees.length,
    optionsEvaluees: trouvees.length,
    listeTronquee: false,
    suggestions: trouvees,
    ...overrides,
  };
}

function suggestion(
  animateurId: string,
  nature: NatureEchange,
  overrides: Partial<SuggestionEchangeView> = {},
): SuggestionEchangeView {
  return {
    animateurId,
    nomComplet: `${animateurId} Durand`,
    nature,
    creneauCibleId: null,
    dateCible: null,
    heureDebutCible: null,
    heureFinCible: null,
    standCibleId: null,
    standCibleNom: null,
    ...overrides,
  };
}

function createPage(): EspaceEchangesPage {
  return TestBed.createComponent(EspaceEchangesPage).componentInstance;
}

function withOneDraft(): EspaceEchangesPage {
  const page = createPage();
  page['posteChoisi'].set(poste());
  page['cibleId'].set('bob');
  page['ajouter']();
  return page;
}

describe('EspaceEchangesPage', () => {
  const espaceView = signal<EspaceAnimateurView | null>(view());
  const espaceDemandes = signal<DemandeEchangeView[]>([]);
  const espaceRecues = signal<DemandeEchangeView[]>([]);
  const espace = {
    view: espaceView,
    demandes: espaceDemandes,
    demandesRecues: espaceRecues,
    colleagueSeats: vi.fn(),
    suggestionsEchange: vi.fn(),
    soumettre: vi.fn(),
    annuler: vi.fn(),
    accorderRecue: vi.fn(),
    declinerRecue: vi.fn(),
  };
  const notifications = { notify: vi.fn() };

  beforeEach(() => {
    espaceView.set(view());
    espaceDemandes.set([]);
    espaceRecues.set([]);
    for (const stub of [
      espace.colleagueSeats,
      espace.suggestionsEchange,
      espace.soumettre,
      espace.annuler,
      espace.accorderRecue,
      espace.declinerRecue,
    ]) {
      stub.mockReset();
    }
    notifications.notify.mockReset();
    espace.colleagueSeats.mockResolvedValue([]);
    espace.suggestionsEchange.mockResolvedValue(suggestions([]));
    espace.soumettre.mockResolvedValue([]);
    espace.annuler.mockResolvedValue(undefined);
    espace.accorderRecue.mockResolvedValue(undefined);
    espace.declinerRecue.mockResolvedValue(undefined);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: EspaceAnimateurService, useValue: espace },
        { provide: NotificationService, useValue: notifications },
      ],
    });
  });

  // « Qui peut me remplacer ? » — the animateur who does not want a créneau and
  // has nobody in mind. The search only proposes names: it creates no demande,
  // and the picked colleague still lands in the ordinary form.
  describe('searching who could take the seat over', () => {
    it('searches on the picked seat and keeps the answer', async () => {
      const page = createPage();
      page['choisirPoste'](poste({ creneauId: 7, standId: 'quilles' }));
      espace.suggestionsEchange.mockResolvedValue(suggestions([suggestion('bob', 'LIBERE')]));

      await page['chercherRemplacants']();

      expect(espace.suggestionsEchange).toHaveBeenCalledExactlyOnceWith(7, 'quilles');
      expect(page['suggestions']()?.suggestions).toHaveLength(1);
      expect(page['rechercheEnCours']()).toBe(false);
    });

    it('asks for nothing while no seat is picked', async () => {
      const page = createPage();

      await page['chercherRemplacants']();

      expect(espace.suggestionsEchange).not.toHaveBeenCalled();
      expect(page['suggestions']()).toBeNull();
    });

    // A list found for Monday says nothing about Tuesday: leaving it on screen
    // would answer a question nobody asked.
    it('drops the answer as soon as another seat is picked', async () => {
      const page = createPage();
      page['choisirPoste'](poste());
      espace.suggestionsEchange.mockResolvedValue(suggestions([suggestion('bob', 'LIBERE')]));
      await page['chercherRemplacants']();

      page['choisirPoste'](poste({ creneauId: 2 }));

      expect(page['suggestions']()).toBeNull();
    });

    it('reports a failed search instead of leaving a stale list', async () => {
      const page = createPage();
      page['choisirPoste'](poste());
      espace.suggestionsEchange.mockRejectedValue(new Error('Aucun planning persisté.'));

      await page['chercherRemplacants']();

      expect(page['suggestions']()).toBeNull();
      expect(page['rechercheEnCours']()).toBe(false);
      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'error', message: 'Aucun planning persisté.' }),
      );
    });

    // A truncated search is the best of what was tried, never « nobody else can ».
    it('says when the search stopped short of the whole roster', async () => {
      const page = createPage();
      page['choisirPoste'](poste());
      espace.suggestionsEchange.mockResolvedValue(
        suggestions(
          [suggestion('bob', 'CROISE', { standCibleId: 'quilles', standCibleNom: 'Quilles' })],
          { optionsEligibles: 137, optionsEvaluees: 20, listeTronquee: true },
        ),
      );

      await page['chercherRemplacants']();

      expect(page['suggestionsTronquees']()).toBe(true);
    });

    it('fills the colleague field from the retained suggestion, nothing more', async () => {
      const page = createPage();
      espace.colleagueSeats.mockResolvedValue([poste({ creneauId: 9, standId: 'quilles' })]);

      await page['retenirSuggestion'](suggestion('bob', 'LIBERE'));

      expect(page['cibleId']()).toBe('bob');
      // A plain échange: the retained name never preselects a seat in return.
      expect(page['posteCibleChoisi']()).toBeNull();
      expect(espace.soumettre).not.toHaveBeenCalled();
    });

    // The cross-day family is the whole point of an EXCHANGE assistant: the
    // retained suggestion has to carry the seat wanted in return all the way
    // into the demande, or it degrades into a plain hand-over.
    it('preselects the seat wanted in return for a cross-day trade', async () => {
      const page = createPage();
      const mardi = poste({ creneauId: 9, standId: 'quilles', date: '2026-08-02' });
      espace.colleagueSeats.mockResolvedValue([poste({ creneauId: 3, standId: 'tir' }), mardi]);

      await page['retenirSuggestion'](
        suggestion('bob', 'DIRIGE', {
          creneauCibleId: 9,
          standCibleId: 'quilles',
          dateCible: '2026-08-02',
          standCibleNom: 'Quilles',
        }),
      );

      expect(page['cibleId']()).toBe('bob');
      // The very option object the select holds, not a rebuilt lookalike.
      expect(page['posteCibleChoisi']()).toBe(mardi);
    });

    // A seat the colleague no longer holds (the planning moved between the
    // search and the click) must leave the form plain rather than silently
    // sending a directed demande on a seat nobody owns.
    it('falls back to a plain swap when the seat wanted in return is gone', async () => {
      const page = createPage();
      espace.colleagueSeats.mockResolvedValue([poste({ creneauId: 3, standId: 'tir' })]);

      await page['retenirSuggestion'](
        suggestion('bob', 'DIRIGE', { creneauCibleId: 9, standCibleId: 'quilles' }),
      );

      expect(page['posteCibleChoisi']()).toBeNull();
    });

    it('splits the answer into the three families the espace lists apart', async () => {
      const page = createPage();
      page['choisirPoste'](poste());
      espace.suggestionsEchange.mockResolvedValue(
        suggestions([
          suggestion('bob', 'LIBERE'),
          suggestion('carole', 'DIRIGE', { creneauCibleId: 9, standCibleId: 'quilles' }),
          suggestion('david', 'CROISE', { standCibleId: 'quilles', standCibleNom: 'Quilles' }),
        ]),
      );

      await page['chercherRemplacants']();

      expect(page['suggestionsDe']('LIBERE').map((s) => s.animateurId)).toEqual(['bob']);
      expect(page['suggestionsDe']('DIRIGE').map((s) => s.animateurId)).toEqual(['carole']);
      expect(page['suggestionsDe']('CROISE').map((s) => s.animateurId)).toEqual(['david']);
    });
  });

  describe('picking the colleague', () => {
    it('loads the colleague seats so the "wanted in return" picker has real options', async () => {
      const page = createPage();
      espace.colleagueSeats.mockResolvedValue([poste({ creneauId: 9, standId: 'quilles' })]);

      await page['choisirCible']('bob');

      expect(espace.colleagueSeats).toHaveBeenCalledExactlyOnceWith('bob');
      expect(page['postesCollegue']()).toHaveLength(1);
      expect(page['cibleId']()).toBe('bob');
    });

    it('clears the previous colleague seats before loading the new ones', async () => {
      const page = createPage();
      espace.colleagueSeats.mockResolvedValue([poste({ creneauId: 9 })]);
      await page['choisirCible']('bob');
      page['posteCibleChoisi'].set(poste({ creneauId: 9 }));

      espace.colleagueSeats.mockResolvedValue([]);
      await page['choisirCible']('carole');

      expect(page['postesCollegue']()).toEqual([]);
      expect(page['posteCibleChoisi']()).toBeNull();
    });

    it('asks for nothing when the colleague is unpicked', async () => {
      const page = createPage();

      await page['choisirCible']('');

      expect(espace.colleagueSeats).not.toHaveBeenCalled();
      expect(page['cibleId']()).toBe('');
    });

    // No persisted planning, a network hiccup: the picker stays empty and the
    // demande falls back to its plain "same créneau" semantics rather than
    // showing the animateur an error they can do nothing about.
    it('leaves the picker empty and silent when the seats cannot be loaded', async () => {
      const page = createPage();
      espace.colleagueSeats.mockRejectedValue(new Error('Aucun planning persisté.'));

      await page['choisirCible']('bob');

      expect(page['postesCollegue']()).toEqual([]);
      expect(notifications.notify).not.toHaveBeenCalled();
      expect(page['cibleId']()).toBe('bob');
      expect(page['lookupRefusal']()).toBeNull();
    });

    // Past the ceiling of distinct colleagues, the server says when the list
    // comes back. That one is worth saying — the animateur can wait, or send
    // the demande without a seat wanted in return, which is never blocked.
    it('says when the colleague seats are rate limited, and the demande can still be added', async () => {
      const page = createPage();
      const message =
        'Vous avez consulté les plannings de beaucoup de collègues : la liste revient dans 12 minute(s).';
      espace.colleagueSeats.mockRejectedValue(new ApiError(429, 'technical', message));
      page['posteChoisi'].set(poste());

      await page['choisirCible']('bob');

      expect(page['postesCollegue']()).toEqual([]);
      expect(page['lookupRefusal']()).toBe(message);
      expect(page['formulaireComplet']()).toBe(true);

      espace.colleagueSeats.mockResolvedValue([poste({ creneauId: 9 })]);
      await page['choisirCible']('carole');
      expect(page['lookupRefusal']()).toBeNull();
    });
  });

  describe('building the batch', () => {
    it('refuses to add anything while the form is incomplete', () => {
      const page = createPage();

      page['ajouter']();
      expect(page['brouillons']()).toEqual([]);

      page['posteChoisi'].set(poste());
      expect(page['formulaireComplet']()).toBe(false);
      page['ajouter']();
      expect(page['brouillons']()).toEqual([]);
    });

    it('adds a plain demande and resets the whole form behind it', () => {
      const page = createPage();
      page['posteChoisi'].set(poste());
      page['cibleId'].set('bob');
      page['motif'].set('mariage');

      page['ajouter']();

      expect(page['brouillons']()).toHaveLength(1);
      expect(page['brouillons']()[0]).toMatchObject({
        creneauId: 1,
        standId: 'tir',
        cibleId: 'bob',
        motif: 'mariage',
        creneauCibleId: null,
        standCibleId: null,
      });
      expect(page['posteChoisi']()).toBeNull();
      expect(page['cibleId']()).toBe('');
      expect(page['motif']()).toBe('');
      expect(page['postesCollegue']()).toEqual([]);
    });

    it('resolves the colleague display name from the espace view', () => {
      const page = createPage();
      page['posteChoisi'].set(poste());
      page['cibleId'].set('bob');

      page['ajouter']();

      expect(page['brouillons']()[0].cibleNom).toBe('Bob Durand');
    });

    /** 152 colleagues are typed, not scrolled: the search holds them as id + name, one picked at most. */
    it('offers the colleagues to a search, and holds the one picked', () => {
      const page = createPage();

      expect(page['optionsCollegues']()).toContainEqual({ id: 'bob', label: 'Bob Durand' });
      expect(page['chosenTarget']()).toEqual([]);
      page['cibleId'].set('bob');
      expect(page['chosenTarget']()).toEqual(['bob']);
    });

    it('falls back to the colleague id when the view does not name them', () => {
      espaceView.set(view({ collegues: [] }));
      const page = createPage();
      page['posteChoisi'].set(poste());
      page['cibleId'].set('bob');

      page['ajouter']();

      expect(page['brouillons']()[0].cibleNom).toBe('bob');
    });

    it('records an empty motif as absent rather than as an empty string', () => {
      const page = createPage();
      page['posteChoisi'].set(poste());
      page['cibleId'].set('bob');
      page['motif'].set('');

      page['ajouter']();

      expect(page['brouillons']()[0].motif).toBeNull();
    });

    // Setting both sides is what makes the exchange directed; a picked seat
    // must carry its créneau AND its stand, or the server sees a plain demande.
    it('makes the exchange directed when a seat is wanted in return', () => {
      const page = createPage();
      page['posteChoisi'].set(poste());
      page['cibleId'].set('bob');
      page['posteCibleChoisi'].set(
        poste({ creneauId: 9, standId: 'quilles', standNom: 'Quilles' }),
      );

      page['ajouter']();

      expect(page['brouillons']()[0]).toMatchObject({ creneauCibleId: 9, standCibleId: 'quilles' });
      expect(page['brouillons']()[0].creneauCibleLabel).toContain('Quilles');
    });

    it('labels the offered seat with its date, hours and stand', () => {
      const page = createPage();
      page['posteChoisi'].set(
        poste({ date: '2026-08-03', heureDebut: '14:00', heureFin: '18:00' }),
      );
      page['cibleId'].set('bob');

      page['ajouter']();

      expect(page['brouillons']()[0].creneauLabel).toContain('2026-08-03');
      expect(page['brouillons']()[0].creneauLabel).toContain('14:00');
      expect(page['brouillons']()[0].standNom).toBe('Tir à la corde');
    });

    it('drops one line of the batch without touching the others', () => {
      const page = createPage();
      for (const creneauId of [1, 2, 3]) {
        page['posteChoisi'].set(poste({ creneauId }));
        page['cibleId'].set('bob');
        page['ajouter']();
      }

      page['retirer'](1);

      expect(page['brouillons']().map((brouillon) => brouillon.creneauId)).toEqual([1, 3]);
    });
  });

  describe('submitting the batch', () => {
    it('sends nothing when the batch is empty', async () => {
      const page = createPage();

      await page['soumettre']();

      expect(espace.soumettre).not.toHaveBeenCalled();
    });

    it('sends the one demande the form holds in a single gesture', async () => {
      const page = createPage();
      page['choisirPoste'](poste());
      await page['choisirCible']('bob');

      await page['soumettre']();

      expect(espace.soumettre).toHaveBeenCalledExactlyOnceWith([
        expect.objectContaining({ creneauId: 1, standId: 'tir', cibleId: 'bob' }),
      ]);
      expect(page['brouillons']()).toEqual([]);
    });

    it('sends the batch as new demandes and clears it', async () => {
      const page = withOneDraft();

      await page['soumettre']();

      expect(espace.soumettre).toHaveBeenCalledExactlyOnceWith([
        expect.objectContaining({ creneauId: 1, standId: 'tir', cibleId: 'bob' }),
      ]);
      expect(page['brouillons']()).toEqual([]);
      expect(page['envoiEnCours']()).toBe(false);
    });

    it('confirms a fully feasible batch without an alarm', async () => {
      const page = withOneDraft();
      espace.soumettre.mockResolvedValue([demande('d1', 'PROPOSEE')]);

      await page['soumettre']();

      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'success' }),
      );
    });

    // An infeasible demande is still submitted for arbitration, but the
    // animateur has to be told, in business words, that it is unlikely to pass.
    it('warns how many demandes the prevalidation rejected, without dropping them', async () => {
      const page = withOneDraft();
      espace.soumettre.mockResolvedValue([
        demande('d1', 'PROPOSEE', { prevalidationOk: false }),
        demande('d2', 'PROPOSEE', { prevalidationOk: true }),
        demande('d3', 'PROPOSEE', { prevalidationOk: false }),
      ]);

      await page['soumettre']();

      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'warning', message: expect.stringContaining('2') }),
      );
    });

    // `prevalidationOk` is null while not evaluated, which is not a rejection.
    it('does not count an unevaluated prevalidation as a rejection', async () => {
      const page = withOneDraft();
      espace.soumettre.mockResolvedValue([demande('d1', 'PROPOSEE', { prevalidationOk: null })]);

      await page['soumettre']();

      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'success' }),
      );
    });

    it('keeps the batch and reports the failure when the submission is refused', async () => {
      const page = withOneDraft();
      espace.soumettre.mockRejectedValue(new Error('Foire fermée.'));

      await page['soumettre']();

      expect(page['brouillons']()).toHaveLength(1);
      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          variant: 'error',
          message: expect.stringContaining('Foire fermée.'),
        }),
      );
      expect(page['envoiEnCours']()).toBe(false);
    });

    it('refuses a second submission while the first is still in flight', async () => {
      const page = withOneDraft();
      let release!: (value: DemandeEchangeView[]) => void;
      espace.soumettre.mockReturnValue(
        new Promise<DemandeEchangeView[]>((resolve) => {
          release = resolve;
        }),
      );

      const first = page['soumettre']();
      await Promise.resolve();
      expect(page['envoiEnCours']()).toBe(true);

      await page['soumettre']();
      expect(espace.soumettre).toHaveBeenCalledOnce();

      release([]);
      await first;
      expect(page['envoiEnCours']()).toBe(false);
    });
  });

  describe('the history and the demandes received', () => {
    it('decorates every demande with its statut label and class', () => {
      espaceDemandes.set([demande('d1', 'PROPOSEE'), demande('d2', 'ACCEPTEE')]);
      const page = createPage();

      expect(page['demandes']()).toHaveLength(2);
      expect(page['demandes']()[0].statutLabel).not.toBe('');
      expect(page['demandes']()[0].statutClasse).not.toBe(page['demandes']()[1].statutClasse);
    });

    // Only the ones still waiting for MY agreement are actionable; the rest of
    // what targets me is history and must not offer buttons.
    it('keeps only the demandes still waiting for my agreement', () => {
      espaceRecues.set([
        demande('d1', 'EN_ATTENTE_CIBLE'),
        demande('d2', 'PROPOSEE'),
        demande('d3', 'REFUSEE_CIBLE'),
        demande('d4', 'EN_ATTENTE_CIBLE'),
      ]);
      const page = createPage();

      expect(page['recuesEnAttente']().map((row) => row.id)).toEqual(['d1', 'd4']);
    });

    // Issue #531: the espace serves the published plan, so between the
    // acceptation and the publication « Acceptée » sits above the seat from
    // before it. Said of an acceptation only — a refusal moves nothing, so
    // nothing it shows can contradict the planning.
    it('flags an acceptation the next publication still has to carry', () => {
      espaceDemandes.set([
        demande('d1', 'ACCEPTEE', { decideLe: '2026-07-10T09:00:00Z', communiqueeLe: null }),
        demande('d2', 'ACCEPTEE', {
          decideLe: '2026-07-10T09:00:00Z',
          communiqueeLe: '2026-07-10T18:00:00Z',
        }),
        demande('d3', 'REFUSEE', { decideLe: '2026-07-10T09:00:00Z', communiqueeLe: null }),
        demande('d4', 'PROPOSEE', { decideLe: null, communiqueeLe: null }),
      ]);
      const page = createPage();

      expect(page['demandes']().map((row) => row.attentePublication)).toEqual([
        true,
        false,
        false,
        false,
      ]);
    });

    // A demande targeting me is waiting for my own answer: nothing is decided,
    // so nothing can be waiting for a publication either.
    it('never flags a demande received as waiting for a publication', () => {
      espaceRecues.set([demande('d1', 'EN_ATTENTE_CIBLE')]);

      expect(createPage()['recuesEnAttente']()[0].attentePublication).toBe(false);
    });

    it('treats a closed foire as read-only, and an unloaded espace as open', () => {
      espaceView.set(view({ foireOuverte: false }));
      expect(createPage()['foireOpen']()).toBe(false);

      espaceView.set(null);
      expect(createPage()['foireOpen']()).toBe(true);
    });
  });

  describe('acting on a demande', () => {
    // The rows the template hands to each button: one received, one of mine.
    beforeEach(() => {
      espaceRecues.set([demande('d1', 'EN_ATTENTE_CIBLE')]);
      espaceDemandes.set([demande('d1', 'PROPOSEE')]);
    });

    it('confirms an agreement and says the organisation will arbitrate', async () => {
      const page = createPage();

      await page['accorder'](page['recuesEnAttente']()[0]);

      expect(espace.accorderRecue).toHaveBeenCalledExactlyOnceWith('d1');
      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'success' }),
      );
    });

    it('confirms a refusal and says the colleague is informed', async () => {
      const page = createPage();

      await page['decliner'](page['recuesEnAttente']()[0]);

      expect(espace.declinerRecue).toHaveBeenCalledExactlyOnceWith('d1');
      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'success' }),
      );
    });

    it('confirms a withdrawal', async () => {
      const page = createPage();

      await page['annuler'](page['demandes']()[0]);

      expect(espace.annuler).toHaveBeenCalledExactlyOnceWith('d1');
      expect(notifications.notify).toHaveBeenCalledWith(
        expect.objectContaining({ variant: 'success' }),
      );
    });

    // An animateur has no console: a rejected action that says nothing looks
    // like a click that did not register.
    it.each([
      [
        'accorder',
        (page: EspaceEchangesPage) => page['accorder'](page['recuesEnAttente']()[0]),
        espace.accorderRecue,
      ],
      [
        'decliner',
        (page: EspaceEchangesPage) => page['decliner'](page['recuesEnAttente']()[0]),
        espace.declinerRecue,
      ],
      [
        'annuler',
        (page: EspaceEchangesPage) => page['annuler'](page['demandes']()[0]),
        espace.annuler,
      ],
    ])('reports a refused %s instead of failing silently', async (_name, act, stub) => {
      const page = createPage();
      stub.mockRejectedValue(new Error('Demande déjà tranchée.'));

      await act(page);

      expect(notifications.notify).toHaveBeenCalledExactlyOnceWith(
        expect.objectContaining({
          variant: 'error',
          message: expect.stringContaining('Demande déjà tranchée.'),
        }),
      );
    });
  });
});

describe('EspaceEchangesPage rendering', () => {
  let fixture: ComponentFixture<EspaceEchangesPage>;
  const espaceView = signal<EspaceAnimateurView | null>(view());
  const espaceDemandes = signal<DemandeEchangeView[]>([]);
  const espaceRecues = signal<DemandeEchangeView[]>([]);
  let espace: {
    colleagueSeats: ReturnType<typeof vi.fn>;
    soumettre: ReturnType<typeof vi.fn>;
    annuler: ReturnType<typeof vi.fn>;
    accorderRecue: ReturnType<typeof vi.fn>;
    declinerRecue: ReturnType<typeof vi.fn>;
  };

  async function rendre(): Promise<void> {
    espace = {
      colleagueSeats: vi.fn(() => Promise.resolve([])),
      soumettre: vi.fn(() => Promise.resolve(undefined)),
      annuler: vi.fn(() => Promise.resolve(undefined)),
      accorderRecue: vi.fn(() => Promise.resolve(undefined)),
      declinerRecue: vi.fn(() => Promise.resolve(undefined)),
    };
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        {
          provide: EspaceAnimateurService,
          useValue: {
            view: espaceView,
            demandes: espaceDemandes,
            demandesRecues: espaceRecues,
            ...espace,
          },
        },
        { provide: NotificationService, useValue: { notify: vi.fn() } },
      ],
    });
    fixture = TestBed.createComponent(EspaceEchangesPage);
    await fixture.whenStable();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function text(): string {
    return racine().textContent!.replace(/\s+/g, ' ');
  }

  function bouton(libelle: string): HTMLButtonElement | undefined {
    return Array.from(racine().querySelectorAll('button')).find((each) =>
      each.textContent!.includes(libelle),
    );
  }

  beforeEach(() => {
    espaceView.set(view());
    espaceDemandes.set([]);
    espaceRecues.set([]);
  });

  it('says there is nothing yet rather than showing an empty list', async () => {
    await rendre();

    expect(text()).toContain('Aucune demande pour le moment.');
  });

  it('shows the form while the foire is open', async () => {
    await rendre();

    expect(racine().querySelector('.espace-form')).not.toBeNull();
    expect(racine().querySelector('.espace-foire-fermee')).toBeNull();
    // Nothing picked yet: neither sending nor adding to the list is possible.
    expect(bouton('Envoyer ma demande')!.disabled).toBe(true);
    expect(bouton('Ajouter une autre demande')!.disabled).toBe(true);
  });

  it('puts the demandes received above the form', async () => {
    espaceRecues.set([demande('d2', 'EN_ATTENTE_CIBLE', { demandeurId: 'bob', cibleId: 'alice' })]);
    await rendre();

    const receivedCard = racine().querySelector('.espace-demande-recue')!;
    const formulaire = racine().querySelector('.espace-form')!;
    expect(
      receivedCard.compareDocumentPosition(formulaire) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
  });

  it('withdraws every action once the foire is closed, and says so', async () => {
    espaceView.set(view({ foireOuverte: false }));
    espaceDemandes.set([demande('d1', 'PROPOSEE')]);
    espaceRecues.set([demande('d2', 'EN_ATTENTE_CIBLE', { demandeurId: 'bob', cibleId: 'alice' })]);
    await rendre();

    expect(racine().querySelector('.espace-foire-fermee')).not.toBeNull();
    expect(racine().querySelector('.espace-form')).toBeNull();
    expect(bouton('Annuler cette demande')).toBeUndefined();
    expect(bouton("Je suis d'accord")).toBeUndefined();
    expect(bouton('Décliner')).toBeUndefined();
    // The history stays readable: only acting is closed.
    expect(text()).toContain('Mes demandes');
    expect(text()).toContain('Bob Durand');
  });

  // The sentence the aide used to be wrong about: « Acceptée » on its own sent
  // the animateur to check a planning that had not moved (issue #531).
  it('explains an acceptation the publication has not carried yet', async () => {
    espaceDemandes.set([demande('d1', 'ACCEPTEE', { decideLe: '2026-07-10T09:00:00Z' })]);
    await rendre();

    expect(racine().querySelector('.espace-demande-publication')).not.toBeNull();
    expect(text()).toContain('à la prochaine publication');
  });

  it('says nothing of the kind once the publication has carried it', async () => {
    espaceDemandes.set([
      demande('d1', 'ACCEPTEE', {
        decideLe: '2026-07-10T09:00:00Z',
        communiqueeLe: '2026-07-10T18:00:00Z',
      }),
    ]);
    await rendre();

    expect(racine().querySelector('.espace-demande-publication')).toBeNull();
  });

  it('lists a received request with its two seats, and both answers', async () => {
    espaceRecues.set([
      demande('d2', 'EN_ATTENTE_CIBLE', {
        demandeurId: 'bob',
        demandeurNom: 'Bob Durand',
        cibleId: 'alice',
        creneauCibleId: 2,
        dateCible: '2026-08-02',
        heureDebutCible: '14:00',
        heureFinCible: '18:00',
        standCibleNom: 'Molkky',
        motif: 'Mariage',
      }),
    ]);
    await rendre();

    expect(text()).toContain('vous propose de reprendre');
    expect(text()).toContain('contre votre créneau');
    expect(text()).toContain('Molkky');
    expect(text()).toContain('Mariage');

    bouton("Je suis d'accord")!.click();
    await fixture.whenStable();
    expect(espace.accorderRecue).toHaveBeenCalled();
  });

  it('declines a received request through the other button', async () => {
    espaceRecues.set([demande('d2', 'EN_ATTENTE_CIBLE', { demandeurId: 'bob', cibleId: 'alice' })]);
    await rendre();

    bouton('Décliner')!.click();
    await fixture.whenStable();

    expect(espace.declinerRecue).toHaveBeenCalled();
    expect(espace.accorderRecue).not.toHaveBeenCalled();
  });

  it('warns that a pending request would break the planning, without hiding that it was sent anyway', async () => {
    espaceDemandes.set([
      demande('d1', 'PROPOSEE', {
        prevalidationOk: false,
        contraintesViolees: ['Repos quotidien insuffisant'],
      } as Partial<DemandeEchangeView>),
    ]);
    await rendre();

    const alerte = racine().querySelector('.espace-demande-alerte')!;
    expect(alerte.textContent!).toContain('Repos quotidien insuffisant');
    expect(alerte.textContent!).toContain("l'organisation tranchera");
  });

  it('keeps the warning off a request that is already settled', async () => {
    espaceDemandes.set([
      demande('d1', 'REFUSEE', {
        prevalidationOk: false,
        contraintesViolees: ['Repos quotidien insuffisant'],
        commentaireAdmin: 'Impossible ce week-end.',
      } as Partial<DemandeEchangeView>),
    ]);
    await rendre();

    // Nothing left to arbitrate: the warning would only be noise.
    expect(racine().querySelector('.espace-demande-alerte')).toBeNull();
    expect(bouton('Annuler cette demande')).toBeUndefined();
    // The organisation's answer, however, must be shown.
    expect(text()).toContain('Impossible ce week-end.');
  });

  it('lets a pending request be cancelled, and names its status', async () => {
    espaceDemandes.set([demande('d1', 'PROPOSEE')]);
    await rendre();

    expect(racine().querySelector('.espace-statut')!.textContent!.trim()).not.toBe('');
    bouton('Annuler cette demande')!.click();
    await fixture.whenStable();

    expect(espace.annuler).toHaveBeenCalled();
  });
});
