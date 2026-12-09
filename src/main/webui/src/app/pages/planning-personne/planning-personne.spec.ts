import { describe, expect, it } from 'vitest';
import {
  Animateur,
  Creneau,
  HeuresAnimateur,
  HeuresRapport,
  LigneEquite,
  PlanningEvenement,
  PosteAffectation,
  RapportEquite,
  Stand,
} from '../../core/models';
import { NO_SORT, SortState } from '../../core/view-query-params';
import { planningDays } from '../journee/journee';
import {
  buildTableauPersonnes,
  summaryKeys,
  FiltresPersonne,
  readDensitePersonne,
  readPersonView,
} from './planning-personne';

function stand(id: string): Stand {
  return {
    id,
    nom: id,
    typologiesProposees: [],
    effectifMin: 1,
    effectifMax: 2,
    reserveMajeurs: false,
    premium: false,
    niveauEffort: 'NORMAL',
    emplacement: null,
    horaires: [],
  };
}

function personne(id: string, prenom: string, joursIndisponibles: string[] = []): Animateur {
  return {
    id,
    prenom,
    nom: 'X',
    dateNaissance: '1990-01-01',
    manager: false,
    competences: {},
    souhaits: [],
    joursIndisponibles,
  };
}

const MATIN: Creneau = {
  id: 1,
  jour: 1,
  date: '2026-09-05',
  heureDebut: '09:00',
  heureFin: '12:00',
};
const SOIR: Creneau = {
  id: 2,
  jour: 1,
  date: '2026-09-05',
  heureDebut: '18:00',
  heureFin: '22:00',
};
const LENDEMAIN: Creneau = {
  id: 3,
  jour: 2,
  date: '2026-09-06',
  heureDebut: '09:00',
  heureFin: '12:00',
};
const TIR = stand('Tir');
const DIXIT = stand('Dixit');
const ALICE = personne('a', 'Alice');
const BRUNO = personne('b', 'Bruno', ['2026-09-06']);
const CHLOE = personne('c', 'Chloé');

function siege(id: string, sur: Stand, creneau: Creneau, qui: Animateur | null): PosteAffectation {
  return { id, stand: sur, creneau, animateur: qui };
}

const PLANNING: PlanningEvenement = {
  animateurs: [ALICE, BRUNO, CHLOE],
  postes: [
    siege('p1', TIR, MATIN, ALICE),
    siege('p2', DIXIT, SOIR, ALICE),
    siege('p3', TIR, LENDEMAIN, ALICE),
    siege('p4', TIR, MATIN, BRUNO),
  ],
  score: null,
};

function ligneEquite(id: string, nom: string, heuresTotal: number): LigneEquite {
  return {
    animateurId: id,
    nom,
    heuresTotal,
    heuresParSemaine: { '2026-W36': heuresTotal },
    heuresSoiree: id === 'a' ? 2 : 0,
    heuresWeekEnd: heuresTotal,
    heuresJourFerie: 0,
    postes: 1,
    postesPenibles: 0,
    standsDistincts: 1,
    typologiesDistinctes: 1,
    emplacementsDistinctsParJourMax: 1,
    tauxSouhaits: 0,
    tauxAppreciation: 0,
    joursTravailles: 1,
    joursRepos: 1,
    plusLongueSerie: 1,
  };
}

const EQUITE: RapportEquite = {
  heureDebutSoiree: '20:00:00',
  semaines: ['2026-W36'],
  lignes: [ligneEquite('a', 'Alice X', 10), ligneEquite('b', 'Bruno X', 3)],
  syntheses: { heuresTotal: { mediane: 6.5, min: 3, max: 10, ecartType: 3.5 } },
  colonnesSolveur: [],
};

function ligneHeures(id: string, nom: string, total: number, heuresDimanche = 0): HeuresAnimateur {
  return {
    animateurId: id,
    nom,
    heuresParSemaine: total > 0 ? { '2026-W36': total } : {},
    total,
    heuresDimanche,
    heuresJourFerie: 0,
    heuresDimancheFerie: 0,
    heuresNuit: 0,
    heuresSoiree: id === 'a' ? 2 : 0,
    amplitudeMaxHeures: id === 'a' ? 14 : 4,
    joursAmplitudeElevee: id === 'a' ? 1 : 0,
  };
}

