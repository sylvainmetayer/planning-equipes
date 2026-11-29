// The thread of the edition: the six steps of its cycle, each with a status
// read from `EtatEdition` (the one call the home checklist already makes), the
// step in progress, and « À traiter » — what still blocks the next step, each
// line leading to the screen that settles it. Pure functions, called at
// runtime (never at module scope) so `$localize` resolves after the catalog.

import { intlLocale } from './locale';
import { EtatEdition } from './models';

export type EtapeId = 'preparer' | 'calculer' | 'relire' | 'diffuser' | 'jourj' | 'bilan';

/** Complete, in progress, or not open yet (it still opens, as a preview, with its reason). */
export type StatutEtape = 'complete' | 'encours' | 'ferme';

export interface Etape {
  id: EtapeId;
  numero: number;
  statut: StatutEtape;
  /** What the status says in words: the count of an open step, the reason of a closed one. */
  detail: string;
}

export type GraviteLigne = 'bloque' | 'attention' | 'info';

/** One line of « À traiter »: a sentence and the screen that settles it. */
export interface LigneATraiter {
  id: string;
  etape: EtapeId;
  gravite: GraviteLigne;
  texte: string;
  route: string;
  queryParams?: Record<string, string>;
  fragment?: string;
}

/** The order of the cycle; the labels live in `shell/etapes.ts`. */
export const ETAPES_ORDRE: readonly EtapeId[] = [
  'preparer',
  'calculer',
  'relire',
  'diffuser',
  'jourj',
  'bilan',
];

/** The three things a plan is computed from. */
function prepare(etat: EtatEdition): boolean {
  const { stands, creneaux, animateurs } = etat.referentiels;
  return stands > 0 && creneaux > 0 && animateurs > 0;
}

function relu(etat: EtatEdition): boolean {
  const { journees, journeesValidees } = etat.relecture;
  return journees > 0 && journeesValidees >= journees;
}

function publie(etat: EtatEdition): boolean {
  return !etat.publication.jamaisPublie;
}

/** A plan is persisted and hard-feasible: `faisable` is null when no analysis is in memory. */
function planPret(etat: EtatEdition): boolean {
  return etat.resolution.resolue && etat.resolution.faisable !== false;
}

function formatDate(iso: string | null): string {
  if (!iso) {
    return '';
  }
  const [year, month, day] = iso.split('-').map(Number);
  return new Date(year, month - 1, day).toLocaleDateString(intlLocale(), {
    day: 'numeric',
    month: 'long',
  });
}

function preparer(etat: EtatEdition): Etape {
  const { stands, creneaux, animateurs } = etat.referentiels;
  if (prepare(etat)) {
    return {
      id: 'preparer',
      numero: 1,
      statut: 'complete',
      detail: $localize`:@@fil.preparer.complete:${stands}:stands: stands · ${animateurs}:animateurs: animateurs · ${creneaux}:creneaux: créneaux`,
    };
  }
  const manque = [stands, creneaux, animateurs].filter((n) => n === 0).length;
  return {
    id: 'preparer',
    numero: 1,
    statut: 'encours',
    detail: $localize`:@@fil.preparer.encours:${manque}:count: à saisir`,
  };
}

function computeStep(etat: EtatEdition): Etape {
  const { resolution } = etat;
  if (resolution.solveEnCours) {
    return {
      id: 'calculer',
      numero: 2,
      statut: 'encours',
      detail: $localize`:@@fil.calculer.enCours:calcul en cours`,
    };
  }
  if (planPret(etat) && !resolution.dataStale) {
    return {
      id: 'calculer',
      numero: 2,
      statut: 'complete',
      detail: $localize`:@@fil.calculer.complete:un plan est calculé`,
    };
  }
  if (!prepare(etat)) {
    return {
      id: 'calculer',
      numero: 2,
      statut: 'ferme',
      detail: $localize`:@@fil.calculer.ferme:pas ouvert : il faut des stands, des créneaux et des animateurs`,
    };
  }
  return {
    id: 'calculer',
    numero: 2,
    statut: 'encours',
    detail: resolution.dataStale
      ? $localize`:@@fil.calculer.perime:à recalculer : les données ont changé`
      : $localize`:@@fil.calculer.aucun:aucun plan calculé`,
  };
}

