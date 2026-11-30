import { describe, expect, it } from 'vitest';
import {
  touchesDay,
  actionsOfRule,
  compterProblemes,
  construireProblemes,
  causeLinks,
  mostNamed,
  rankedPlaces,
} from './problemes';
import type {
  CauseInfaisabilite,
  ConstraintView,
  ContributionAdHoc,
  FeasibilityReport,
} from './models';

function cause(overrides: Partial<CauseInfaisabilite> = {}): CauseInfaisabilite {
  return {
    type: 'CRENEAU_SOUS_EFFECTIF',
    severite: 'ELEVE',
    message: 'Il manque 2 animateurs.',
    creneauId: '12',
    date: '2026-08-01',
    heureDebut: '12:30',
    heureFin: '15:30',
    standIds: ['tir-a-l-arc'],
    contrainteIds: [],
    demande: 6,
    capacite: 4,
    manque: 2,
    ...overrides,
  };
}

function report(
  causes: CauseInfaisabilite[],
  overrides: Partial<FeasibilityReport> = {},
): FeasibilityReport {
  return {
    feasible: causes.length === 0,
    manqueAnimateurs: causes.reduce((max, current) => Math.max(max, current.manque), 0),
    causes,
    totalCauses: causes.length,
    causesCritiques: 0,
    causesElevees: 0,
    message: 'Planning non réalisable en l’état.',
    ...overrides,
  };
}

function contrainte(overrides: Partial<ConstraintView> = {}): ConstraintView {
  return {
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
    violations: ['Alice : 52 h semaine 2026-W28'],
    postesEvalues: null,
    plancher: null,
    references: [],
    ...overrides,
  };
}

function contribution(overrides: Partial<ContributionAdHoc> = {}): ContributionAdHoc {
  return {
    contrainteId: 'C1',
    type: 'INCOMPATIBILITE',
    raison: 'Formation',
    violations: 1,
    contraintes: ['incompatibiliteAdHoc'],
    ...overrides,
  };
}

