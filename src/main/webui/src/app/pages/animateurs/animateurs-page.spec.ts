// Two halves. The first one is a logic test of the alert badges (the component
// is created, never rendered). The second one renders the page, because the
// claims that matter to a user live in the table and nowhere else: that "tout
// sélectionner" ticks the *displayed* rows and not the referential — the
// difference between deleting four animateurs and deleting a hundred and
// fifty — that the solver lock really greys the writing actions out, and that
// an empty table says why it is empty.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { rowMenuItem } from '../../core/testing/row-menu';
import { ApiError, ApiService } from '../../core/api.service';
import { CODE_EDITION_INACTIVE } from '../../core/edition-inactive';
import { EditionStore } from '../../core/edition.store';
import { AnimateursApi } from '../../core/api/animateurs-api';
import { ProblemesStore } from '../../core/problemes.store';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { NotificationService } from '../../core/notification.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { AnimateurFormDialog } from './animateur-form-dialog';
import { AnimateursPage } from './animateurs-page';
import type {
  Animateur,
  CauseInfaisabilite,
  FeasibilityReport,
  TypologieItem,
} from '../../core/models';
import { seedStore } from '../../core/testing/seed-store';
import { expectOnlyInEmptyState } from '../../core/testing/empty-state';

function animateur(id: string, joursIndisponibles: string[]): Animateur {
  return {
    id,
    prenom: id,
    nom: id.toUpperCase(),
    dateNaissance: '1990-01-01',
    manager: false,
    competences: {},
    souhaits: [],
    joursIndisponibles,
  };
}

function cause(severite: CauseInfaisabilite['severite'], date: string): CauseInfaisabilite {
  return {
    type: 'CRENEAU_SOUS_EFFECTIF',
    severite,
    message: `Manque d'animateurs le ${date}.`,
    creneauId: '12',
    date,
    heureDebut: '12:30',
    heureFin: '15:30',
    standIds: ['tir'],
    contrainteIds: [],
    demande: 6,
    capacite: 4,
    manque: 2,
  };
}

function report(causes: CauseInfaisabilite[]): FeasibilityReport {
  return {
    feasible: false,
    manqueAnimateurs: 2,
    causes,
    totalCauses: causes.length,
    causesCritiques: 0,
    causesElevees: 0,
    message: 'Planning non réalisable en l’état.',
  };
}

const SYNTHESE_VIDE = {
  confirmes: 0,
  relances: 0,
  silencieux: 0,
  dernierePublicationLe: null,
  jamaisPublie: true,
};

function createPage(): AnimateursPage {
  return TestBed.createComponent(AnimateursPage).componentInstance;
}

