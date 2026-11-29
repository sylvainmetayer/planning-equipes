import { describe, expect, it } from 'vitest';
import {
  buildATraiter,
  buildEtapes,
  compterATraiter,
  etapeEnCours,
  EtapeId,
  StatutEtape,
} from './fil-edition';
import { EtatEdition, EtatJour } from './models';
import { etatEdition } from './testing/etat-edition';

const etat = etatEdition;

/** The day under way, as the server counts it. */
const jour = (numero: number): EtatJour => ({
  date: '2027-08-09',
  numero,
  standsOuverts: 20,
  placesVides: 0,
  absents: 0,
  echangesAArbitrer: 0,
});

const statuts = (e: EtatEdition): Record<EtapeId, StatutEtape> =>
  Object.fromEntries(buildEtapes(e).map((etape) => [etape.id, etape.statut])) as Record<
    EtapeId,
    StatutEtape
  >;

describe('buildEtapes', () => {
  it('reads a plan under review: the first two steps are complete, the third is under way', () => {
    expect(statuts(etat())).toEqual({
      preparer: 'complete',
      calculer: 'complete',
      relire: 'encours',
      diffuser: 'ferme',
      jourj: 'ferme',
      bilan: 'ferme',
    });
  });

  it('says how many days are read, out of how many', () => {
    const relire = buildEtapes(etat()).find((etape) => etape.id === 'relire');

    expect(relire?.detail).toBe('3 journée(s) relue(s) sur 14');
  });

  it('leaves Calculer closed, with its reason, until stands, timeslots and staff are there', () => {
    const vide = etat({
      referentiels: { stands: 0, animateurs: 40, creneaux: 30, typologiesOrphelines: 0 },
      resolution: { resolue: false, faisable: null, dataStale: false, solveEnCours: false },
    });
    const calculer = buildEtapes(vide).find((etape) => etape.id === 'calculer');

    expect(calculer?.statut).toBe('ferme');
    expect(calculer?.detail).toContain('stands');
    expect(statuts(vide).preparer).toBe('encours');
  });

  it('keeps Calculer in progress while a solve runs, and when the data moved since', () => {
    const enCours = etat({
      resolution: { resolue: true, faisable: true, dataStale: false, solveEnCours: true },
    });
    const perime = etat({
      resolution: { resolue: true, faisable: true, dataStale: true, solveEnCours: false },
    });

    expect(statuts(enCours).calculer).toBe('encours');
    expect(statuts(perime).calculer).toBe('encours');
  });

  it('counts a plan that breaks a hard rule as not computed', () => {
    const infaisable = etat({
      resolution: { resolue: true, faisable: false, dataStale: false, solveEnCours: false },
    });

    expect(statuts(infaisable).calculer).toBe('encours');
  });

  it('opens Diffuser when every day is read, and completes it once published with nobody left to tell', () => {
    const lues = etat({ relecture: { journees: 14, journeesValidees: 14 } });
    const publiee = etat({
      relecture: { journees: 14, journeesValidees: 14 },
      publication: { jamaisPublie: false, personnesAPrevenir: 0, envoisEnEchec: 0 },
    });
    const aPrevenir = etat({
      relecture: { journees: 14, journeesValidees: 14 },
      publication: { jamaisPublie: false, personnesAPrevenir: 4, envoisEnEchec: 0 },
    });

    expect(statuts(lues)).toMatchObject({ relire: 'complete', diffuser: 'encours' });
    expect(statuts(publiee).diffuser).toBe('complete');
    expect(statuts(aPrevenir).diffuser).toBe('encours');
  });

  // The mock-up showed a published edition with Diffuser « pas encore ouvert »: not here.
  it('does not close Diffuser on a published edition whose days are not all read', () => {
    const publiee = etat({
      publication: { jamaisPublie: false, personnesAPrevenir: 0, envoisEnEchec: 0 },
    });

    expect(statuts(publiee).diffuser).toBe('complete');
  });

  it('opens Jour J while the event runs and Bilan once it is over', () => {
    const pendant = etat({
      evenement: {
        phase: 'EVENEMENT',
        premierJour: '2027-08-09',
        termine: false,
        jour: jour(5),
      },
    });
    const apres = etat({
      evenement: { phase: 'APRES', premierJour: '2027-08-09', termine: true, jour: null },
    });

    expect(statuts(pendant)).toMatchObject({ jourj: 'encours', bilan: 'ferme' });
    expect(buildEtapes(pendant).find((etape) => etape.id === 'jourj')?.detail).toBe('J5 en cours');
    expect(statuts(apres)).toMatchObject({ jourj: 'complete', bilan: 'encours' });
  });
});