describe('construireProblemes', () => {
  it('returns nothing when there is no report and no constraint', () => {
    expect(construireProblemes(null)).toEqual([]);
  });

  it('returns nothing for a feasible report with no matched constraint', () => {
    expect(
      construireProblemes(report([]), [contrainte({ matchCount: 0, violations: [] })]),
    ).toEqual([]);
  });

  it('maps a CRITIQUE cause to BLOQUANT and an ELEVE one to AVERTISSEMENT', () => {
    const problemes = construireProblemes(
      report([cause({ severite: 'CRITIQUE' }), cause({ severite: 'ELEVE' })]),
    );
    expect(problemes.map((probleme) => probleme.niveau)).toEqual(['BLOQUANT', 'AVERTISSEMENT']);
    expect(problemes.every((probleme) => probleme.source === 'FAISABILITE')).toBe(true);
  });

  it('maps constraint levels HARD/MEDIUM/SOFT to BLOQUANT/AVERTISSEMENT/MINEUR', () => {
    const problemes = construireProblemes(null, [
      contrainte({ name: 'soft', niveau: 'SOFT', violations: [] }),
      contrainte({ name: 'medium', niveau: 'MEDIUM', violations: [] }),
      contrainte({ name: 'hard', niveau: 'HARD' }),
    ]);
    expect(problemes.map((probleme) => probleme.titre)).toEqual(['hard', 'medium', 'soft']);
    expect(problemes.map((probleme) => probleme.niveau)).toEqual([
      'BLOQUANT',
      'AVERTISSEMENT',
      'MINEUR',
    ]);
  });

  it('drops constraints without any match', () => {
    const problemes = construireProblemes(null, [
      contrainte({ name: 'satisfaite', matchCount: 0, violations: [] }),
      contrainte({ name: 'jamais analysée', matchCount: null, violations: [] }),
    ]);
    expect(problemes).toEqual([]);
  });

  it('sorts by severity, feasibility causes before constraints inside a tier', () => {
    const problemes = construireProblemes(
      report([cause({ severite: 'CRITIQUE', message: 'critique' })]),
      [
        contrainte({ name: 'soft', niveau: 'SOFT', violations: [] }),
        contrainte({ name: 'hard', niveau: 'HARD' }),
        contrainte({ name: 'medium', niveau: 'MEDIUM', violations: [] }),
      ],
    );
    expect(problemes.map((probleme) => [probleme.niveau, probleme.source])).toEqual([
      ['BLOQUANT', 'FAISABILITE'],
      ['BLOQUANT', 'CONTRAINTE'],
      ['AVERTISSEMENT', 'CONTRAINTE'],
      ['MINEUR', 'CONTRAINTE'],
    ]);
  });

  it('adds a warning for the relay-less breaks, after the constraints of its tier, linking to the breaks screen', () => {
    const pauses = {
      journeesAnalysees: 2,
      pausesDues: 2,
      relaisManquants: 1,
      coupuresRepasDues: 0,
      coupuresRepasManquantes: 0,
      message: '',
      journees: [
        {
          animateurId: 'alice',
          nomComplet: 'Alice Martin',
          mineur: false,
          date: '2026-07-10',
          jour: 3,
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
                  standId: 'JEUX',
                  standNom: 'Village des jeux',
                  relais: [],
                  relaisDisponible: false,
                  simultanee: false,
                },
                {
                  debut: '18:40:00',
                  fin: '19:00:00',
                  heureLimite: '19:00:00',
                  dureeMinutes: 20,
                  standId: 'JEUX',
                  standNom: 'Village des jeux',
                  relais: [{ animateurId: 'b', nomComplet: 'B' }],
                  relaisDisponible: true,
                  simultanee: false,
                },
              ],
            },
          ],
          pausesPlanifiees: [],
          coupuresRepas: [],
        },
      ],
    };

    const problemes = construireProblemes(null, [], { pauses });

    expect(problemes).toHaveLength(1);
    expect(problemes[0].niveau).toBe('AVERTISSEMENT');
    expect(problemes[0].source).toBe('PAUSES');
    expect(problemes[0].details).toEqual([
      '2026-07-10 · Alice Martin · 19:00 – 19:20 · Village des jeux',
    ]);
    expect(problemes[0].liens).toEqual([]);
    expect(construireProblemes(null, [], { pauses: { ...pauses, relaisManquants: 0 } })).toEqual(
      [],
    );
    expect(construireProblemes(null, [])).toEqual([]);
  });

  it('keeps the server ranking of two causes of the same severity', () => {
    const problemes = construireProblemes(
      report([
        cause({ severite: 'ELEVE', message: 'premier' }),
        cause({ severite: 'ELEVE', message: 'second' }),
      ]),
    );
    expect(problemes.map((probleme) => probleme.message)).toEqual(['premier', 'second']);
  });

  it('details a créneau cause with its slot, stands and shortfall', () => {
    const [probleme] = construireProblemes(report([cause({ standIds: ['tir', 'quilles'] })]));
    expect(probleme.details[0]).toContain('12');
    expect(probleme.details[0]).toContain('2026-08-01');
    expect(probleme.details[0]).toContain('12:30');
    expect(probleme.details[1]).toContain('tir, quilles');
    expect(probleme.details[2]).toContain('2');
  });

  it('names the stands of a cause by their name, an unknown id kept as-is', () => {
    const noms = new Map([['S1', 'Tir à l’arc']]);
    const [probleme] = construireProblemes(report([cause({ standIds: ['S1', 'S9'] })]), [], {
      nomsStands: noms,
    });
    expect(probleme.details[1]).toContain('Tir à l’arc, S9');
    const stands = probleme.liens.filter((lien) => lien.route === '/stands');
    expect(stands.map((lien) => [lien.libelle, lien.queryParams?.['edit']])).toEqual([
      ['Voir le stand Tir à l’arc', 'S1'],
      ['Voir le stand S9', 'S9'],
    ]);
  });

  it('opens the créneau a cause names, then each stand up to three', () => {
    const liens = causeLinks(cause({ creneauId: '12', standIds: ['a', 'b', 'c', 'd'] }));
    expect(liens.map((lien) => [lien.route, lien.queryParams?.['edit']])).toEqual([
      ['/calendrier', '12'],
      ['/stands', 'a'],
      ['/stands', 'b'],
      ['/stands', 'c'],
      ['/diagnostic', undefined],
    ]);
  });

  // A window's deficit is in person-days: read as « il manque N animateur(s) »
  // it would announce a headcount the cause never computed.
  it('details a cap on days in a row in person-days, never as missing animateurs', () => {
    const [probleme] = construireProblemes(
      report([
        cause({
          type: 'PLAFOND_JOURS_CONSECUTIFS',
          severite: 'CRITIQUE',
          message: 'Le plafond de 6 jours travaillés d’affilée ne peut pas tenir…',
          creneauId: null,
          date: '2026-02-04',
          heureDebut: null,
          heureFin: null,
          standIds: [],
          demande: 925,
          capacite: 918,
          manque: 7,
        }),
      ]),
      [],
    );
    expect(probleme.titre).toBe("Plafond de jours d'affilée");
    expect(probleme.niveau).toBe('BLOQUANT');
    expect(probleme.details).toEqual([
      'Fenêtre à partir du 2026-02-04 : 925 jours-personnes nécessaires pour 918 possibles.',
    ]);
  });

  // A contradiction between adjustments keeps the adjustments link alone.
  it('offers the adjustments link alone on a contradiction', () => {
    const liens = causeLinks(
      cause({
        type: 'CONTRAINTES_AD_HOC_CONTRADICTOIRES',
        severite: 'CRITIQUE',
        creneauId: null,
        standIds: [],
        contrainteIds: ['C01'],
        demande: 0,
        capacite: 0,
        manque: 0,
      }),
    );
    expect(liens.map((lien) => lien.queryParams?.['onglet'])).toEqual(['ajustements']);
  });

  it('links each match of a HARD rule to the fiches it names, in place of the bare lines', () => {
    const [probleme] = construireProblemes(null, [
      contrainte({
        violations: ['Alice : 52 h'],
        references: [{ texte: 'Alice : 52 h', animateurId: 'alice', standId: null, creneauId: 7 }],
      }),
    ]);
    // The sentence now lives with its links, not a second time among the details.
    expect(probleme.details).toEqual([]);
    expect(probleme.references.map((reference) => reference.texte)).toEqual(['Alice : 52 h']);
    // A person opens their fiche — the one place a name leads to.
    expect(
      probleme.references[0].liens.map((lien) => [lien.route, lien.queryParams?.['edit']]),
    ).toEqual([
      ['/animateurs/alice', undefined],
      ['/calendrier', '7'],
    ]);
  });

  it('falls back on the bare lines when an older analysis carries no reference', () => {
    const [probleme] = construireProblemes(null, [
      contrainte({ violations: ['Alice : 52 h'], references: [] }),
    ]);
    expect(probleme.details).toEqual(['Alice : 52 h']);
    expect(probleme.references).toEqual([]);
  });

  it('lists the violation lines of a HARD constraint, and the match count otherwise', () => {
    const [dur, moyen] = construireProblemes(null, [
      contrainte({ violations: ['Alice : 52 h', 'Bob : 51 h'] }),
      contrainte({ name: 'équité', niveau: 'MEDIUM', matchCount: 7, violations: [] }),
    ]);
    expect(dur.details).toEqual(['Alice : 52 h', 'Bob : 51 h']);
    expect(moyen.details[0]).toContain('7');
  });

  it('titles a contradiction between ad hoc constraints and names them', () => {
    const [probleme] = construireProblemes(
      report([
        cause({
          type: 'CONTRAINTES_AD_HOC_CONTRADICTOIRES',
          severite: 'CRITIQUE',
          message: 'Les contraintes C1 et C2 se contredisent.',
          creneauId: null,
          standIds: [],
          contrainteIds: ['C1', 'C2'],
          demande: 0,
          capacite: 0,
          manque: 0,
        }),
      ]),
    );

    expect(probleme.niveau).toBe('BLOQUANT');
    expect(probleme.titre).not.toContain('sous-effectif');
    expect(probleme.details.join(' ')).toContain('C1, C2');
    expect(probleme.liens.map((lien) => lien.route)).toEqual(['/regles']);
  });

  it('attributes an ad hoc rule violations to the exceptions that caused them', () => {
    const [probleme] = construireProblemes(
      null,
      [contrainte({ name: 'incompatibiliteAdHoc', violations: ['P1'] })],
      {
        contraintesAdHocEnCause: [
          contribution({ contrainteId: 'C1', violations: 3 }),
          contribution({ contrainteId: 'C2', violations: 1 }),
        ],
      },
    );

    expect(probleme.details[0]).toContain('C1 (3)');
    expect(probleme.details[0]).toContain('C2 (1)');
    // The per-match lines stay: the attribution is prepended, not a replacement.
    expect(probleme.details).toContain('P1');
    expect(probleme.liens.map((lien) => lien.route)).toEqual(['/regles', '/regles']);
  });

  it('leaves a rule no ad hoc exception contributed to untouched', () => {
    const [probleme] = construireProblemes(null, [contrainte({ name: 'dureeHebdomadaireMax' })], {
      contraintesAdHocEnCause: [
        contribution({ contrainteId: 'C1', contraintes: ['incompatibiliteAdHoc'] }),
      ],
    });

    expect(probleme.details).toEqual(['Alice : 52 h semaine 2026-W28']);
    expect(probleme.liens.map((lien) => lien.route)).toEqual(['/regles']);
  });

  // « Voir la règle » opens the rule's own line on « Règles du planning » —
  // never the top of a page of every rule. The page picks the tab of its level
  // from the rule itself: the link names the rule and nothing it could contradict.
  it('opens the rule on its line of the rules screen, the page choosing its tab', () => {
    const [dur, moyen] = construireProblemes(null, [
      contrainte({ name: 'dureeHebdomadaireMax' }),
      contrainte({ name: 'equilibrerCharge', niveau: 'MEDIUM', violations: [] }),
    ]);

    expect(dur.liens[0]).toMatchObject({
      route: '/regles',
      queryParams: { regle: 'dureeHebdomadaireMax' },
    });
    expect(moyen.liens[0].queryParams).toEqual({ regle: 'equilibrerCharge' });
    expect(moyen.regle).toBe('equilibrerCharge');
  });

  // « Où » and « Qui »: the places the rule bites hardest, each opening the
  // Journée on that stand and that timeslot, and the people it names most,
  // each opening their fiche.
  it('says where a rule bites and on whom, from its hotspots and the pivot', () => {
    const [probleme] = construireProblemes(
      null,
      [
        contrainte({
          name: 'standComplexeAvecReferent',
          niveau: 'MEDIUM',
          violations: [],
          hotspots: [
            { standId: 'S7', date: '2026-07-10', creneauId: 12, ecarts: 3 },
            { standId: 'S33', date: '2026-07-13', creneauId: 40, ecarts: 1 },
          ],
        }),
      ],
      {
        nomsStands: new Map([
          ['S7', 'Stand 07'],
          ['S33', 'Stand 33'],
        ]),
        nomsAnimateurs: new Map([
          ['a1', 'Hugo T.'],
          ['a2', 'Lina F.'],
          ['a3', 'Zoé A.'],
          ['a4', 'Marc L.'],
        ]),
        lieux: {
          pivot: [
            { contrainte: 'standComplexeAvecReferent', axe: 'ANIMATEUR', cle: 'a2', ecarts: 1 },
            { contrainte: 'standComplexeAvecReferent', axe: 'ANIMATEUR', cle: 'a1', ecarts: 4 },
            { contrainte: 'standComplexeAvecReferent', axe: 'ANIMATEUR', cle: 'a3', ecarts: 1 },
            { contrainte: 'standComplexeAvecReferent', axe: 'ANIMATEUR', cle: 'a4', ecarts: 1 },
            { contrainte: 'autreRegle', axe: 'ANIMATEUR', cle: 'a9', ecarts: 9 },
          ],
          creneaux: new Map([
            [12, { date: '2026-07-10', heureDebut: '18:00:00', heureFin: '22:00:00' }],
          ]),
        },
      },
    );

    expect(probleme.ou).toEqual([
      {
        route: '/journee',
        queryParams: { creneau: '12', stand: 'S7' },
        libelle: 'Stand 07 · 2026-07-10 · 18:00–22:00',
      },
      {
        route: '/journee',
        queryParams: { creneau: '40', stand: 'S33' },
        libelle: 'Stand 33 · 2026-07-13',
      },
    ]);
    expect(probleme.qui.map((personne) => [personne.route, personne.libelle])).toEqual([
      ['/animateurs/a1', 'Hugo T.'],
      ['/animateurs/a2', 'Lina F.'],
      ['/animateurs/a3', 'Zoé A.'],
    ]);
    expect(probleme.quiRestants).toBe(1);
  });

  it('falls back on the most breached stands when the rule has no hotspot', () => {
    const [probleme] = construireProblemes(
      null,
      [contrainte({ name: 'equilibrerCharge', niveau: 'MEDIUM', violations: [] })],
      {
        lieux: { pivot: [{ contrainte: 'equilibrerCharge', axe: 'STAND', cle: 'S1', ecarts: 2 }] },
      },
    );

    expect(probleme.ou).toEqual([
      { route: '/journee', queryParams: { stand: 'S1' }, libelle: 'S1' },
    ]);
  });

  it('gives every problem a distinct track key', () => {
    const problemes = construireProblemes(report([cause(), cause()]), [contrainte()]);
    expect(new Set(problemes.map((probleme) => probleme.id)).size).toBe(problemes.length);
  });
});

