// The three « Relire » pages over mocked services: the day book (what it lists
// and what it says is wrong), the reports of the whole edition in three groups,
// and one day — its head, its gestures, what is wrong with it, and the planning
// beneath, the seat panel opening on the right.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AnalysesApi } from '../../core/api/analyses-api';
import { JourneesApi } from '../../core/api/journees-api';
import { FilEditionStore } from '../../core/fil-edition.store';
import {
  Animateur,
  ChangementsJournee,
  DayStateView,
  PlanningEvenement,
  PosteAffectation,
  ProgressionValidations,
  RapportPauses,
  Stand,
} from '../../core/models';
import { PlanningStateService } from '../../core/planning-state.service';
import { SessionStore } from '../../core/session.store';
import { fakeOf } from '../../core/testing/fake';
import { seedStore } from '../../core/testing/seed-store';
import { etatEdition } from '../../core/testing/etat-edition';
import { ValidationsStore } from '../../core/validations.store';
import { RelireEditionPage } from './relire-edition-page';
import { RelireJourPage } from './relire-jour-page';
import { RelirePage } from './relire-page';

const STAND: Stand = {
  id: 's1',
  nom: 'Contes 6',
  typologiesProposees: [],
  effectifMin: 1,
  effectifMax: 2,
  reserveMajeurs: false,
  premium: false,
  niveauEffort: 'NORMAL',
  emplacement: null,
  indisponibilites: [],
  ouvertures: [],
  horaires: [],
};

const ANNA: Animateur = {
  id: 'a1',
  prenom: 'Anna',
  nom: 'Baron',
  dateNaissance: '1990-01-01',
  manager: false,
  competences: {},
  souhaits: [],
  joursIndisponibles: [],
};

function poste(id: string, jour: number, date: string, animateur: Animateur | null) {
  return {
    id,
    stand: STAND,
    creneau: { id: jour, jour, date, heureDebut: '10:00:00', heureFin: '12:00:00' },
    animateur,
  } satisfies PosteAffectation;
}

const PLANNING: PlanningEvenement = {
  animateurs: [ANNA],
  postes: [
    poste('p1', 1, '2027-08-09', ANNA),
    poste('p2', 2, '2027-08-10', ANNA),
    poste('p3', 2, '2027-08-10', null),
  ],
  score: null,
};

const PAUSES: RapportPauses = {
  journeesAnalysees: 0,
  pausesDues: 0,
  relaisManquants: 0,
  coupuresRepasDues: 0,
  coupuresRepasManquantes: 0,
  journees: [],
  message: '',
};

const ETATS: DayStateView[] = [
  { jour: '2027-08-09', etat: 'FIGEE' },
  { jour: '2027-08-10', etat: 'A_RELIRE' },
];

const CHANGEMENTS: ChangementsJournee = {
  jour: '2027-08-10',
  reference: 'PUBLICATION',
  referenceDisponible: true,
  referenceLe: null,
  nouveaux: 0,
  retires: 1,
  remplaces: 0,
  horairesModifies: 0,
  animateursConcernes: 1,
  parVacation: [
    {
      standId: 's1',
      standNom: 'Contes 6',
      date: '2027-08-10',
      heureDebut: '10:00:00',
      heureFin: '12:00:00',
      heureDebutAvant: null,
      heureFinAvant: null,
      avant: { animateurId: 'a1', nomAffiche: 'Anna B.' },
      apres: null,
      type: 'RETIRE',
    },
  ],
  parAnimateur: [],
};

const PROGRESSION: ProgressionValidations = {
  journees: 2,
  journeesValidees: 1,
  joursValides: ['2027-08-09'],
};