/** The Heures report lists every animateur; Chloé, holding no seat, has no week. */
const HEURES: HeuresRapport = {
  heureDebutSoiree: '20:00:00',
  semaines: ['2026-W36'],
  animateurs: [
    ligneHeures('a', 'Alice X', 10, 3),
    ligneHeures('b', 'Bruno X', 3),
    ligneHeures('c', 'Chloé X', 0),
  ],
  seuilAmplitudeMinutes: 720,
  regleAmplitudeActive: false,
};

function tableau(filtres: Partial<FiltresPersonne> = {}) {
  return buildTableauPersonnes(PLANNING, planningDays(PLANNING.postes), EQUITE, HEURES, {
    animateur: '',
    standsRetenus: null,
    recherche: '',
    sansReposSeulement: false,
    toutesColonnes: false,
    tri: NO_SORT,
    ...filtres,
  });
}

describe('Par personne', () => {
  it('reads its view and its density tolerantly, the Jours de repos keys included', () => {
    expect(readPersonView('frise')).toBe('frise');
    expect(readPersonView('synthese')).toBe('synthese');
    expect(readPersonView('treemap')).toBe('grille');
    expect(readDensitePersonne('compact')).toBe('compact');
    expect(readDensitePersonne('confort')).toBe('detail');
  });

  it('puts the stand and the hours in the cell, coloured by the day', () => {
    const alice = tableau().lignes.find((ligne) => ligne.animateurId === 'a')!;

    expect(alice.cases[0].stands).toBe('Tir, Dixit');
    expect(alice.cases[0].heures).toBe('09:00–12:00, 18:00–22:00');
    expect(alice.cases[0].classe).toContain('planning-personne-travaille');
    // Past 20:00, the one evening of the application.
    expect(alice.cases[0].classe).toContain('planning-personne-soiree');
    expect(alice.cases[0].posteId).toBe('p1');
  });

  it('lists each stretch with its hours, joining back-to-back seats on one stand', () => {
    const midi: Creneau = { ...MATIN, id: 4, heureDebut: '12:00', heureFin: '14:00' };
    const planning: PlanningEvenement = {
      ...PLANNING,
      postes: [...PLANNING.postes, siege('p5', TIR, midi, ALICE)],
    };
    const alice = buildTableauPersonnes(planning, planningDays(planning.postes), EQUITE, HEURES, {
      animateur: 'a',
      standsRetenus: null,
      recherche: '',
      sansReposSeulement: false,
      toutesColonnes: false,
      tri: NO_SORT,
    }).lignes[0];

    expect(alice.cases[0].seats).toEqual([
      { hours: '09:00–14:00', stand: 'Tir' },
      { hours: '18:00–22:00', stand: 'Dixit' },
    ]);
    // The accessible label still names every window.
    expect(alice.cases[0].heures).toBe('09:00–12:00, 12:00–14:00, 18:00–22:00');
  });

  it('tells rest from unavailable, and a rest day opens nothing', () => {
    const lignes = tableau().lignes;
    const bruno = lignes.find((ligne) => ligne.animateurId === 'b')!;
    const chloe = lignes.find((ligne) => ligne.animateurId === 'c')!;

    expect(bruno.cases[1].statut).toBe('indisponible');
    expect(chloe.cases[0].statut).toBe('repos');
    expect(chloe.cases[0].active).toBe(false);
  });

  it("joins the Équité columns and the payroll's Sunday and night, person by person", () => {
    const { lignes, colonnes } = tableau({ toutesColonnes: true });
    const alice = lignes.find((ligne) => ligne.animateurId === 'a')!;

    expect(alice.synthese['heuresTotal']?.texte).toBe('10');
    expect(alice.synthese['ecartMediane']?.texte).toBe('+3,5');
    expect(alice.synthese['heuresDimanche']?.texte).toBe('3');
    expect(colonnes.map((colonne) => colonne.label)).toContain('Nuit (paie)');
    // Chloé holds no seat: the reports know nothing of her.
    expect(lignes.find((ligne) => ligne.animateurId === 'c')!.synthese['heuresTotal']?.texte).toBe(
      '—',
    );
  });

  // Read on the published plan, the Heures report says other hours than the
  // Équité, which reads the persisted one: every hour column follows the
  // Heures report — the payroll CSV's —, the counts it does not carry stay.
  it('reads every hour column from the Heures report, the plan the hours toggle names', () => {
    const publie: HeuresRapport = {
      heureDebutSoiree: '20:00:00',
      semaines: ['2026-W37'],
      seuilAmplitudeMinutes: 720,
      regleAmplitudeActive: false,
      animateurs: [
        { ...ligneHeures('a', 'Alice X', 4), heuresParSemaine: { '2026-W37': 4 } },
        { ...ligneHeures('b', 'Bruno X', 8), heuresParSemaine: { '2026-W37': 8 } },
      ],
    };
    const { lignes, colonnes, pied } = buildTableauPersonnes(
      PLANNING,
      planningDays(PLANNING.postes),
      EQUITE,
      publie,
      {
        animateur: '',
        standsRetenus: null,
        recherche: '',
        sansReposSeulement: false,
        toutesColonnes: true,
        tri: NO_SORT,
      },
    );
    const alice = lignes.find((ligne) => ligne.animateurId === 'a')!;

    expect(colonnes.map((colonne) => colonne.key)).toContain('2026-W37');
    expect(colonnes.map((colonne) => colonne.key)).not.toContain('2026-W36');
    expect(alice.synthese['heuresTotal']?.texte).toBe('4');
    expect(alice.synthese['2026-W37']?.texte).toBe('4');
    // The median of the published hours, 6: never the Équité's 6,5.
    expect(alice.synthese['ecartMediane']?.texte).toBe('-2');
    expect(pied.synthese['heuresTotal']).toBe('12');
    // The week-end and the seats are counts the Heures report does not carry.
    expect(alice.synthese['heuresWeekEnd']?.texte).toBe('10');
    expect(alice.synthese['postes']?.texte).toBe('1');
  });

  it('hides the columns every line leaves at zero, until asked for', () => {
    const cachees = tableau();
    expect(cachees.vides).toEqual(
      expect.arrayContaining(['heuresJourFerie', 'heuresNuit', 'tauxSouhaits']),
    );
    expect(cachees.colonnes.map((colonne) => colonne.key)).not.toContain('heuresNuit');

    const all = tableau({ toutesColonnes: true });
    expect(all.colonnes.map((colonne) => colonne.key)).toEqual(summaryKeys(HEURES));
  });

  // Empty over the whole plan: a filter narrowing the grid to Bruno, at zero
  // there, must not hide the evening and the Sunday the edition does have.
  it('reads the always-empty columns over the whole plan, not over the lines a filter keeps', () => {
    const bruno = tableau({ animateur: 'b' });
    expect(bruno.lignes.map((ligne) => ligne.animateurId)).toEqual(['b']);
    expect(bruno.vides).not.toContain('heuresSoiree');
    expect(bruno.vides).not.toContain('heuresDimanche');
    expect(bruno.vides).toEqual(tableau().vides);
  });

  it('flags a week past the ceiling of a minor, and one past the ceiling of all', () => {
    const lourde: HeuresRapport = {
      ...HEURES,
      animateurs: [ligneHeures('a', 'Alice X', 50), ligneHeures('b', 'Bruno X', 40)],
    };
    const { lignes } = buildTableauPersonnes(
      PLANNING,
      planningDays(PLANNING.postes),
      EQUITE,
      lourde,
      {
        animateur: '',
        standsRetenus: null,
        recherche: '',
        sansReposSeulement: false,
        toutesColonnes: false,
        tri: NO_SORT,
      },
    );
    const semaine = (id: string) =>
      lignes.find((ligne) => ligne.animateurId === id)!.synthese['2026-W36']!;

    expect(semaine('a').classe).toBe('planning-personne-depassement');
    expect(semaine('a').titre).toContain('plafond légal de 48 h');
    expect(semaine('b').classe).toBe('planning-personne-verifier');
    expect(semaine('b').titre).toContain('applicable à un mineur');
    expect(semaine('c').classe).toBeUndefined();
  });

  it('flags an opening span past 12 h and the days that passed it, and nobody else', () => {
    const { lignes } = tableau({ toutesColonnes: true });
    const of = (id: string) => lignes.find((ligne) => ligne.animateurId === id)!.synthese;

    expect(of('a')['amplitudeMaxHeures']!.texte).toBe('14');
    expect(of('a')['amplitudeMaxHeures']!.classe).toBe('planning-personne-verifier');
    expect(of('a')['joursAmplitudeElevee']!.classe).toBe('planning-personne-verifier');
    expect(of('b')['amplitudeMaxHeures']!.classe).toBeUndefined();
    expect(of('b')['joursAmplitudeElevee']!.classe).toBeUndefined();
  });

  it('adds up the hours of the people shown at the foot, and nothing that is not hours', () => {
    const { pied } = tableau({ toutesColonnes: true });
    expect(pied.synthese['heuresTotal']).toBe('13');
    expect(pied.synthese['2026-W36']).toBe('13');
    expect(pied.synthese['heuresDimanche']).toBe('3');
    expect(pied.synthese['heuresNuit']).toBe('0');
    expect(pied.synthese['ecartMediane']).toBeUndefined();
    expect(pied.synthese['postes']).toBeUndefined();

    expect(tableau({ animateur: 'b' }).pied.synthese['heuresTotal']).toBe('3');
  });

  it('sorts the people the reports know nothing of as the lowest value, and keeps them in order', () => {
    const seuleAlice: HeuresRapport = { ...HEURES, animateurs: [ligneHeures('a', 'Alice X', 10)] };
    const ordre = (tri: SortState): string[] =>
      buildTableauPersonnes(PLANNING, planningDays(PLANNING.postes), EQUITE, seuleAlice, {
        animateur: '',
        standsRetenus: null,
        recherche: '',
        sansReposSeulement: false,
        toutesColonnes: false,
        tri,
      }).lignes.map((ligne) => ligne.animateurId);
    const inconnus = ordre(NO_SORT).filter((id) => id !== 'a');

    expect(ordre({ active: 'heuresTotal', direction: 'asc' })).toEqual([...inconnus, 'a']);
    expect(ordre({ active: 'heuresTotal', direction: 'desc' })).toEqual(['a', ...inconnus]);
  });

  it('sorts on any summary column, both ways, and on the name', () => {
    const ordre = (tri: SortState): string[] =>
      tableau({ tri }).lignes.map((ligne) => ligne.animateurId);

    expect(ordre({ active: 'heuresTotal', direction: 'desc' })).toEqual(['a', 'b', 'c']);
    expect(ordre({ active: 'heuresTotal', direction: 'asc' })).toEqual(['c', 'b', 'a']);
    expect(ordre({ active: 'nom', direction: 'asc' })).toEqual(['a', 'b', 'c']);
  });

  it('keeps the person, the stands and the text the filters name', () => {
    expect(tableau({ animateur: 'b' }).lignes.map((ligne) => ligne.animateurId)).toEqual(['b']);
    expect(
      tableau({ standsRetenus: new Set(['Dixit']) }).lignes.map((ligne) => ligne.animateurId),
    ).toEqual(['a']);
    expect(tableau({ recherche: 'chlo' }).lignes.map((ligne) => ligne.animateurId)).toEqual(['c']);
  });

  it('counts who rests each day, at the foot', () => {
    expect(tableau().pied.cases).toEqual(['1', '1']);
  });
});