describe('compterProblemes', () => {
  it('counts zero on an empty list', () => {
    expect(compterProblemes([])).toEqual({ bloquants: 0, avertissements: 0, mineurs: 0, total: 0 });
  });

  it('breaks the total down by severity', () => {
    const problemes = construireProblemes(
      report([cause({ severite: 'CRITIQUE' }), cause({ severite: 'ELEVE' })]),
      [contrainte(), contrainte({ name: 'confort', niveau: 'SOFT', violations: [] })],
    );
    expect(compterProblemes(problemes)).toEqual({
      bloquants: 2,
      avertissements: 1,
      mineurs: 1,
      total: 4,
    });
  });
});

describe('actionsOfRule', () => {
  const banc = {
    code: 'VOIR_BANC',
    libelle: 'Qui peut tenir ce siège ?',
    explication: 'La remédiation de la règle.',
    route: '/diagnostic',
    parametres: { onglet: 'banc' },
  };
  const poids = {
    code: 'BAISSER_POIDS',
    libelle: "Baisser l'importance",
    explication: 'En dernier recours.',
    route: '/regles',
    parametres: { onglet: 'qualite', regle: 'standComplexeAvecReferent' },
  };

  // The one gesture the Diagnostic makes in place: the bench of a seat of the
  // timeslot, of its stand when the rule names one.
  it('marks the bench on a timeslot as asked in place, on its stand', () => {
    const [action] = actionsOfRule(
      contrainte({
        actions: [{ ...banc, route: '/journee', parametres: { creneau: '12', stand: 'S1' } }],
      }),
      [],
    );

    expect(action.seat).toEqual({ creneauId: 12, standId: 'S1', animateurId: null });
  });

  // A breach on one person's seat: the question is who takes it over, so the
  // target names the holder and the seat resolved is theirs, not a free one.
  it('carries the holder of the seat the bench is asked about', () => {
    const [action] = actionsOfRule(
      contrainte({
        actions: [
          {
            ...banc,
            libelle: 'Qui peut remplacer ?',
            route: '/journee',
            parametres: { creneau: '12', stand: 'S1', animateur: 'a7' },
          },
        ],
      }),
      [],
    );

    expect(action.seat).toEqual({ creneauId: 12, standId: 'S1', animateurId: 'a7' });
    expect(action.queryParams).toEqual({ creneau: '12', stand: 'S1', animateur: 'a7' });
  });

  it('leaves the bench a navigation when it names no timeslot', () => {
    const [action] = actionsOfRule(contrainte({ actions: [banc] }), []);

    expect(action.seat).toBeUndefined();
  });

  it('keeps the lowering of the weight last, after the exceptions added here', () => {
    const actions = actionsOfRule(
      contrainte({ niveau: 'MEDIUM', poids: 5, actions: [banc, poids] }),
      [contribution({ contrainteId: 'C1' })],
    );

    expect(actions.map((action) => action.code)).toEqual([
      'VOIR_BANC',
      'REVOIR_AJUSTEMENTS',
      'BAISSER_POIDS',
    ]);
  });

  // A button that can lower nothing lies: at the lowest weight it goes.
  it('hides the lowering of the weight once the weight is at its floor', () => {
    const actions = actionsOfRule(
      contrainte({ niveau: 'MEDIUM', poids: 1, actions: [banc, poids] }),
      [],
    );

    expect(actions.map((action) => action.code)).toEqual(['VOIR_BANC']);
  });

  it("keeps the server's positioning on the rule's first breach as sent", () => {
    const reparation = {
      code: 'PROPOSER_REPARATION',
      libelle: 'Proposer une réparation',
      explication: 'Sur la Journée…',
      route: '/journee',
      parametres: { date: '2026-07-12', stand: 'S1' },
    };
    const actions = actionsOfRule(
      contrainte({
        actions: [{ ...banc, parametres: { onglet: 'banc', creneau: '12' } }, reparation],
        references: [{ texte: 'avec créneau', animateurId: null, standId: 'S1', creneauId: 12 }],
      }),
      [],
    );

    expect(actions[0].queryParams).toEqual({ onglet: 'banc', creneau: '12' });
    expect(actions[0].explication).toBe('La remédiation de la règle.');
    expect(actions[1]).toMatchObject({
      route: '/journee',
      queryParams: { date: '2026-07-12', stand: 'S1' },
    });
  });

  it('leaves an aggregate rule bare, and adds the review of the exceptions it failed on', () => {
    const actions = actionsOfRule(contrainte({ actions: [banc], references: [] }), [
      contribution({ contrainteId: 'C1' }),
      contribution({ contrainteId: 'C2' }),
    ]);

    expect(actions[0].queryParams).toEqual({ onglet: 'banc' });
    expect(actions.at(-1)).toMatchObject({
      code: 'REVOIR_AJUSTEMENTS',
      route: '/regles',
      queryParams: { onglet: 'ajustements', ids: 'C1,C2' },
    });
  });
});

