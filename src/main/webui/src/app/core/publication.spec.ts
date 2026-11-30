import { describe, expect, it } from 'vitest';
import {
  libelleDernierePublication,
  libellePublier,
  plannedSentence,
  raisonIndisponible,
  resumePublication,
} from './publication';
import type { ApercuPublication, PlannedPublicationState } from './models';

function apercu(patch: Partial<ApercuPublication> = {}): ApercuPublication {
  return {
    jamaisPublie: false,
    planVide: false,
    solveEnCours: false,
    dernierePublicationLe: '2026-08-25T12:30:00Z',
    nombreConcernes: 0,
    journeesNonValidees: 0,
    destinataires: [],
    envoisEnEchec: 0,
    siegesVides: 0,
    ecartsObligatoires: 0,
    contactAbsent: false,
    ...patch,
  };
}

describe('libellePublier', () => {
  it('porte le décompte des personnes concernées', () => {
    expect(libellePublier(apercu({ nombreConcernes: 3 }))).toContain('3');
  });

  it('accorde au singulier', () => {
    expect(libellePublier(apercu({ nombreConcernes: 1 }))).toContain('1 personne concernée');
  });

  it('dit que tout le monde est à jour plutôt que de proposer un clic refusé', () => {
    expect(libellePublier(apercu({ nombreConcernes: 0 }))).toBe('Tout le monde est à jour');
  });

  it("ne suppose rien quand l'aperçu n'a pas pu être lu", () => {
    expect(libellePublier(null)).toBe('Tout le monde est à jour');
  });
});

describe('raisonIndisponible', () => {
  it('explique le refus pendant un calcul', () => {
    expect(raisonIndisponible(apercu({ solveEnCours: true, nombreConcernes: 4 }))).toContain(
      'calcul est en cours',
    );
  });

  it('explique un planning absent', () => {
    expect(raisonIndisponible(apercu({ planVide: true }))).toContain('Aucun planning');
  });

  it('se tait quand la publication est possible', () => {
    expect(raisonIndisponible(apercu({ nombreConcernes: 2 }))).toBe('');
  });

  it("donne la priorité au solve : c'est lui qui va tout réécrire", () => {
    expect(raisonIndisponible(apercu({ solveEnCours: true, planVide: true }))).toContain(
      'calcul est en cours',
    );
  });
});

describe('libelleDernierePublication', () => {
  it('date la dernière publication', () => {
    const libelle = libelleDernierePublication(apercu(), 'fr-FR');
    expect(libelle).toContain('Dernière publication le');
    expect(libelle).toContain('2026');
  });

  it("dit « jamais » plutôt que d'afficher une date vide", () => {
    expect(libelleDernierePublication(apercu({ dernierePublicationLe: null }), 'fr-FR')).toBe(
      'Jamais publié',
    );
    expect(libelleDernierePublication(null, 'fr-FR')).toBe('Jamais publié');
  });
});

describe('resumePublication', () => {
  it('résume un envoi sans incident en une ligne', () => {
    const resume = resumePublication({
      snapshotId: 7,
      publieLe: '2026-08-25T12:30:00Z',
      envoyes: 3,
      sansEmail: [],
      echecs: [],
      differes: [],
      envoiLance: false,
    });

    expect(resume.titre).toContain('3');
    expect(resume.details).toBeUndefined();
  });

  it("dit que l'envoi est lancé quand l'instance limite la cadence des mails", () => {
    const resume = resumePublication({
      snapshotId: 7,
      publieLe: '2026-08-25T12:30:00Z',
      envoyes: 0,
      sansEmail: [],
      echecs: [],
      differes: [],
      envoiLance: true,
    });

    expect(resume.titre).toContain('Envoi lancé');
    expect(resume.titre).toContain('Diffuser › Envoyer');
    expect(resume.titre).not.toContain('0 personne');
  });

  it("nomme les manqués, parce que l'admin agit sur des noms", () => {
    const resume = resumePublication({
      snapshotId: 7,
      publieLe: '2026-08-25T12:30:00Z',
      envoyes: 1,
      sansEmail: ['Bruno Petit'],
      echecs: ['Chloé Durand'],
      differes: [],
      envoiLance: false,
    });

    expect(resume.details).toContain('Bruno Petit');
    expect(resume.details).toContain('Chloé Durand');
  });

  /**
   * Deferring somebody is a decision the admin has just taken, and what they
   * need back is that nothing was lost by taking it (issue #503).
   */
  it('nomme les personnes non prévenues et dit qu’elles reviendront', () => {
    const resume = resumePublication({
      snapshotId: 7,
      publieLe: '2026-08-25T12:30:00Z',
      envoyes: 2,
      sansEmail: [],
      echecs: [],
      differes: ['Bruno Petit'],
      envoiLance: false,
    });

    expect(resume.details).toContain('Bruno Petit');
    expect(resume.details).toContain('prochaine publication');
  });

  describe('plannedSentence', () => {
    const base = {
      id: 1,
      snapshotId: 2,
      envoyerLe: '2026-12-02T08:00:00Z',
      cibles: null,
      envoyes: null,
      echecs: null,
      etatLe: '2026-12-01T20:00:00Z',
    };

    it("lit l'heure dans le fuseau de l'instance, pas dans celui du navigateur", () => {
      const phrase = plannedSentence(
        { planifiee: { ...base, etat: 'EN_ATTENTE' }, fuseau: 'Asia/Tokyo' },
        'fr',
      );

      // 08:00 UTC is 17:00 in Tokyo.
      expect(phrase).toContain('17:00');
      expect(phrase).toContain('Asia/Tokyo');
    });

    it('distingue un envoi manqué, annulé faute d’édition active et sans objet', () => {
      const dit = (etat: PlannedPublicationState): string =>
        plannedSentence({ planifiee: { ...base, etat }, fuseau: 'Europe/Paris' }, 'fr');

      expect(dit('MANQUEE')).toContain('manqué');
      expect(dit('EDITION_INACTIVE')).toContain("l'édition n'était plus active");
      expect(dit('SANS_OBJET')).toContain('sans objet');
      expect(dit('ANNULEE')).toContain('annulé');
    });

    it('ne dit rien tant que rien n’a jamais été planifié', () => {
      expect(plannedSentence({ planifiee: null, fuseau: 'Europe/Paris' }, 'fr')).toBe('');
      expect(plannedSentence(null, 'fr')).toBe('');
    });
  });
});
