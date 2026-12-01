import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiService } from './api.service';
import { ProblemesStore } from './problemes.store';
import type {
  Animateur,
  CauseInfaisabilite,
  ConstraintsView,
  FeasibilityReport,
  Stand,
} from './models';
import { ReferenceDataStore } from './reference-data.store';
import { seedStore } from './testing/seed-store';

function cause(overrides: Partial<CauseInfaisabilite> = {}): CauseInfaisabilite {
  return {
    type: 'CRENEAU_SOUS_EFFECTIF',
    severite: 'ELEVE',
    message: 'Il manque 2 animateurs.',
    creneauId: '12',
    date: '2026-08-01',
    heureDebut: '12:30',
    heureFin: '15:30',
    standIds: ['tir'],
    contrainteIds: [],
    demande: 6,
    capacite: 4,
    manque: 2,
    ...overrides,
  };
}

function report(causes: CauseInfaisabilite[]): FeasibilityReport {
  return {
    feasible: causes.length === 0,
    manqueAnimateurs: 2,
    causes,
    totalCauses: causes.length,
    causesCritiques: 0,
    causesElevees: 0,
    message: 'Planning non réalisable en l’état.',
  };
}

function constraintsView(): ConstraintsView {
  return {
    analysedAt: '2026-07-01T10:00:00Z',
    scoreGlobal: '-2hard/0medium/0soft',
    postesNonPourvus: 0,
    faisabilite: null,
    hardScore: -2,
    contraintesAdHocEnCause: [],
    scoreHorsPlancher: '-2hard/0medium/0soft',
    plancherMedium: 0,
    plancherSoft: 0,
    pivotEcarts: [],
    lecture: [],
    planChangedSince: false,
    contraintes: [
      {
        name: 'dureeHebdomadaireMax',
        niveau: 'HARD',
        categorie: 'Légal',
        description: 'Durée hebdomadaire maximale.',
        actif: true,
        protegee: true,
        legale: true,
        dosable: false,
        poids: 1,
        score: '-2hard/0medium/0soft',
        matchCount: 2,
        violations: ['Alice : 52 h'],
        postesEvalues: null,
        plancher: null,
        references: [],
      },
    ],
  };
}

/** Fake ApiService routing GETs by URL, failing on anything not scripted. */
class FakeApi {
  responses: Record<string, unknown> = {};
  get = vi.fn((url: string) => {
    if (!(url in this.responses)) {
      return Promise.reject(new Error(`Unexpected GET ${url}`));
    }
    const response = this.responses[url];
    if (response instanceof Error) {
      return Promise.reject(response);
    }
    return Promise.resolve(response);
  });
}

