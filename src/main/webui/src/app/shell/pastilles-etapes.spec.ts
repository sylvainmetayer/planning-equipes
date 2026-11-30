// The menu's step marks read the home checklist's own states: one test per
// entry, each against the block of `EtatEdition` the checklist reads too.

import { describe, expect, it } from 'vitest';
import { etatEditionVide } from '../core/testing/etat-edition';
import { iconePastille, pastillesEtapes } from './pastilles-etapes';

describe('pastillesEtapes', () => {
  it('marks five entries, all to do on an empty edition', () => {
    const marques = pastillesEtapes(etatEditionVide());

    expect(Object.keys(marques)).toEqual([
      'preparer',
      'planning',
      'diagnostic',
      'diffuser',
      'aujourdhui',
    ]);
    expect(Object.values(marques).map((marque) => marque.etat)).toEqual(Array(5).fill('a-faire'));
    expect(marques['planning'].description).toBe('à faire');
  });

  it('marks Préparer done once stands, timeslots and animateurs exist', () => {
    const etat = etatEditionVide({
      referentiels: {
        stands: 3,
        animateurs: 12,
        creneaux: 8,
        typologiesOrphelines: 0,
        statut: 'FAIT',
      },
    });
    expect(pastillesEtapes(etat)['preparer'].etat).toBe('fait');
  });

  it('counts the days read on Planning once there is a plan, in its name too', () => {
    const resolue = { ...etatEditionVide().resolution, resolue: true };
    const inProgress = pastillesEtapes(
      etatEditionVide({
        resolution: resolue,
        relecture: { journees: 14, journeesValidees: 3, statut: 'INFO' },
      }),
    )['planning'];
    expect(inProgress).toEqual({
      etat: 'en-cours',
      texte: '3/14 relues',
      description: 'en cours, 3 journée(s) relue(s) sur 14',
    });

    const fini = pastillesEtapes(
      etatEditionVide({
        resolution: resolue,
        relecture: { journees: 14, journeesValidees: 14, statut: 'FAIT' },
      }),
    )['planning'];
    expect(fini.etat).toBe('fait');
  });

  it('counts the blocking problems on Diagnostic, and calls warnings alone done', () => {
    const bloque = pastillesEtapes(
      etatEditionVide({
        problemes: { bloquants: 2, avertissements: 9, reglesAnalysees: true, statut: 'ATTENTION' },
      }),
    )['diagnostic'];
    expect(bloque).toEqual({
      etat: 'en-cours',
      texte: '2',
      description: 'en cours, 2 problème(s) bloquant(s)',
    });

    const avertis = pastillesEtapes(
      etatEditionVide({
        problemes: { bloquants: 0, avertissements: 9, reglesAnalysees: true, statut: 'INFO' },
      }),
    )['diagnostic'];
    expect(avertis.etat).toBe('fait');
  });

  it('marks Diffuser done once published with nobody left to warn, else counts them', () => {
    const publication = { ...etatEditionVide().publication, jamaisPublie: false };
    const aJour = pastillesEtapes(
      etatEditionVide({ publication: { ...publication, statut: 'FAIT' } }),
    )['diffuser'];
    expect(aJour.etat).toBe('fait');

    const aPrevenir = pastillesEtapes(
      etatEditionVide({
        publication: { ...publication, personnesAPrevenir: 4, statut: 'ATTENTION' },
      }),
    )['diffuser'];
    expect(aPrevenir).toMatchObject({ etat: 'en-cours', texte: '4' });
    expect(aPrevenir.description).toBe('en cours, 4 personne(s) à prévenir');
  });

  it('marks Aujourd’hui under way during the event, with its day, and done after it', () => {
    const evenement = etatEditionVide().evenement;
    const pendant = pastillesEtapes(
      etatEditionVide({
        evenement: {
          ...evenement,
          phase: 'EVENEMENT',
          jour: {
            date: '2026-07-14',
            numero: 5,
            standsOuverts: 60,
            placesVides: 2,
            absents: 1,
            echangesAArbitrer: 0,
          },
        },
      }),
    )['aujourdhui'];
    expect(pendant).toEqual({
      etat: 'en-cours',
      texte: 'J5',
      description: "en cours, jour 5 de l'événement",
    });

    const afterState = pastillesEtapes(
      etatEditionVide({ evenement: { ...evenement, phase: 'APRES', termine: true } }),
    )['aujourdhui'];
    expect(afterState.etat).toBe('fait');
  });

  it('draws each state with its own shape, not only its colour', () => {
    const formes = new Set((['fait', 'en-cours', 'a-faire'] as const).map(iconePastille));
    expect(formes.size).toBe(3);
  });
});
