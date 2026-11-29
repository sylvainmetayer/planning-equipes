// A complete `EtatEdition` for the specs of the thread of the edition: a plan
// computed and under review, the blocks a spec cares about overridden whole or
// by field. Typed on the model, so a field the server adds fails here first.

import { EtatEdition } from '../models';

/** Each block of the state, partly given: what a spec says is replaced, the rest stays the fixture's. */
export type EtatOverrides = { [K in keyof EtatEdition]?: Partial<EtatEdition[K]> };

export function etatEdition(overrides: EtatOverrides = {}): EtatEdition {
  const base: EtatEdition = {
    editionId: 'ed-1',
    editionNom: 'Fête du jeu',
    referentiels: {
      stands: 10,
      animateurs: 40,
      creneaux: 30,
      typologiesOrphelines: 0,
      statut: 'FAIT',
    },
    gel: { familles: [], statut: 'INFO' },
    coherence: { bloquants: 0, aVerifier: 0, informations: 0, statut: 'FAIT' },
    collecte: { ouverte: false, declarationsEnAttente: 0, declarationsTraitees: 0, statut: 'FAIT' },
    ouvertures: { anomalies: 0, fenetresSansEffet: 0, standsJamaisOuverts: 0, statut: 'FAIT' },
    besoin: { animateurs: 40, minimum: 30, manque: 0, statut: 'FAIT' },
    resolution: {
      resolue: true,
      resoluLe: '2027-07-01T10:00:00Z',
      score: null,
      scoreHorsPlancher: null,
      faisable: true,
      dataStale: false,
      solveEnCours: false,
      statut: 'FAIT',
      lecture: [],
    },
    problemes: { bloquants: 0, avertissements: 0, reglesAnalysees: true, statut: 'FAIT' },
    relecture: { journees: 14, journeesValidees: 3, statut: 'A_FAIRE' },
    publication: {
      jamaisPublie: true,
      dernierePublicationLe: null,
      personnesAPrevenir: 0,
      statut: 'A_FAIRE',
      envoisEnEchec: 0,
    },
    confirmations: {
      confirmes: 0,
      relances: 0,
      silencieux: 0,
      echecsEnvoi: 0,
      statut: 'INFO',
      relancesAutomatiques: false,
      delaiRelanceHeures: 48,
    },
    foire: { ouverte: false, demandesEnAttente: 0, statut: 'INFO' },
    aTraiter: {
      aujourdhui: '2027-07-01',
      declarationsEnAttente: 0,
      plusAncienneDeclaration: null,
      echangesAArbitrer: 0,
      echangesEnAlerte: 0,
      seuilAncienneteJours: 3,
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
      premierJour: '2027-08-09',
      dernierJour: '2027-08-22',
      termine: false,
      aujourdhui: '2027-07-01',
      phase: 'PREPARATION',
      jour: null,
    },
  };
  const merged: Record<string, unknown> = { ...base };
  for (const [key, block] of Object.entries(overrides)) {
    const current = (base as unknown as Record<string, unknown>)[key];
    merged[key] =
      block !== null && typeof block === 'object' && !Array.isArray(block) && current !== null
        ? { ...(current as object), ...block }
        : block;
  }
  return merged as unknown as EtatEdition;
}