describe('etapeEnCours', () => {
  it('opens on the first step not complete', () => {
    expect(etapeEnCours(buildEtapes(etat()))).toBe('relire');
    expect(
      etapeEnCours(
        buildEtapes(
          etat({
            resolution: { resolue: false, faisable: null, dataStale: false, solveEnCours: false },
          }),
        ),
      ),
    ).toBe('calculer');
  });

  it('opens on the day under way during the event, whatever is left before it', () => {
    const pendant = etat({
      evenement: {
        phase: 'EVENEMENT',
        premierJour: '2027-08-09',
        termine: false,
        jour: jour(2),
      },
    });

    expect(etapeEnCours(buildEtapes(pendant))).toBe('jourj');
  });

  it('opens on the assessment once the event is over', () => {
    const apres = etat({
      evenement: { phase: 'APRES', premierJour: '2027-08-09', termine: true, jour: null },
    });

    expect(etapeEnCours(buildEtapes(apres))).toBe('bilan');
  });

  it('stays on Diffuser when everything is complete', () => {
    const tout = etat({
      relecture: { journees: 14, journeesValidees: 14 },
      publication: { jamaisPublie: false, personnesAPrevenir: 0, envoisEnEchec: 0 },
    });

    expect(etapeEnCours(buildEtapes(tout))).toBe('diffuser');
  });
});

describe('buildATraiter', () => {
  it('puts what blocks the next step first, each line leading to the screen that settles it', () => {
    const lignes = buildATraiter(
      etat({
        problemes: { bloquants: 2, avertissements: 1 },
      }),
    );

    expect(lignes.map((ligne) => [ligne.id, ligne.gravite])).toEqual([
      ['problemes', 'bloque'],
      ['journees', 'bloque'],
      ['avertissements', 'attention'],
    ]);
    expect(lignes[0]).toMatchObject({ route: '/diagnostic', queryParams: { onglet: 'problemes' } });
    expect(lignes[1]).toMatchObject({ route: '/relire' });
  });

  it('asks for the plan before anything is read', () => {
    const lignes = buildATraiter(
      etat({
        resolution: { resolue: false, faisable: null, dataStale: false, solveEnCours: false },
      }),
    );

    expect(lignes.map((ligne) => ligne.id)).toEqual(['calcul']);
    expect(lignes[0].route).toBe('/journee');
  });

  it('asks for the three referentials one by one on an empty edition', () => {
    const lignes = buildATraiter(
      etat({
        referentiels: { stands: 0, animateurs: 0, creneaux: 0, typologiesOrphelines: 0 },
        resolution: { resolue: false, faisable: null, dataStale: false, solveEnCours: false },
      }),
    );

    expect(lignes.map((ligne) => ligne.route)).toEqual(['/stands', '/calendrier', '/animateurs']);
  });

  it('counts the decisions, not the notes', () => {
    const lignes = buildATraiter(
      etat({
        confirmations: { silencieux: 3 },
        relecture: { journees: 14, journeesValidees: 14 },
        publication: { jamaisPublie: false, personnesAPrevenir: 0, envoisEnEchec: 0 },
      }),
    );

    expect(lignes.map((ligne) => ligne.gravite)).toEqual(['info']);
    expect(compterATraiter(lignes)).toBe(0);
  });

  it('says nothing about the publication before the days are read', () => {
    const lignes = buildATraiter(etat());

    expect(lignes.some((ligne) => ligne.etape === 'diffuser')).toBe(false);
  });
});