describe('AnimateursPage alert badges', () => {
  let referenceData: ReferenceDataStore;
  let problemes: ProblemesStore;
  const api = { get: vi.fn(() => Promise.resolve(report([]))) };
  const animateursApi = {
    regenerateToken: vi.fn(() => Promise.resolve(undefined)),
    confirmations: vi.fn(() => Promise.resolve([])),
    syntheseConfirmations: vi.fn(() => Promise.resolve(SYNTHESE_VIDE)),
  };

  beforeEach(() => {
    api.get.mockReset();
    api.get.mockResolvedValue(report([]));
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: Router, useValue: { navigate: vi.fn(() => Promise.resolve(true)) } },
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: convertToParamMap({}) } },
        },
        { provide: ApiService, useValue: api },
        { provide: AnimateursApi, useValue: animateursApi },
        {
          provide: ReferenceCrudService,
          useValue: {
            reload: vi.fn(() => Promise.resolve(undefined)),
            warningsOf: vi.fn(() => []),
          },
        },
        {
          provide: SolverJobService,
          useValue: { solverBusy: () => false, editingLocked: () => false },
        },
        { provide: MatDialog, useValue: { open: vi.fn() } },
      ],
    });
    referenceData = TestBed.inject(ReferenceDataStore);
    problemes = TestBed.inject(ProblemesStore);
  });

  it('flags nobody while no diagnostic is loaded', () => {
    seedStore(referenceData, 'animateurs', [animateur('alice', ['2026-08-01'])]);
    expect(createPage()['alerteParAnimateurId']().size).toBe(0);
  });

  it('flags an animateur unavailable on a day carrying a CRITIQUE cause', async () => {
    seedStore(referenceData, 'animateurs', [
      animateur('alice', ['2026-08-01']),
      animateur('bob', ['2026-08-05']),
    ]);
    const page = createPage();

    api.get.mockResolvedValue(report([cause('CRITIQUE', '2026-08-01')]));
    await problemes.reloadFeasibility();

    expect([...page['alerteParAnimateurId']().keys()]).toEqual(['alice']);
    expect(page['alerteParAnimateurId']().get('alice')).toContain('2026-08-01');
    expect(page['alerteParAnimateurId']().get('alice')).toContain("Manque d'animateurs");
  });

  it('ignores a day that is only ELEVE', async () => {
    seedStore(referenceData, 'animateurs', [animateur('alice', ['2026-08-01'])]);
    const page = createPage();

    api.get.mockResolvedValue(report([cause('ELEVE', '2026-08-01')]));
    await problemes.reloadFeasibility();

    expect(page['alerteParAnimateurId']().size).toBe(0);
  });

  it('ignores an animateur available on every critical day', async () => {
    seedStore(referenceData, 'animateurs', [animateur('alice', [])]);
    const page = createPage();

    api.get.mockResolvedValue(report([cause('CRITIQUE', '2026-08-01')]));
    await problemes.reloadFeasibility();

    expect(page['alerteParAnimateurId']().size).toBe(0);
  });

  it('recomputes when the roster changes', async () => {
    seedStore(referenceData, 'animateurs', []);
    const page = createPage();

    api.get.mockResolvedValue(report([cause('CRITIQUE', '2026-08-01')]));
    await problemes.reloadFeasibility();
    expect(page['alerteParAnimateurId']().size).toBe(0);

    seedStore(referenceData, 'animateurs', [animateur('carole', ['2026-08-01'])]);
    expect(page['alerteParAnimateurId']().has('carole')).toBe(true);
  });
});

function person(id: string, overrides: Partial<Animateur> = {}): Animateur {
  return { ...animateur(id, []), ...overrides };
}