describe('construireProblemes — tight walks', () => {
  it('adds one warning when the walks list is not empty, linking to the rail of each day', () => {
    const nomsStands = new Map([
      ['S1', 'Accueil'],
      ['S2', 'Buvette'],
    ]);
    const nomsAnimateurs = new Map([['a1', 'Ines Martin']]);
    const problemes = construireProblemes(null, [], {
      nomsStands,
      nomsAnimateurs,
      walks: {
        walkingSpeedKmH: 4,
        detourFactor: 1.3,
        toleranceMinutes: 5,
        geolocated: true,
        walks: [
          {
            animateurId: 'a1',
            date: '2026-08-01',
            fromStandId: 'S1',
            toStandId: 'S2',
            end: '14:00:00',
            start: '14:10:00',
            distanceMetres: 1000,
            walkMinutes: 20,
            gapMinutes: 10,
            missingMinutes: 5,
            walkOnBreak: false,
          },
        ],
      },
    });

    expect(problemes).toHaveLength(1);
    expect(problemes[0].niveau).toBe('AVERTISSEMENT');
    expect(problemes[0].source).toBe('TRAJETS');
    expect(problemes[0].details).toEqual([
      '2026-08-01 · Ines Martin · Accueil → Buvette · 14:00 → 14:10 : 20 min à pied, 10 min de battement',
    ]);
    expect(problemes[0].liens).toEqual([
      {
        route: '/journee',
        queryParams: { vue: 'jour', mode: 'rail', date: '2026-08-01' },
        libelle: 'Voir le rail du 2026-08-01',
      },
    ]);
  });

  // Three walks into the same seat are one place of « Où », ranked first;
  // the walker named most comes first in « Qui ».
  it('says each place and each walker once, the most named first', () => {
    const walk = (animateurId: string, toStandId: string, toCreneauId: number) => ({
      animateurId,
      date: '2026-08-01',
      fromStandId: 'S1',
      toStandId,
      toCreneauId,
      end: '14:00:00',
      start: '14:10:00',
      distanceMetres: 1000,
      walkMinutes: 20,
      gapMinutes: 10,
      missingMinutes: 5,
      walkOnBreak: false,
    });
    const [probleme] = construireProblemes(null, [], {
      walks: {
        walkingSpeedKmH: 4,
        detourFactor: 1.3,
        toleranceMinutes: 5,
        geolocated: true,
        walks: [walk('a1', 'S2', 7), walk('a2', 'S3', 9), walk('a2', 'S3', 9), walk('a3', 'S3', 9)],
      },
    });

    expect(probleme.ou.map((lieu) => lieu.queryParams)).toEqual([
      { creneau: '9', stand: 'S3' },
      { creneau: '7', stand: 'S2' },
    ]);
    expect(probleme.qui.map((personne) => personne.route)).toEqual([
      '/animateurs/a2',
      '/animateurs/a1',
      '/animateurs/a3',
    ]);
  });

  it('adds nothing when no walk is tight', () => {
    expect(
      construireProblemes(null, [], {
        walks: {
          walkingSpeedKmH: 4,
          detourFactor: 1.3,
          toleranceMinutes: 5,
          geolocated: false,
          walks: [],
        },
      }),
    ).toEqual([]);
  });
});