describe('ProblemesStore', () => {
  let store: ProblemesStore;
  let api: FakeApi;

  beforeEach(() => {
    api = new FakeApi();
    TestBed.configureTestingModule({
      providers: [ProblemesStore, { provide: ApiService, useValue: api }],
    });
    store = TestBed.inject(ProblemesStore);
  });

  describe('reloadFeasibility', () => {
    it('starts empty and reports nothing infeasible', () => {
      expect(store.report()).toBeNull();
      expect(store.infeasible()).toBe(false);
      expect(store.problemes()).toEqual([]);
    });

    it('stores the report and clears any previous error', async () => {
      api.responses = { '/api/feasibility': report([cause()]) };
      await store.reloadFeasibility();
      expect(store.infeasible()).toBe(true);
      expect(store.causes()).toHaveLength(1);
      expect(store.error()).toBe('');
      expect(store.loading()).toBe(false);
    });

    it('names the stands of a cause from the referential the store holds', async () => {
      seedStore(TestBed.inject(ReferenceDataStore), 'stands', [
        { id: 'tir', nom: 'Tir à l’arc' } as Stand,
      ]);
      api.responses = { '/api/feasibility': report([cause()]) };
      await store.reloadFeasibility();
      expect(store.problemes()[0].details).toContain('Stands : Tir à l’arc');
    });

    // The endpoint may be missing on an older server: badging pages must survive it.
    it('keeps a null report and records the error when the endpoint fails', async () => {
      api.responses = { '/api/feasibility': new Error('HTTP 404') };
      await store.reloadFeasibility();
      expect(store.report()).toBeNull();
      expect(store.infeasible()).toBe(false);
      expect(store.error()).toBe('HTTP 404');
      expect(store.loading()).toBe(false);
    });
  });

  describe('reload', () => {
    it('merges both sources into one ranked list', async () => {
      api.responses = {
        '/api/feasibility': report([cause({ severite: 'CRITIQUE' })]),
        '/api/constraints': constraintsView(),
      };
      await store.reload();
      expect(store.problemes().map((probleme) => probleme.source)).toEqual([
        'FAISABILITE',
        'CONTRAINTE',
      ]);
      expect(store.comptage()).toEqual({ bloquants: 2, avertissements: 0, mineurs: 0, total: 2 });
    });

    it('folds the relay-less breaks into the list and into the one-line alert', async () => {
      api.responses = {
        '/api/feasibility': report([]),
        '/api/constraints': { ...constraintsView(), contraintes: [] },
        '/api/pauses': {
          journeesAnalysees: 1,
          pausesDues: 1,
          relaisManquants: 1,
          message: '',
          journees: [
            {
              animateurId: 'alice',
              nomComplet: 'Alice Martin',
              mineur: false,
              date: '2026-08-01',
              jour: 1,
              sequences: [
                {
                  debut: '13:00:00',
                  fin: '20:00:00',
                  minutes: 420,
                  pausesDues: [
                    {
                      debut: '19:00:00',
                      fin: '19:20:00',
                      heureLimite: '19:00:00',
                      dureeMinutes: 20,
                      standId: 'tir',
                      standNom: 'Tir',
                      relais: [],
                      relaisDisponible: false,
                      simultanee: false,
                    },
                  ],
                },
              ],
              pausesPlanifiees: [],
              coupuresRepas: [],
            },
          ],
        },
      };
      await store.reload();
      expect(store.pauses()?.relaisManquants).toBe(1);
      expect(store.problemes().map((probleme) => probleme.source)).toEqual(['PAUSES']);
      expect(store.problemes()[0].liens).toEqual([]);
      expect(store.alertePausesSansRelais()).toContain('1 pause(s) légale(s) sans relais');
      expect(store.error()).toBe('');
    });

    it('reads the grouped arrivals and names their members from the referential', async () => {
      seedStore(TestBed.inject(ReferenceDataStore), 'animateurs', [
        { id: 'a1', prenom: 'Ines', nom: 'Martin' } as Animateur,
        { id: 'a2', prenom: 'Oscar', nom: 'Petit' } as Animateur,
      ]);
      api.responses = {
        '/api/feasibility': report([]),
        '/api/constraints': { ...constraintsView(), contraintes: [] },
        '/api/planning/arrivees-groupees': {
          toleranceMinutes: 30,
          groups: [
            {
              contrainteId: 'G1',
              animateurIds: ['a1', 'a2'],
              misalignedDays: 1,
              days: [
                {
                  date: '2026-08-01',
                  aligned: false,
                  working: ['a1'],
                  absent: ['a2'],
                  arrivalSpreadMinutes: 0,
                  departureSpreadMinutes: 0,
                  hours: [],
                },
              ],
            },
          ],
        },
      };
      await store.reload();
      expect(store.problemes().map((probleme) => probleme.source)).toEqual(['COVOITURAGE']);
      expect(store.problemes()[0].details).toEqual([
        'Ines Martin, Oscar Petit · 2026-08-01 — sans Oscar Petit',
      ]);
    });

    it('says nothing about breaks when every one has a relay, or when the endpoint fails', async () => {
      api.responses = {
        '/api/feasibility': report([]),
        '/api/constraints': { ...constraintsView(), contraintes: [] },
        '/api/pauses': {
          journeesAnalysees: 1,
          pausesDues: 1,
          relaisManquants: 0,
          message: '',
          journees: [
            {
              animateurId: 'alice',
              nomComplet: 'Alice Martin',
              mineur: false,
              date: '2026-08-01',
              jour: 1,
              sequences: [
                {
                  debut: '13:00:00',
                  fin: '20:00:00',
                  minutes: 420,
                  pausesDues: [
                    {
                      debut: '19:00:00',
                      fin: '19:20:00',
                      heureLimite: '19:00:00',
                      dureeMinutes: 20,
                      standId: 'tir',
                      standNom: 'Tir',
                      relais: [],
                      relaisDisponible: false,
                      simultanee: false,
                    },
                  ],
                },
              ],
              pausesPlanifiees: [],
              coupuresRepas: [],
            },
          ],
        },
      };
      await store.reload();
      expect(store.alertePausesSansRelais()).toBe('');
      expect(store.problemes()).toEqual([]);

      // A missing endpoint shortens the list; it is never the screen's failure.
      api.responses = {
        '/api/feasibility': report([]),
        '/api/constraints': { ...constraintsView(), contraintes: [] },
      };
      await store.reload();
      expect(store.pauses()).toBeNull();
      expect(store.alertePausesSansRelais()).toBe('');
      expect(store.error()).toBe('');

      // An answer that is not a report is ignored the same way.
      api.responses['/api/pauses'] = 'pas un rapport';
      await store.reload();
      expect(store.pauses()).toBeNull();
    });

    it('still exposes the source that answered when the other one fails', async () => {
      api.responses = {
        '/api/feasibility': new Error('HTTP 404'),
        '/api/constraints': constraintsView(),
      };
      await store.reload();
      expect(store.report()).toBeNull();
      expect(store.constraints()).not.toBeNull();
      expect(store.problemes()).toHaveLength(1);
      expect(store.error()).toBe('HTTP 404');
    });
  });

  describe('shareConstraints', () => {
    it('feeds the legal alert with what the Contraintes screen hands over', () => {
      const view = constraintsView();

      store.shareConstraints({
        ...view,
        contraintes: [{ ...view.contraintes[0], actif: false }],
      });
      expect(store.alerteReglesLegales()).toContain('dureeHebdomadaireMax');

      store.shareConstraints(view);
      expect(store.alerteReglesLegales()).toBe('');
    });

    // Issue #595 ships `mineurNecessiteEncadrementMajeur` off. It is protected
    // and it is off, but nobody switched it off: warning about it would put a
    // permanent banner on every fresh edition, and a banner that is always
    // there is one nobody reads when it finally means something.
    it('says nothing about a rule the catalogue itself ships switched off', () => {
      const view = constraintsView();

      store.shareConstraints({
        ...view,
        contraintes: [{ ...view.contraintes[0], actif: false, activeByDefault: false }],
      });

      expect(store.alerteReglesLegales()).toBe('');
      expect(store.reglesLegalesDesactivees()).toEqual([]);
    });

    // An older payload carries no `activeByDefault` at all; the banner must
    // keep working on it rather than fall silent.
    it('still warns when the payload does not say what the default is', () => {
      const view = constraintsView();

      store.shareConstraints({
        ...view,
        contraintes: [{ ...view.contraintes[0], actif: false, activeByDefault: undefined }],
      });

      expect(store.alerteReglesLegales()).toContain('dureeHebdomadaireMax');
    });
  });

  describe('badge indexes', () => {
    it('are empty while nothing is loaded', () => {
      expect(store.causeParStandId().size).toBe(0);
      expect(store.causeParCreneauId().size).toBe(0);
      expect(store.causeCritiqueParDate().size).toBe(0);
      expect(store.causeParContrainteAdHocId().size).toBe(0);
    });

    it('indexes every ad hoc constraint named by a contradiction', async () => {
      api.responses = {
        '/api/feasibility': report([
          cause({
            type: 'CONTRAINTES_AD_HOC_CONTRADICTOIRES',
            severite: 'CRITIQUE',
            message: 'C1 et C2 se contredisent.',
            standIds: [],
            contrainteIds: ['C1', 'C2'],
          }),
        ]),
      };
      await store.reloadFeasibility();
      // Both are badged: which one to delete is the user's arbitration.
      expect([...store.causeParContrainteAdHocId().keys()]).toEqual(['C1', 'C2']);
      expect(store.causeParContrainteAdHocId().get('C2')?.message).toBe(
        'C1 et C2 se contredisent.',
      );
    });

    it('indexes every stand named by a cause', async () => {
      api.responses = { '/api/feasibility': report([cause({ standIds: ['tir', 'quilles'] })]) };
      await store.reloadFeasibility();
      expect([...store.causeParStandId().keys()]).toEqual(['tir', 'quilles']);
      expect(store.causeParStandId().get('quilles')?.message).toBe('Il manque 2 animateurs.');
      expect(store.causeParStandId().has('echecs')).toBe(false);
    });

    it('keeps the first (most severe) cause when a stand appears twice', async () => {
      api.responses = {
        '/api/feasibility': report([
          cause({ severite: 'CRITIQUE', message: 'la plus grave' }),
          cause({ severite: 'ELEVE', message: 'la moins grave' }),
        ]),
      };
      await store.reloadFeasibility();
      expect(store.causeParStandId().get('tir')?.message).toBe('la plus grave');
    });

    it('keys créneaux by their stringified id and skips causes without one', async () => {
      api.responses = {
        '/api/feasibility': report([
          cause({ creneauId: '12' }),
          cause({ creneauId: null, date: null }),
        ]),
      };
      await store.reloadFeasibility();
      expect([...store.causeParCreneauId().keys()]).toEqual(['12']);
      expect(store.causeParCreneauId().get(String(12))).toBeDefined();
    });

    it('indexes dates of CRITIQUE causes only', async () => {
      api.responses = {
        '/api/feasibility': report([
          cause({ severite: 'ELEVE', date: '2026-08-01' }),
          cause({ severite: 'CRITIQUE', date: '2026-08-02' }),
        ]),
      };
      await store.reloadFeasibility();
      expect([...store.causeCritiqueParDate().keys()]).toEqual(['2026-08-02']);
    });
  });
});