function relire(etat: EtatEdition): Etape {
  if (!etat.resolution.resolue) {
    return {
      id: 'relire',
      numero: 3,
      statut: 'ferme',
      detail: $localize`:@@fil.relire.ferme:pas ouvert : calculez d'abord un plan`,
    };
  }
  const { journees, journeesValidees } = etat.relecture;
  const detail = $localize`:@@fil.relire.progression:${journeesValidees}:relues: journée(s) relue(s) sur ${journees}:total:`;
  return {
    id: 'relire',
    numero: 3,
    statut: relu(etat) ? 'complete' : 'encours',
    detail,
  };
}

function diffuser(etat: EtatEdition): Etape {
  const { publication } = etat;
  if (!publie(etat) && !relu(etat)) {
    return {
      id: 'diffuser',
      numero: 4,
      statut: 'ferme',
      detail: $localize`:@@fil.diffuser.ferme:pas ouvert : il s'ouvre quand toutes les journées sont relues`,
    };
  }
  if (publie(etat) && publication.personnesAPrevenir === 0 && publication.envoisEnEchec === 0) {
    return {
      id: 'diffuser',
      numero: 4,
      statut: 'complete',
      detail: $localize`:@@fil.diffuser.complete:publié, personne à prévenir`,
    };
  }
  const aPrevenir = publication.personnesAPrevenir + publication.envoisEnEchec;
  return {
    id: 'diffuser',
    numero: 4,
    statut: 'encours',
    detail: publie(etat)
      ? $localize`:@@fil.diffuser.aPrevenir:${aPrevenir}:count: personne(s) à prévenir`
      : $localize`:@@fil.diffuser.aPublier:à publier`,
  };
}

function jourJ(etat: EtatEdition): Etape {
  const { evenement } = etat;
  if (evenement.phase === 'EVENEMENT') {
    const numero = evenement.jour?.numero;
    return {
      id: 'jourj',
      numero: 5,
      statut: 'encours',
      detail: numero
        ? $localize`:@@fil.jourj.jour:J${numero}:numero: en cours`
        : $localize`:@@fil.jourj.enCours:événement en cours`,
    };
  }
  if (evenement.phase === 'APRES') {
    return {
      id: 'jourj',
      numero: 5,
      statut: 'complete',
      detail: $localize`:@@fil.jourj.termine:événement terminé`,
    };
  }
  const premier = formatDate(evenement.premierJour);
  return {
    id: 'jourj',
    numero: 5,
    statut: 'ferme',
    detail: premier
      ? $localize`:@@fil.jourj.ouvrira:pas ouvert : il s'ouvre le ${premier}:date:`
      : $localize`:@@fil.jourj.sansJour:pas ouvert : l'édition n'a pas encore de journée`,
  };
}

function bilan(etat: EtatEdition): Etape {
  if (etat.evenement.phase === 'APRES') {
    return {
      id: 'bilan',
      numero: 6,
      statut: 'encours',
      detail: $localize`:@@fil.bilan.ouvert:l'événement est terminé`,
    };
  }
  return {
    id: 'bilan',
    numero: 6,
    statut: 'ferme',
    detail: $localize`:@@fil.bilan.ferme:pas ouvert : il s'ouvre quand l'événement est terminé`,
  };
}

/** The six steps with their status, in the order of the cycle. */
export function buildEtapes(etat: EtatEdition): Etape[] {
  return [
    preparer(etat),
    computeStep(etat),
    relire(etat),
    diffuser(etat),
    jourJ(etat),
    bilan(etat),
  ];
}

/**
 * The step the application opens on: during the event the day under way, after
 * it the assessment, otherwise the first step of the cycle not complete — the
 * last one when everything is.
 */
export function currentStep(etapes: readonly Etape[]): EtapeId {
  const open = (id: EtapeId) => etapes.find((etape) => etape.id === id)?.statut === 'encours';
  if (open('bilan')) {
    return 'bilan';
  }
  if (open('jourj')) {
    return 'jourj';
  }
  const first = etapes.find((etape) => etape.statut === 'encours');
  return first?.id ?? 'diffuser';
}