describe('construireProblemes — covoiturages', () => {
  it('lists the misaligned days group by group, linking to the adjustments and the rail', () => {
    const nomsAnimateurs = new Map([
      ['a1', 'Ines Martin'],
      ['a2', 'Oscar Petit'],
    ]);
    const problemes = construireProblemes(null, [], {
      nomsAnimateurs,
      groupedArrivals: {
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
              {
                date: '2026-08-02',
                aligned: true,
                working: ['a1', 'a2'],
                absent: [],
                arrivalSpreadMinutes: 10,
                departureSpreadMinutes: 0,
                hours: [],
              },
            ],
          },
        ],
      },
    });

    expect(problemes).toHaveLength(1);
    expect(problemes[0].source).toBe('COVOITURAGE');
    expect(problemes[0].details).toEqual([
      'Ines Martin, Oscar Petit · 2026-08-01 — sans Oscar Petit',
    ]);
    expect(problemes[0].liens.map((lien) => lien.queryParams)).toEqual([
      { onglet: 'ajustements', ids: 'G1' },
      { vue: 'jour', mode: 'rail', date: '2026-08-01' },
    ]);
  });
});

describe('rankedPlaces', () => {
  it('counts each place once, most named first, then by day, stand and timeslot', () => {
    expect(
      rankedPlaces([
        { standId: 'S2', date: '2026-08-02', creneauId: 5, ecarts: 0 },
        { standId: 'S1', date: '2026-08-01', creneauId: 3, ecarts: 0 },
        { standId: 'S2', date: '2026-08-02', creneauId: 5, ecarts: 0 },
        { standId: null, date: '2026-08-01', creneauId: null, ecarts: 0 },
        { standId: 'S9', date: '2026-08-03', creneauId: 8, ecarts: 0 },
      ]),
    ).toEqual([
      { standId: 'S2', date: '2026-08-02', creneauId: 5, ecarts: 2 },
      { standId: 'S1', date: '2026-08-01', creneauId: 3, ecarts: 1 },
      { standId: null, date: '2026-08-01', creneauId: null, ecarts: 1 },
    ]);
  });
});

describe('mostNamed', () => {
  it('lists each person once, the most named first, a tie in order of first mention', () => {
    expect(mostNamed(['a3', 'a1', 'a2', 'a1', 'a2', 'a2'])).toEqual(['a2', 'a1', 'a3']);
  });
});

describe('touchesDay', () => {
  const lien = (queryParams: Record<string, string>) => ({
    route: '/journee',
    libelle: '',
    queryParams,
  });

  it('reads the day of a place by its date, or by the date of its timeslot', () => {
    const probleme = {
      ou: [lien({ creneau: '7' })],
      liens: [lien({ date: '2026-07-12' })],
      references: [],
    };
    const dates = (id: number) => (id === 7 ? '2026-07-11' : null);

    expect(touchesDay(probleme, '2026-07-11', dates)).toBe(true);
    expect(touchesDay(probleme, '2026-07-12', dates)).toBe(true);
    expect(touchesDay(probleme, '2026-07-13', dates)).toBe(false);
    expect(
      touchesDay(
        { ou: [], liens: [], references: [{ texte: '', liens: [lien({ date: '2026-07-13' })] }] },
        '2026-07-13',
        dates,
      ),
    ).toBe(true);
  });
});
