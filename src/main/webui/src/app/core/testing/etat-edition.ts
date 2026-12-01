// An edition with nothing entered, as `GET /api/editions/courant/etat`
// answers it: every step to do. Specs override the blocks they read.

import { EtatEdition } from '../models';

export function etatEditionVide(partial: Partial<EtatEdition> = {}): EtatEdition {
  return {
    editionId: 'DEFAUT',
    editionNom: 'Édition par défaut',
    referentiels: {
      stands: 0,
      animateurs: 0,
      creneaux: 0,
      typologiesOrphelines: 0,
      statut: 'A_FAIRE',
    },
    gel: {
      familles: [
        { famille: 'STANDS', libelle: 'Stands', fige: false, figeLe: null },
        { famille: 'CRENEAUX', libelle: 'Créneaux', fige: false, figeLe: null },
      ],
      statut: 'INFO',
    },
    // Nothing entered, nothing incoherent: the Référentiels line carries the « à faire ».
    coherence: {
      bloquants: 0,
      aVerifier: 0,
      informations: 0,
      statut: 'FAIT',
      report: { bloquants: 0, aVerifier: 0, informations: 0, familles: [], anomalies: [] },
    },
    collecte: {
      ouverte: false,
      declarationsEnAttente: 0,
      declarationsTraitees: 0,
      statut: 'A_FAIRE',
    },
    ouvertures: {
      anomalies: 0,
      fenetresSansEffet: 0,
      standsJamaisOuverts: 0,
      statut: 'A_FAIRE',
    },
    besoin: { animateurs: 0, minimum: 0, manque: 0, typologiesEnRetrait: 0, statut: 'A_FAIRE' },
    resolution: {
      resolue: false,
      resoluLe: null,
      score: null,
      scoreHorsPlancher: null,
      faisable: null,
      dataStale: false,
      planChangedSince: false,
      solveEnCours: false,
      statut: 'A_FAIRE',
      lecture: [],
    },
    problemes: { bloquants: 0, avertissements: 0, reglesAnalysees: true, statut: 'A_FAIRE' },
    relecture: { journees: 0, journeesValidees: 0, statut: 'A_FAIRE' },
    publication: {
      jamaisPublie: true,
      dernierePublicationLe: null,
      personnesAPrevenir: 0,
      envoisEnEchec: 0,
      statut: 'A_FAIRE',
    },
    confirmations: {
      confirmes: 0,
      relances: 0,
      silencieux: 0,
      echecsEnvoi: 0,
      statut: 'A_FAIRE',
      relancesAutomatiques: true,
      delaiRelanceHeures: 72,
    },
    foire: { ouverte: true, demandesEnAttente: 0, statut: 'A_FAIRE' },
    aTraiter: {
      aujourdhui: '2026-07-10',
      declarationsEnAttente: 0,
      plusAncienneDeclaration: null,
      echangesAArbitrer: 0,
      echangesEnAlerte: 0,
      seuilAncienneteJours: 7,
      plusAncienEchange: null,
      horizonJours: 7,
      journeesNonRelues: [],
      silencieuxARelancer: 0,
      silenceJours: 3,
      donneesModifiees: false,
      personnesAPrevenir: 0,
      rappelsNonEnvoyes: 0,
      relancesNonEnvoyees: 0,
      envoisEnEchec: 0,
      sauvegardeEnEchec: false,
      sauvegardeEchecLe: null,
    },
    evenement: {
      premierJour: null,
      dernierJour: null,
      termine: false,
      aujourdhui: '2026-07-10',
      phase: 'PREPARATION',
      jour: null,
    },
    ...partial,
  };
}