/** What still blocks the next step, then what is worth a look — every line leads to the screen that settles it. */
export function buildATraiter(etat: EtatEdition): LigneATraiter[] {
  const lignes: LigneATraiter[] = [];
  const add = (ligne: LigneATraiter): void => {
    lignes.push(ligne);
  };
  const { referentiels, resolution, problemes, besoin, relecture, publication, evenement } = etat;

  if (referentiels.stands === 0) {
    add({
      id: 'stands',
      etape: 'preparer',
      gravite: 'bloque',
      texte: $localize`:@@fil.ligne.stands:Aucun stand saisi`,
      route: '/stands',
    });
  }
  if (referentiels.creneaux === 0) {
    add({
      id: 'creneaux',
      etape: 'preparer',
      gravite: 'bloque',
      texte: $localize`:@@fil.ligne.creneaux:Aucun créneau : générez la grille`,
      route: '/calendrier',
    });
  }
  if (referentiels.animateurs === 0) {
    add({
      id: 'animateurs',
      etape: 'preparer',
      gravite: 'bloque',
      texte: $localize`:@@fil.ligne.animateurs:Aucun animateur saisi`,
      route: '/animateurs',
    });
  }
  if (etat.coherence.bloquants > 0) {
    const count = etat.coherence.bloquants;
    add({
      id: 'coherence',
      etape: 'preparer',
      gravite: 'bloque',
      texte: $localize`:@@fil.ligne.coherence:${count}:count: anomalie(s) bloquante(s) dans ce qui est saisi`,
      route: '/etat-edition',
      queryParams: { type: 'coherence' },
      fragment: 'a-traiter',
    });
  }
  if (etat.collecte.declarationsEnAttente > 0) {
    const count = etat.collecte.declarationsEnAttente;
    add({
      id: 'declarations',
      etape: 'preparer',
      gravite: 'attention',
      texte: $localize`:@@fil.ligne.declarations:${count}:count: déclaration(s) de disponibilité à traiter`,
      route: '/animateurs',
      queryParams: { onglet: 'disponibilites' },
    });
  }

  if (prepare(etat) && !planPret(etat) && !resolution.solveEnCours) {
    add({
      id: 'calcul',
      etape: 'calculer',
      gravite: 'bloque',
      texte: resolution.resolue
        ? $localize`:@@fil.ligne.calculInfaisable:Le plan calculé casse des règles obligatoires : recalculez`
        : $localize`:@@fil.ligne.calcul:Aucun plan calculé`,
      route: '/journee',
      queryParams: { onglet: 'calculer' },
    });
  } else if (resolution.dataStale && !resolution.solveEnCours) {
    add({
      id: 'perime',
      etape: 'calculer',
      gravite: 'attention',
      texte: $localize`:@@fil.ligne.perime:Les données ont changé depuis le calcul`,
      route: '/journee',
      queryParams: { onglet: 'calculer' },
    });
  }
  if (besoin.manque > 0) {
    const manque = besoin.manque;
    add({
      id: 'besoin',
      etape: 'calculer',
      gravite: 'bloque',
      texte: $localize`:@@fil.ligne.besoin:Il manque ${manque}:count: animateur(s) pour tenir les stands`,
      route: '/diagnostic',
      queryParams: { onglet: 'besoin' },
    });
  }

  if (resolution.resolue) {
    if (problemes.bloquants > 0) {
      const count = problemes.bloquants;
      add({
        id: 'problemes',
        etape: 'relire',
        gravite: 'bloque',
        texte: $localize`:@@fil.ligne.problemes:${count}:count: problème(s) à corriger dans le plan`,
        route: '/diagnostic',
        queryParams: { onglet: 'problemes' },
      });
    }
    const arelire = relecture.journees - relecture.journeesValidees;
    if (arelire > 0) {
      add({
        id: 'journees',
        etape: 'relire',
        gravite: 'bloque',
        texte: $localize`:@@fil.ligne.journees:${arelire}:count: journée(s) à relire avant de diffuser`,
        route: '/relire',
      });
    }
    if (problemes.avertissements > 0) {
      const count = problemes.avertissements;
      add({
        id: 'avertissements',
        etape: 'relire',
        gravite: 'attention',
        texte: $localize`:@@fil.ligne.avertissements:${count}:count: point(s) à vérifier dans le plan`,
        route: '/diagnostic',
        queryParams: { onglet: 'problemes' },
      });
    }
  }

  if (relu(etat) || publie(etat)) {
    if (!publie(etat)) {
      add({
        id: 'publier',
        etape: 'diffuser',
        gravite: 'bloque',
        texte: $localize`:@@fil.ligne.publier:Le planning n'est pas publié`,
        route: '/publication',
      });
    }
    if (publication.personnesAPrevenir > 0) {
      const count = publication.personnesAPrevenir;
      add({
        id: 'aPrevenir',
        etape: 'diffuser',
        gravite: 'attention',
        texte: $localize`:@@fil.ligne.aPrevenir:${count}:count: personne(s) à prévenir du changement`,
        route: '/publication',
      });
    }
    if (publication.envoisEnEchec > 0) {
      const count = publication.envoisEnEchec;
      add({
        id: 'echecs',
        etape: 'diffuser',
        gravite: 'attention',
        texte: $localize`:@@fil.ligne.echecs:${count}:count: envoi(s) de mail en échec`,
        route: '/publication',
      });
    }
    if (etat.confirmations.silencieux > 0) {
      const count = etat.confirmations.silencieux;
      add({
        id: 'silencieux',
        etape: 'diffuser',
        gravite: 'info',
        texte: $localize`:@@fil.ligne.silencieux:${count}:count: personne(s) n'ont pas répondu`,
        route: '/publication',
      });
    }
  }
  if (etat.aTraiter.echangesAArbitrer > 0) {
    const count = etat.aTraiter.echangesAArbitrer;
    add({
      id: 'echanges',
      etape: evenement.phase === 'EVENEMENT' ? 'jourj' : 'diffuser',
      gravite: etat.aTraiter.echangesEnAlerte > 0 ? 'attention' : 'info',
      texte: $localize`:@@fil.ligne.echanges:${count}:count: échange(s) à arbitrer`,
      route: '/echanges',
    });
  }

  if (evenement.phase === 'EVENEMENT' && evenement.jour) {
    const { placesVides, absents } = evenement.jour;
    if (placesVides > 0) {
      add({
        id: 'placesVides',
        etape: 'jourj',
        gravite: 'attention',
        texte: $localize`:@@fil.ligne.placesVides:${placesVides}:count: place(s) vide(s) aujourd'hui`,
        route: '/aujourdhui',
      });
    }
    if (absents > 0) {
      add({
        id: 'absents',
        etape: 'jourj',
        gravite: 'attention',
        texte: $localize`:@@fil.ligne.absents:${absents}:count: absent(s) à remplacer`,
        route: '/aujourdhui',
      });
    }
  }
  if (evenement.phase === 'APRES' && evenement.termine) {
    add({
      id: 'archive',
      etape: 'bilan',
      gravite: 'info',
      texte: $localize`:@@fil.ligne.archive:Gardez une archive avant de purger l'édition`,
      route: '/fichiers',
      queryParams: { onglet: 'archive' },
    });
  }
  if (etat.aTraiter.sauvegardeEnEchec) {
    add({
      id: 'sauvegarde',
      etape: 'jourj',
      gravite: 'attention',
      texte: $localize`:@@fil.ligne.sauvegarde:La dernière sauvegarde de nuit a échoué`,
      route: '/parametres',
      queryParams: { onglet: 'instance' },
    });
  }

  const rang: Record<GraviteLigne, number> = { bloque: 0, attention: 1, info: 2 };
  return lignes.sort((a, b) => rang[a.gravite] - rang[b.gravite]);
}

/** What the counter of the band says: the lines that need a decision, not the notes. */
export function countToDo(lignes: readonly LigneATraiter[]): number {
  return lignes.filter((ligne) => ligne.gravite !== 'info').length;
}