describe('AnimateursPage table', () => {
  let referenceData: ReferenceDataStore;
  let fixture: ComponentFixture<AnimateursPage>;
  let dialog: { open: ReturnType<typeof vi.fn> };
  let confirm: { ask: ReturnType<typeof vi.fn> };
  let notify: ReturnType<typeof vi.fn>;
  let api: { get: ReturnType<typeof vi.fn>; saveText: ReturnType<typeof vi.fn> };
  let animateursApi: {
    recordListExport: ReturnType<typeof vi.fn>;
    regenerateToken: ReturnType<typeof vi.fn>;
    confirmations: ReturnType<typeof vi.fn>;
    syntheseConfirmations: ReturnType<typeof vi.fn>;
    remind: ReturnType<typeof vi.fn>;
  };
  const editingLocked = signal(false);
  /** What the address carries when the page is built; nothing by default. */
  let queryParams: Record<string, string> = {};

  async function rendre(animateurs: Animateur[]): Promise<void> {
    seedStore(referenceData, 'animateurs', animateurs);
    fixture = TestBed.createComponent(AnimateursPage);
    await fixture.whenStable();
  }

  function racine(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  /** Text of every body row, cell by cell. */
  function lignes(): string[][] {
    return Array.from(racine().querySelectorAll('tbody tr')).map((row) =>
      Array.from(row.querySelectorAll('td')).map((cell) => cell.textContent!.trim()),
    );
  }

  /** An item of one row's « ⋯ » menu, by its label. */
  function action(indexLigne: number, nom: string): Promise<HTMLButtonElement> {
    return rowMenuItem(fixture, racine().querySelectorAll('tbody tr')[indexLigne], nom);
  }

  /** The id of each displayed row, read off its name (« alice ALICE »). */
  function ids(): string[] {
    return lignes().map((row) => row[1].split(' ')[0]);
  }

  /** Clicks the sort header whose label starts with `libelle`. */
  async function sort(libelle: string): Promise<void> {
    const entete = Array.from(
      racine().querySelectorAll<HTMLElement>('thead th[mat-sort-header]'),
    ).find((cell) => cell.textContent!.trim().startsWith(libelle));
    expect(entete, `en-tête triable « ${libelle} » absent`).toBeDefined();
    (entete!.querySelector('.mat-sort-header-container') as HTMLElement).click();
    await fixture.whenStable();
  }

  async function filter(text: string): Promise<void> {
    const input = racine().querySelector('app-table-filter input') as HTMLInputElement;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  beforeEach(() => {
    TestBed.resetTestingModule();
    editingLocked.set(false);
    queryParams = {};
    dialog = { open: vi.fn(() => ({ afterClosed: () => of(undefined) })) };
    confirm = { ask: vi.fn(() => Promise.resolve(false)) };
    notify = vi.fn();
    // The referential endpoints answer a list; only /api/feasibility answers a report.
    api = {
      get: vi.fn((url: string) => Promise.resolve(url.includes('feasibility') ? report([]) : [])),
      saveText: vi.fn(() => 'Fichier enregistré'),
    };
    animateursApi = {
      recordListExport: vi.fn(() => Promise.resolve(undefined)),
      regenerateToken: vi.fn(() => Promise.resolve(undefined)),
      confirmations: vi.fn(() => Promise.resolve([])),
      syntheseConfirmations: vi.fn(() => Promise.resolve(SYNTHESE_VIDE)),
      remind: vi.fn(() =>
        Promise.resolve({
          envoyes: [],
          dejaConfirmes: [],
          sansEmail: [],
          dejaRelancesPourCettePublication: [],
          echecs: [],
          sansPoste: [],
          adresseRefusee: [],
        }),
      ),
    };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              get queryParamMap() {
                return convertToParamMap(queryParams);
              },
            },
          },
        },
        { provide: ApiService, useValue: api },
        { provide: AnimateursApi, useValue: animateursApi },
        {
          provide: ReferenceCrudService,
          useValue: {
            reload: vi.fn(() => Promise.resolve(undefined)),
            remove: vi.fn(() => Promise.resolve(true)),
            removeMany: vi.fn(() => Promise.resolve(0)),
            reportError: vi.fn(),
            warningsOf: vi.fn(() => []),
          },
        },
        { provide: SolverJobService, useValue: { solverBusy: () => false, editingLocked } },
        { provide: MatDialog, useValue: dialog },
        { provide: ConfirmService, useValue: confirm },
        { provide: NotificationService, useValue: { notify } },
      ],
    });
    referenceData = TestBed.inject(ReferenceDataStore);
  });

  it('renders one row per animateur: name, age and regime, appreciations in words', async () => {
    seedStore(referenceData, 'typologies', [{ id: 'ambiance', label: 'Ambiance' }]);
    await rendre([
      person('alice', {
        prenom: 'Amélie',
        nom: 'Nothomb',
        dateNaissance: '1990-05-04',
        manager: true,
        competences: { ambiance: 'REFERENT' },
      }),
      person('bob', { prenom: 'Bob', nom: 'Ados', dateNaissance: '2015-01-01' }),
    ]);

    expect(racine().querySelector('h2')).toBeNull();
    expect(racine().querySelector('mat-button-toggle')!.textContent!).toContain('Liste (2)');
    expect(lignes()[0][1]).toBe('Amélie NothombManager');
    // The regime is derived from the birth date, never stored — and said, not a yes/no.
    expect(lignes()[0][2]).toMatch(/^\d+ ans$/);
    expect(lignes()[1][2]).toMatch(/^\d+ ans · mineur$/);
    // The level in words, never the enum's own name.
    expect(racine().querySelector('.animateur-pastille')!.textContent).toContain('Référent');
    expect(lignes().flat().join(' ')).not.toContain('REFERENT');
    // The name leads to the fiche: the consultation dialog is gone.
    expect(racine().querySelector('tbody a.referentiel-nom')!.getAttribute('href')).toBe(
      '/animateurs/alice',
    );
  });

  it('carries the view of the list in the link to the fiche, for its « précédent / suivant »', async () => {
    queryParams = { q: 'Amélie', manager: '1', sort: 'nom', dir: 'desc' };
    await rendre([person('alice', { prenom: 'Amélie', nom: 'Nothomb', manager: true })]);

    const href = racine().querySelector('tbody a.referentiel-nom')!.getAttribute('href')!;
    const url = new URL(href, 'http://localhost');
    expect(url.pathname).toBe('/animateurs/alice');
    expect(Object.fromEntries(url.searchParams)).toEqual({
      q: 'Amélie',
      manager: '1',
      sort: 'nom',
      dir: 'desc',
    });
  });

  it('says the age is unknown rather than guessing it without a birth date', async () => {
    await rendre([person('alice', { dateNaissance: '' })]);

    expect(lignes()[0][2]).toBe('—');
  });

  it('sorts on the age, the youngest first, an unknown age last both ways', async () => {
    await rendre([
      person('mineur', { dateNaissance: '2015-01-01' }),
      person('inconnu', { dateNaissance: '' }),
      person('majeur', { dateNaissance: '1990-01-01' }),
    ]);

    await sort('Âge / régime');
    expect(ids()).toEqual(['mineur', 'majeur', 'inconnu']);

    await sort('Âge / régime');
    expect(ids()).toEqual(['majeur', 'mineur', 'inconnu']);
  });

  it('announces « Exporter les lignes affichées » to the history before saving the file, and saves nothing when refused', async () => {
    await rendre([person('alice'), person('bob')]);
    const bouton = Array.from(racine().querySelectorAll('button')).find((each) =>
      each.textContent!.includes('Exporter les lignes affichées'),
    ) as HTMLButtonElement;

    bouton.click();
    await fixture.whenStable();
    expect(animateursApi.recordListExport).toHaveBeenCalledOnce();
    expect(api.saveText).toHaveBeenCalledOnce();
    expect(animateursApi.recordListExport.mock.invocationCallOrder[0]).toBeLessThan(
      api.saveText.mock.invocationCallOrder[0],
    );

    animateursApi.recordListExport.mockRejectedValueOnce(new Error('refusé'));
    bouton.click();
    await fixture.whenStable();
    expect(api.saveText).toHaveBeenCalledOnce();
  });

  it('counts the seats off the equity report, never the whole plan', async () => {
    api.get.mockImplementation((url: string) => {
      if (url.includes('feasibility')) {
        return Promise.resolve(report([]));
      }
      if (url === '/api/planning/equite') {
        return Promise.resolve({ lignes: [{ animateurId: 'alice', postes: 3 }] });
      }
      return Promise.resolve([]);
    });
    await rendre([person('alice'), person('bob')]);

    expect(api.get).not.toHaveBeenCalledWith(expect.stringContaining('/api/planning/persisted'));
    const entetes = Array.from(racine().querySelectorAll('thead th')).map((cell) =>
      cell.textContent!.trim(),
    );
    const colonne = entetes.findIndex((titre) => titre.startsWith('Postes'));
    expect(colonne).toBeGreaterThan(0);
    expect(lignes().map((row) => row[colonne])).toEqual(['3', '0']);
  });

  it('keeps the identifiers in their natural order by default, not as text', async () => {
    await rendre([person('A10'), person('A2'), person('A1')]);

    expect(ids()).toEqual(['A1', 'A2', 'A10']);
  });

  it('sorts the name column on what the cell shows, first name included', async () => {
    await rendre([
      person('c', { prenom: 'Zoé', nom: 'Abadie' }),
      person('a', { prenom: 'Élodie', nom: 'Blanc' }),
      person('b', { prenom: 'Adrien', nom: 'Costa' }),
    ]);

    await sort('Nom');
    expect(lignes().map((row) => row[1])).toEqual(['Adrien Costa', 'Élodie Blanc', 'Zoé Abadie']);
  });

  it('narrows to the managers and the minors from the URL, each filter shown as a chip', async () => {
    queryParams = { manager: '1', mineurs: '1' };
    await rendre([
      person('a', { manager: true, dateNaissance: '2015-01-01' }),
      person('b', { manager: true }),
      person('c', { dateNaissance: '2015-01-01' }),
    ]);

    expect(ids()).toEqual(['a']);
    const chips = Array.from(racine().querySelectorAll('app-filter-chips mat-chip')).map((chip) =>
      chip.textContent!.replace('cancel', '').trim(),
    );
    expect(chips).toEqual(['Mineurs', 'Managers']);
  });

  it('sorts the unavailability column on the number of days', async () => {
    await rendre([
      person('trois', { joursIndisponibles: ['2026-07-01', '2026-07-02', '2026-07-03'] }),
      person('aucune', { joursIndisponibles: [] }),
      person('une', { joursIndisponibles: ['2026-07-01'] }),
    ]);

    await sort('Indispos');
    expect(ids()).toEqual(['aucune', 'une', 'trois']);
  });

  it('puts what is left to chase on top of the acknowledgement sort', async () => {
    animateursApi.confirmations.mockResolvedValue([
      {
        animateurId: 'confirme',
        statut: 'CONFIRME',
        affecte: true,
        confirmeLe: null,
        relanceLe: null,
      },
      {
        animateurId: 'relance',
        statut: 'RELANCE',
        affecte: true,
        confirmeLe: null,
        relanceLe: null,
      },
      {
        animateurId: 'silencieux',
        statut: 'NON_VU',
        affecte: true,
        confirmeLe: null,
        relanceLe: null,
      },
      {
        animateurId: 'sansPoste',
        statut: 'NON_VU',
        affecte: false,
        confirmeLe: null,
        relanceLe: null,
      },
    ]);
    await rendre([
      person('confirme'),
      person('sansPoste'),
      person('relance'),
      person('silencieux'),
    ]);
    await fixture.whenStable();

    await sort('Accusé de réception');
    // Silencieux, relancé, confirmé — and last the person nothing was asked of.
    expect(ids()).toEqual(['silencieux', 'relance', 'confirme', 'sansPoste']);
  });

  // « Relancer maintenant » (issue #504): mails leave, so the gesture is
  // confirmed first, and the report names who was written to and who was not.

  it('reminds the ticked rows only after an explicit confirmation, and reports by name', async () => {
    animateursApi.remind.mockResolvedValue({
      envoyes: ['alice'],
      dejaConfirmes: ['bob'],
      sansEmail: [],
      dejaRelancesPourCettePublication: [],
      echecs: [],
      sansPoste: [],
      adresseRefusee: [],
    });
    await rendre([
      person('alice', { prenom: 'Alice', nom: 'Martin' }),
      person('bob', { prenom: 'Bob', nom: 'Durand' }),
    ]);
    (racine().querySelector('thead mat-checkbox input') as HTMLInputElement).click();
    await fixture.whenStable();

    const relancer = Array.from(racine().querySelectorAll('app-bulk-actions-bar button')).find(
      (each) => each.textContent!.includes('Relancer maintenant'),
    ) as HTMLButtonElement;
    relancer.click();
    await fixture.whenStable();
    // Refused: no mail leaves on a click that was not confirmed.
    expect(animateursApi.remind).not.toHaveBeenCalled();
    expect(confirm.ask.mock.calls[0][0].title).toContain('2');

    confirm.ask.mockResolvedValue(true);
    relancer.click();
    await fixture.whenStable();
    expect(animateursApi.remind).toHaveBeenCalledExactlyOnceWith(['alice', 'bob']);
    const dernier = notify.mock.calls.at(-1)![0];
    expect(dernier.variant).toBe('success');
    expect(dernier.title).toBe('1 relance(s) envoyée(s)');
    expect(dernier.message).toBe('Déjà confirmés : Bob Durand');
    // The answers are reloaded so the column shows « Relancé » at once.
    expect(animateursApi.confirmations).toHaveBeenCalledTimes(2);
    expect(racine().querySelector('app-bulk-actions-bar')).toBeNull();
  });

  it('greys out « Relancer maintenant » on an inactive edition, the sentence next to the bar', async () => {
    await rendre([person('alice'), person('bob')]);
    (racine().querySelector('thead mat-checkbox input') as HTMLInputElement).click();
    seedStore(TestBed.inject(EditionStore), 'courant', {
      id: 'E1',
      nom: 'Année 2025',
      active: false,
      creeLe: null,
    });
    await fixture.whenStable();

    const relancer = Array.from(racine().querySelectorAll('app-bulk-actions-bar button')).find(
      (each) => each.textContent!.includes('Relancer maintenant'),
    ) as HTMLButtonElement;
    expect(relancer.disabled).toBe(true);
    expect(relancer.getAttribute('aria-describedby')).toBe('animateurs-edition-inactive');
    expect(racine().querySelector('#animateurs-edition-inactive')!.textContent).toContain(
      "Cette édition n'est pas active",
    );
  });

  it('leaves an inactive-edition refusal to the interceptor: no second message', async () => {
    confirm.ask.mockResolvedValue(true);
    animateursApi.remind.mockRejectedValue(
      new ApiError(409, 'conflict', 'inactive', CODE_EDITION_INACTIVE),
    );
    await rendre([person('alice')]);
    (racine().querySelector('thead mat-checkbox input') as HTMLInputElement).click();
    await fixture.whenStable();
    notify.mockClear();

    const relancer = Array.from(racine().querySelectorAll('app-bulk-actions-bar button')).find(
      (each) => each.textContent!.includes('Relancer maintenant'),
    ) as HTMLButtonElement;
    relancer.click();
    await vi.waitFor(() => expect(animateursApi.remind).toHaveBeenCalled());
    await fixture.whenStable();
    expect(notify).not.toHaveBeenCalled();
  });

  it('heads the page with the three counts and the last publication', async () => {
    animateursApi.syntheseConfirmations.mockResolvedValue({
      confirmes: 12,
      relances: 3,
      silencieux: 5,
      dernierePublicationLe: '2026-07-01T10:00:00Z',
      jamaisPublie: false,
    });
    await rendre([person('alice')]);
    await fixture.whenStable();

    const synthese = racine().querySelector('.confirmations-synthese')!.textContent!;
    expect(synthese).toContain('Confirmés 12');
    expect(synthese).toContain('Relancés 3');
    expect(synthese).toContain('Silencieux 5');
    expect(synthese).toContain('Dernière publication le');
  });

  it('says the planning was never published rather than counting nobody', async () => {
    await rendre([person('alice')]);
    await fixture.whenStable();

    expect(racine().querySelector('.confirmations-synthese')!.textContent!.trim()).toBe(
      'Jamais publié',
    );
  });

  it('opens the acknowledgement tooltip without sorting the column it sits in', async () => {
    await rendre([person('alice')]);

    const aide = racine().querySelector('th .column-help') as HTMLButtonElement;
    aide.click();
    await fixture.whenStable();

    expect(racine().querySelectorAll('th[aria-sort]:not([aria-sort="none"])')).toHaveLength(0);
  });

  it('enters the table on arrow down from the quick filter', async () => {
    await rendre([person('alice'), person('bob')]);

    const champ = racine().querySelector('app-table-filter input') as HTMLInputElement;
    champ.focus();
    const touche = new KeyboardEvent('keydown', {
      key: 'ArrowDown',
      bubbles: true,
      cancelable: true,
    });
    champ.dispatchEvent(touche);
    await fixture.whenStable();

    expect(touche.defaultPrevented).toBe(true);
    expect((document.activeElement as HTMLElement).dataset['rowIndex']).toBe('0');
  });

  it('narrows the table on the quick filter, and says when nothing matches', async () => {
    await rendre([
      person('alice', { prenom: 'Amélie', nom: 'Nothomb' }),
      person('bob', { prenom: 'Bob', nom: 'Ados' }),
    ]);

    await filter('nothomb');
    expect(lignes().map((row) => row[1])).toEqual(['Amélie Nothomb']);

    await filter('zzz');
    expect(lignes()).toEqual([]);
    expect(racine().querySelector('.empty-hint')!.textContent!.trim()).toBe(
      'Aucune ligne ne correspond au filtre.',
    );
  });

  it('finds an animateur by the label of a typologie they master, not only by its id', async () => {
    seedStore(referenceData, 'typologies', [
      { id: 'T1', label: 'Jeux de société', polyvalent: false } as TypologieItem,
    ]);
    await rendre([
      person('alice', { prenom: 'Amélie', nom: 'Nothomb', competences: { T1: 'AUTONOME' } }),
      person('bob', { prenom: 'Bob', nom: 'Ados' }),
    ]);

    await filter('societe');
    expect(lignes().map((row) => row[1])).toEqual(['Amélie Nothomb']);

    await filter('T1');
    expect(lignes().map((row) => row[1])).toEqual(['Amélie Nothomb']);
  });

  it('says the referential is empty, what comes first, not that the filter matched nothing', async () => {
    await rendre([]);
    // Its actions are the empty state's alone: the header leaves them out.
    expectOnlyInEmptyState(racine(), ['Ajouter', 'Importer']);

    const vide = racine().querySelector('.empty-state')!;
    expect(vide.textContent).toContain('Un animateur maîtrise des typologies');
    expect(vide.querySelector('a[href="/stands?onglet=typologies"]')).not.toBeNull();
  });

  it('ticks only the displayed rows on "tout sélectionner", and warns that the scope is filtered', async () => {
    await rendre([person('alice', { nom: 'Nothomb' }), person('bob', { nom: 'Ados' })]);

    await filter('nothomb');
    (racine().querySelector('thead mat-checkbox input') as HTMLInputElement).click();
    await fixture.whenStable();

    // The whole point of the warning: this is one click away from a bulk delete.
    expect(
      racine().querySelector('app-bulk-actions-bar .bulk-bar-count')!.textContent!.trim(),
    ).toBe('1 élément(s) sélectionné(s)');
    expect(racine().querySelector('.bulk-bar-scope')).not.toBeNull();
  });

  it('keeps the focused row across a reload of the store, whose objects are all new', async () => {
    await rendre([person('alice', { nom: 'Nothomb' }), person('bob', { nom: 'Ados' })]);
    const ligne = racine().querySelector<HTMLElement>('tr[data-row-index="1"]')!;
    ligne.focus();

    seedStore(referenceData, 'animateurs', [
      person('alice', { nom: 'Nothomb' }),
      person('bob', { nom: 'Adossé' }),
    ]);
    await fixture.whenStable();

    expect(racine().querySelector('tr[data-row-index="1"]')).toBe(ligne);
    expect(document.activeElement).toBe(ligne);
    // The row is kept, its content is not: a rename still shows.
    expect(ligne.textContent).toContain('Adossé');
  });

  it('shows no bulk bar until something is ticked', async () => {
    await rendre([person('alice')]);

    expect(racine().querySelector('app-bulk-actions-bar')).toBeNull();

    (racine().querySelector('tbody mat-checkbox input') as HTMLInputElement).click();
    await fixture.whenStable();
    expect(racine().querySelector('app-bulk-actions-bar')).not.toBeNull();
  });

  it('flags an unavailability falling on a structurally understaffed day, for a screen reader too', async () => {
    await rendre([person('alice', { joursIndisponibles: ['2026-08-01'] })]);
    api.get.mockResolvedValue(report([cause('CRITIQUE', '2026-08-01')]));
    await TestBed.inject(ProblemesStore).reloadFeasibility();
    await fixture.whenStable();

    const icone = racine().querySelector('.row-problem-icon')!;
    expect(icone.getAttribute('aria-label')).toContain('2026-08-01');
  });

  it('offers the espace link only to the animateurs who have one', async () => {
    await rendre([person('alice', { accessToken: 'jeton-1' }), person('bob')]);

    expect((await action(0, 'Copier le lien de son espace animateur')).disabled).toBe(false);
    expect((await action(1, 'Copier le lien de son espace animateur')).disabled).toBe(true);
  });

  it('greys out every writing action while a solve is running, but not the read-only ones', async () => {
    await rendre([person('alice', { accessToken: 'jeton-1' })]);
    editingLocked.set(true);
    await fixture.whenStable();

    expect((await action(0, 'Modifier')).disabled).toBe(true);
    expect((await action(0, 'Supprimer')).disabled).toBe(true);
    expect((await action(0, 'Régénérer le lien de son espace')).disabled).toBe(true);
    expect((racine().querySelector('mat-card-actions button') as HTMLButtonElement).disabled).toBe(
      true,
    );
    // Copying a link changes nothing: locking it would only punish the user
    // for the solver's duration.
    expect((await action(0, 'Copier le lien de son espace animateur')).disabled).toBe(false);
  });

  it('opens the form from the menu, and a blank copy on « Dupliquer »', async () => {
    await rendre([person('alice', { prenom: 'Amélie', nom: 'Nothomb' })]);

    (await action(0, 'Modifier')).click();
    await fixture.whenStable();
    expect(dialog.open.mock.calls[0][0]).toBe(AnimateurFormDialog);
    expect(dialog.open.mock.calls[0][1].data.animateur.id).toBe('alice');

    (await action(0, 'Dupliquer')).click();
    await fixture.whenStable();
    expect(dialog.open.mock.calls[1][1].data).toEqual({
      animateur: null,
      modele: expect.objectContaining({ id: 'alice' }),
    });
  });

  it('regenerates an espace token only after an explicit confirmation', async () => {
    await rendre([person('alice', { accessToken: 'jeton-1' })]);

    (await action(0, 'Régénérer le lien de son espace')).click();
    await fixture.whenStable();
    // Refused: the already-printed PDFs must keep working.
    expect(animateursApi.regenerateToken).not.toHaveBeenCalled();

    confirm.ask.mockResolvedValue(true);
    (await action(0, 'Régénérer le lien de son espace')).click();
    await fixture.whenStable();
    expect(animateursApi.regenerateToken).toHaveBeenCalledExactlyOnceWith('alice');
    expect(notify.mock.calls.at(-1)![0].variant).toBe('success');
  });

  it('reports the failure, and the link itself, when the clipboard refuses', async () => {
    await rendre([person('alice', { accessToken: 'jeton-1' })]);
    Object.defineProperty(navigator, 'clipboard', {
      configurable: true,
      value: {
        writeText: vi.fn(() => Promise.reject(new Error('denied'))),
      },
    });

    (await action(0, 'Copier le lien de son espace animateur')).click();
    await fixture.whenStable();

    // A silent failure would leave the user thinking the link is in their buffer.
    const dernier = notify.mock.calls.at(-1)![0];
    expect(dernier.variant).toBe('warning');
    expect(dernier.message).toContain('/animateur/jeton-1');
  });

  // The invariant the acknowledgement column broke the day it became sortable.
  // Material names the sort control it generates from everything the header
  // cell contains, `aria-label`s of nested controls included: a header holding
  // a help button lends it its whole explanation, and a screen reader reads
  // those lines out on every pass of the focus. A header that holds a named
  // control must therefore name its sort control itself
  // (`shared/sort-header-name.ts`). Written as a sweep rather than a single
  // case: the next sortable column carrying an icon or a checkbox is the one
  // that would bring the defect back.
  it('never lets a sortable header take its name from a control it contains', async () => {
    await rendre([person('alice')]);

    const triables = Array.from(
      racine().querySelectorAll<HTMLElement>('thead th[mat-sort-header]'),
    );
    expect(triables.length, 'colonnes triables rendues').toBeGreaterThan(0);

    for (const entete of triables) {
      const controles = Array.from(entete.querySelectorAll('[aria-label]'));
      if (controles.length === 0) {
        continue;
      }
      const conteneur = entete.querySelector('.mat-sort-header-container');
      expect(conteneur, 'conteneur de tri de Material').not.toBeNull();
      const nomme =
        conteneur!.hasAttribute('aria-label') || conteneur!.hasAttribute('aria-labelledby');
      expect(
        nomme,
        `l'en-tête « ${entete.textContent!.trim().slice(0, 30)} » contient un contrôle nommé ` +
          `(« ${controles[0].getAttribute('aria-label')!.slice(0, 40)}… ») et laisse son bouton de ` +
          `tri se nommer par son contenu : appliquer appSortHeaderName`,
      ).toBe(true);
    }
  });

  it('announces the acknowledgement header by its title, and the help by its explanation', async () => {
    await rendre([person('alice')]);

    const entete = Array.from(
      racine().querySelectorAll<HTMLElement>('thead th[mat-sort-header]'),
    ).find((cell) => cell.textContent!.trim().startsWith('Accusé de réception'))!;
    const reference = entete
      .querySelector('.mat-sort-header-container')!
      .getAttribute('aria-labelledby');

    expect(racine().querySelector(`#${reference}`)!.textContent!.trim()).toBe(
      'Accusé de réception',
    );
    // The help keeps the whole thing: that is what issue #338 put there, and
    // what a screen reader must read when the focus reaches the button itself.
    expect(entete.querySelector('.column-help')!.getAttribute('aria-label')).toContain(
      "Ce que l'animateur a répondu",
    );
  });
});
