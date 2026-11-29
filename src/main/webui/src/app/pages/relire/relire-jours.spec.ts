import { describe, expect, it } from 'vitest';
import {
  Animateur,
  DayStateView,
  JourneeAnimateurPauses,
  PosteAffectation,
  RapportPauses,
  Stand,
} from '../../core/models';
import { libelleJourLong, lignesJours } from './relire-jours';

const STAND: Stand = {
  id: 's1',
  nom: 'Contes 6',
  typologiesProposees: [],
  effectifMin: 1,
  effectifMax: 1,
  reserveMajeurs: false,
  premium: false,
  niveauEffort: 'NORMAL',
  emplacement: null,
  indisponibilites: [],
  ouvertures: [],
  horaires: [],
};

function animateur(id: string): Animateur {
  return {
    id,
    prenom: id,
    nom: '',
    dateNaissance: '1990-01-01',
    manager: false,
    competences: {},
    souhaits: [],
    joursIndisponibles: [],
  };
}

function poste(id: string, jour: number, date: string, titulaire: string | null): PosteAffectation {
  return {
    id,
    stand: STAND,
    creneau: { id: jour, jour, date, heureDebut: '10:00:00', heureFin: '12:00:00' },
    animateur: titulaire ? animateur(titulaire) : null,
  };
}

const postes = [
  poste('p1', 1, '2027-08-09', 'a1'),
  poste('p2', 1, '2027-08-09', 'a2'),
  poste('p3', 2, '2027-08-10', 'a1'),
  poste('p4', 2, '2027-08-10', null),
];

function pauses(journees: JourneeAnimateurPauses[]): RapportPauses {
  return {
    journeesAnalysees: journees.length,
    pausesDues: 1,
    relaisManquants: 1,
    coupuresRepasDues: 0,
    coupuresRepasManquantes: 0,
    journees,
    message: '',
  };
}

describe('lignesJours', () => {
  it('lists the days in order, « à relire » until a reading says otherwise', () => {
    const etats: DayStateView[] = [{ jour: '2027-08-09', etat: 'FIGEE' }];

    const lignes = lignesJours(postes, null, etats);

    expect(lignes.map((ligne) => [ligne.jour.key, ligne.etat])).toEqual([
      ['2027-08-09', 'FIGEE'],
      ['2027-08-10', 'A_RELIRE'],
    ]);
  });

  it('says what is wrong with a day: its empty seats', () => {
    const lignes = lignesJours(postes, null, []);

    expect(lignes[0].anomalies).toEqual([]);
    expect(lignes[1].anomalies.map((anomalie) => anomalie.id)).toEqual(['vides']);
    expect(lignes[1].synthese.vides).toBe(1);
  });

  it('says the breaks nobody relieves, from the breaks report', () => {
    const rapport = pauses([
      {
        jour: 1,
        date: '2027-08-09',
        animateurId: 'a1',
        nomComplet: 'a1',
        mineur: false,
        sequences: [
          {
            debut: '10:00:00',
            fin: '12:00:00',
            minutes: 120,
            pausesDues: [
              {
                debut: '11:00:00',
                fin: '11:20:00',
                heureLimite: '11:00:00',
                dureeMinutes: 20,
                standId: 's1',
                standNom: 'Contes 6',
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
    ]);

    const lignes = lignesJours(postes, rapport, []);

    expect(lignes[0].anomalies.map((anomalie) => anomalie.id)).toEqual(['pauses']);
  });
});

describe('libelleJourLong', () => {
  it('names a dated day by its date, and an undated one by its number', () => {
    const [jour] = lignesJours(postes, null, []).map((ligne) => ligne.jour);

    expect(libelleJourLong(jour)).toMatch(/9/);
    expect(libelleJourLong({ ...jour, date: null, title: 'Jour 1' })).toBe('Jour 1');
  });
});