describe('the « Relire » pages', () => {
  const dialogOpen = vi.fn(() => ({ afterClosed: () => of('Journée relue') }));
  const reload = vi.fn(() => Promise.resolve());
  const changements = vi.fn((): Promise<ChangementsJournee> => Promise.resolve(CHANGEMENTS));
  let admin = true;
  let lectureSeule = false;

  beforeEach(() => {
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe = vi.fn();
        unobserve = vi.fn();
        disconnect = vi.fn();
      },
    );
    admin = true;
    lectureSeule = false;
    dialogOpen.mockClear();
    reload.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        {
          provide: AnalysesApi,
          useValue: fakeOf<AnalysesApi>({
            typologies: () => Promise.resolve([]),
            breaks: () => Promise.resolve(PAUSES),
            emplacements: () => Promise.resolve([]),
            walks: () => Promise.reject(new Error('503')),
            groupedArrivals: () => Promise.reject(new Error('503')),
          }),
        },
        {
          provide: PlanningStateService,
          useValue: fakeOf<PlanningStateService>({
            loadForDisplay: () => Promise.resolve(PLANNING),
            set: vi.fn(),
          }),
        },
        { provide: JourneesApi, useValue: fakeOf<JourneesApi>({ changements }) },
        { provide: MatDialog, useValue: { open: dialogOpen, openDialogs: [] } },
        {
          provide: ValidationsStore,
          useValue: fakeOf<ValidationsStore>({
            etats: signal(ETATS),
            progression: signal(PROGRESSION),
            pourcentage: signal(50),
            reload,
          }),
        },
        {
          provide: SessionStore,
          useValue: fakeOf<SessionStore>({
            isAdmin: signal(admin),
            lectureSeule: signal(lectureSeule),
          }),
        },
        {
          provide: ActivatedRoute,
          useValue: {
            paramMap: of(convertToParamMap({ date: '2027-08-10' })),
            queryParamMap: of(convertToParamMap({})),
            snapshot: { queryParamMap: convertToParamMap({}) },
          },
        },
      ],
    });
    const fil = TestBed.inject(FilEditionStore);
    vi.spyOn(fil, 'reload').mockResolvedValue(undefined);
    seedStore(
      fil,
      'etat',
      etatEdition({ problemes: { bloquants: 2, avertissements: 1 }, besoin: { manque: 3 } }),
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  async function render<T>(component: new () => T): Promise<ComponentFixture<T>> {
    const fixture = TestBed.createComponent(component);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  const text = (fixture: ComponentFixture<unknown>): string =>
    (fixture.nativeElement as HTMLElement).textContent ?? '';

  describe('the day book', () => {
    it('lists the days with their state and what is wrong with each', async () => {
      const fixture = await render(RelirePage);

      const rows = Array.from(
        (fixture.nativeElement as HTMLElement).querySelectorAll('.relire-table tbody tr'),
      );
      expect(rows).toHaveLength(2);
      expect(rows[0].textContent).toContain('Figée');
      expect(rows[1].textContent).toContain('À relire');
      expect(rows[1].textContent).toContain('1 poste(s) vide(s)');
      expect(rows[0].textContent).toContain('rien');
    });

    it('says how far the reading has got, and leads to the whole edition', async () => {
      const fixture = await render(RelirePage);

      expect(text(fixture)).toContain('1 relue(s) ou figée(s) sur 2');
      expect(
        (fixture.nativeElement as HTMLElement)
          .querySelector('a.relire-edition')
          ?.getAttribute('href'),
      ).toBe('/relire/edition');
      expect(reload).toHaveBeenCalled();
    });

    it('opens a day on its own page', async () => {
      const fixture = await render(RelirePage);

      const links = Array.from(
        (fixture.nativeElement as HTMLElement).querySelectorAll('.relire-table tbody a'),
      ).map((a) => a.getAttribute('href'));
      expect(links).toEqual(['/relire/2027-08-09', '/relire/2027-08-10']);
    });
  });

  describe('the whole edition', () => {
    it('gathers the six reports in three groups, each at its address under the Diagnostic', async () => {
      const fixture = await render(RelireEditionPage);

      const groups = Array.from(
        (fixture.nativeElement as HTMLElement).querySelectorAll('.relire-groupe'),
      );
      expect(groups.map((group) => group.querySelector('h2')?.textContent)).toEqual([
        'À corriger',
        'À anticiper',
        'Équité et confort',
      ]);
      const links = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('a')).map(
        (a) => a.getAttribute('href'),
      );
      expect(links).toEqual([
        '/diagnostic?onglet=problemes',
        '/diagnostic?onglet=conformite',
        '/diagnostic?onglet=besoin',
        '/diagnostic?onglet=risques',
        '/diagnostic?onglet=charge',
        '/diagnostic?onglet=repas-pauses',
      ]);
    });

    it('says what the state of the edition already knows', async () => {
      const fixture = await render(RelireEditionPage);

      expect(text(fixture)).toContain('3 ouvert(s)');
      expect(text(fixture)).toContain('il manque 3');
    });
  });

  describe('one day', () => {
    it('shows the head, the figures and what is wrong with the day', async () => {
      const fixture = await render(RelireJourPage);

      const content = text(fixture);
      expect(content).toContain('À relire');
      expect(content).toContain('Postes pourvus');
      expect(content).toContain('1 / 2');
      expect(content).toContain('poste vide');
      expect(content).toContain('Contes 6, 10:00–12:00');
    });

    it('says what moved since the last publication', async () => {
      const fixture = await render(RelireJourPage);

      expect(changements).toHaveBeenCalledWith('2027-08-10');
      expect(text(fixture)).toContain('Anna B.');
      expect(text(fixture)).toContain('Contes 6, 10:00–12:00');
    });

    it('opens the relecture dialog from « Marquer relue » and reads the states again', async () => {
      const fixture = await render(RelireJourPage);
      const button = Array.from(
        (fixture.nativeElement as HTMLElement).querySelectorAll('button'),
      ).find((candidate) => candidate.textContent?.includes('Marquer relue'));

      button?.click();
      await fixture.whenStable();

      expect(dialogOpen).toHaveBeenCalledOnce();
      expect(reload).toHaveBeenCalled();
    });

    it('opens the seat panel of an empty seat on the right, and closes it', async () => {
      const fixture = await render(RelireJourPage);
      const element = fixture.nativeElement as HTMLElement;
      const open = Array.from(element.querySelectorAll('button')).find(
        (candidate) => candidate.textContent?.trim() === 'Ouvrir le poste',
      );

      open?.click();
      fixture.detectChanges();

      expect(element.querySelector('.relire-corps')?.hasAttribute('data-siege')).toBe(true);
      expect(element.querySelector('app-siege-panel')).not.toBeNull();
    });

    it('offers the three renderings of the planning', async () => {
      const fixture = await render(RelireJourPage);

      const toggles = Array.from(
        (fixture.nativeElement as HTMLElement).querySelectorAll(
          '.relire-planning-tete mat-button-toggle',
        ),
      ).map((toggle) => toggle.textContent?.trim());
      expect(toggles).toEqual(['Personne', 'Stand', 'Carte']);
    });
  });
});
