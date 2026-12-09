// The lines of the home checklist: what each block of `EtatEdition` reads as
// on screen — its title, its state, the one sentence carrying the figures,
// and the screen that makes the step move. Pure functions, called at runtime
// (never at module scope) so `$localize` resolves after the catalog is loaded.

import {
  CoherenceReport,
  EditionPhase,
  EtatEdition,
  ScoreSentence,
  StatutEtat,
} from '../../core/models';
import { intlLocale } from '../../core/locale';
import { libelleJour } from '../../core/horaire-stand';
import { familyLabel } from '../../core/gel-referentiel-labels';
import { phaseLabel } from '../../core/phase-edition';
import { coherenceLines } from './coherence';

/** One line of the checklist, ready to render. */
export interface LigneEtat {
  /** Stable id, the `track` key and the anchor of the E2E assertions. */
  id: string;
  titre: string;
  statut: StatutEtat;
  /** The figures behind the state, in one sentence. */
  detail: string;
  /** The screen the line leads to; absent on a line whose detail unfolds in place instead, or with nothing to lead to. */
  lien?: LienEtat;
  /** A second way out, beside the first: the setting that would move the step on its own. */
  lienSecondaire?: LienEtat;
  /** A detail this line unfolds below itself rather than on another screen. */
  panneau?: 'phase';
  /** Sentences read out below the detail — the reading of the score, never the score itself. */
  lecture?: ScoreSentence[];
  /** The seats were edited after the analysis that reading comes from. */
  retouche?: boolean;
}

/** Where a line leads: the screen that moves the step forward. */
export interface LienEtat {
  route: string;
  queryParams?: Record<string, string>;
  fragment?: string;
  libelle: string;
}

/**
 * Who reads the page, as far as the page changes for them: an administrator
 * is offered the instance's gestures, a lecteur reads « Voir… » where the
 * others read an action (#854).
 */
export interface CompteAccueil {
  admin: boolean;
  lecteur: boolean;
}

const ADMINISTRATEUR: CompteAccueil = { admin: true, lecteur: false };

/** How many lines sit in each state — the one sentence above the list. */
export interface BilanEtat {
  faits: number;
  attention: number;
  info: number;
  aFaire: number;
}

export function statutLabel(statut: StatutEtat): string {
  switch (statut) {
    case 'A_FAIRE':
      return $localize`:@@accueil.statut.aFaire:À faire`;
    case 'ATTENTION':
      return $localize`:@@accueil.statut.attention:À vérifier`;
    case 'INFO':
      return $localize`:@@accueil.statut.info:Pour information`;
    case 'FAIT':
      return $localize`:@@accueil.statut.fait:Fait`;
  }
}

export function statutIcon(statut: StatutEtat): string {
  switch (statut) {
    case 'A_FAIRE':
      return 'radio_button_unchecked';
    case 'ATTENTION':
      return 'error_outline';
    case 'INFO':
      return 'info_outline';
    case 'FAIT':
      return 'check_circle';
  }
}

function formatInstant(iso: string | null): string {
  return iso ? new Date(iso).toLocaleString(intlLocale()) : '';
}

function referentiels(etat: EtatEdition): LigneEtat {
  const { stands, animateurs, creneaux, typologiesOrphelines, statut } = etat.referentiels;
  // The first empty referential is where the entry starts, in the guide's
  // order: the créneaux first — nothing else has dates before them, and the
  // stands' openings are typed against them (ADR 0032).
  let route = '/animateurs';
  if (creneaux === 0) {
    route = '/calendrier';
  } else if (stands === 0) {
    route = '/stands';
  }
  const detail = $localize`:@@accueil.detail.referentiels:${stands}:stands: stands · ${animateurs}:animateurs: animateurs · ${creneaux}:creneaux: créneaux`;
  if (statut !== 'A_FAIRE' && typologiesOrphelines > 0) {
    // Entered, and yet a stand proposes a typologie nobody masters: only a
    // polyvalent can take it. The link opens the Typologies screen on them.
    return {
      id: 'referentiels',
      titre: $localize`:@@accueil.ligne.referentiels:Référentiels saisis`,
      statut,
      detail:
        detail +
        ' · ' +
        $localize`:@@accueil.detail.referentiels.orphelines:${typologiesOrphelines}:count: typologie(s) orpheline(s)`,
      lien: {
        route: '/stands',
        queryParams: { onglet: 'typologies', etat: 'orpheline' },
        libelle: $localize`:@@accueil.lien.referentiels.orphelines:Voir les typologies orphelines`,
      },
    };
  }
  return {
    id: 'referentiels',
    titre: $localize`:@@accueil.ligne.referentiels:Référentiels saisis`,
    statut,
    detail,
    lien: {
      route: statut === 'FAIT' ? '/stands' : route,
      libelle:
        statut === 'FAIT'
          ? $localize`:@@accueil.lien.referentiels.voir:Voir les stands`
          : $localize`:@@accueil.lien.referentiels.saisir:Saisir les référentiels`,
    },
  };
}

/**
 * The phase of the edition (ADR 0115), beside the referentials it protects:
 * where the edition stands in its cycle and which families that freezes. The
 * line unfolds the phase control under itself — the same component as the
 * Éditions page — so the phase is moved where the cycle is read.
 */
function phase(etat: EtatEdition, phaseCourante: EditionPhase | null): LigneEtat {
  const figees = etat.gel.familles.filter((famille) => famille.fige);
  const nom = phaseCourante ? phaseLabel(phaseCourante) : '';
  const detail =
    figees.length === 0
      ? $localize`:@@accueil.detail.phase.aucun:Rien n'est figé : toute fiche reste modifiable`
      : $localize`:@@accueil.detail.phase.figees:Figé : ${figees
          .map((famille) => familyLabel(famille.famille))
          .join(', ')}:familles:`;
  return {
    id: 'phase',
    titre: nom
      ? $localize`:@@accueil.ligne.phaseNom:Phase de l'édition : ${nom}:phase:`
      : $localize`:@@accueil.ligne.phase:Phase de l'édition`,
    statut: etat.gel.statut,
    detail,
    panneau: 'phase',
  };
}

/**
 * What was entered, read as a whole: the anomalies every other screen detects
 * on its own, counted here and listed in the home screen's feed, each with the
 * link to the fiche that fixes it. Identical anomalies — the same gap in the
 * grid on sixteen days — are one subject with its count, which the line says
 * once the report is read.
 */
function coherence(etat: EtatEdition, rapport: CoherenceReport | null): LigneEtat {
  const { bloquants, aVerifier, informations, statut } = etat.coherence;
  const total = bloquants + aVerifier + informations;
  const titre = $localize`:@@accueil.ligne.coherence:Cohérence du référentiel`;
  if (total === 0) {
    return {
      id: 'coherence',
      titre,
      statut,
      detail: $localize`:@@accueil.detail.coherence.ok:Aucune anomalie dans ce qui est saisi`,
    };
  }
  // Once the report is read, the count of subjects — identical anomalies
  // merged — comes first; the subjects themselves are in the feed.
  const sujets = rapport ? coherenceLines(rapport.anomalies) : [];
  const parts: string[] = [];
  if (sujets.length > 0) {
    const count = sujets.length;
    parts.push($localize`:@@accueil.detail.coherence.sujets:${count}:count: sujet(s)`);
  }
  if (bloquants > 0) {
    parts.push($localize`:@@accueil.detail.coherence.bloquants:${bloquants}:count: bloquant(s)`);
  }
  if (aVerifier > 0) {
    parts.push($localize`:@@accueil.detail.coherence.aVerifier:${aVerifier}:count: à vérifier`);
  }
  if (informations > 0) {
    parts.push(
      $localize`:@@accueil.detail.coherence.informations:${informations}:count: pour information`,
    );
  }
  return {
    id: 'coherence',
    titre,
    statut,
    detail: parts.join(' · '),
    lien: {
      route: '/',
      queryParams: { type: 'coherence' },
      fragment: 'a-traiter',
      libelle: $localize`:@@accueil.coherence.voirFil:Voir dans le fil`,
    },
  };
}

function collecte(etat: EtatEdition): LigneEtat {
  const { ouverte, declarationsEnAttente, declarationsTraitees, statut } = etat.collecte;
  let detail: string;
  if (declarationsEnAttente > 0) {
    detail = $localize`:@@accueil.detail.collecte.enAttente:${declarationsEnAttente}:count: déclaration(s) à appliquer ou refuser`;
  } else if (ouverte) {
    detail = $localize`:@@accueil.detail.collecte.ouverte:Collecte ouverte, aucune déclaration en attente`;
  } else if (declarationsTraitees > 0) {
    detail = $localize`:@@accueil.detail.collecte.fermee:Collecte fermée, ${declarationsTraitees}:count: déclaration(s) traitée(s)`;
  } else {
    detail = $localize`:@@accueil.detail.collecte.jamais:Collecte fermée, rien n'a été collecté`;
  }
  return {
    id: 'collecte',
    titre: $localize`:@@accueil.ligne.collecte:Collecte des disponibilités`,
    statut,
    detail,
    lien: {
      route: '/animateurs',
      queryParams: { onglet: 'disponibilites' },
      libelle: $localize`:@@accueil.lien.collecte:Ouvrir les disponibilités`,
    },
  };
}

function ouvertures(etat: EtatEdition): LigneEtat {
  const { anomalies, fenetresSansEffet, standsJamaisOuverts, statut } = etat.ouvertures;
  let detail: string;
  if (statut === 'A_FAIRE') {
    detail = $localize`:@@accueil.detail.ouvertures.aFaire:Sans stand ni créneau, rien à lire`;
  } else if (fenetresSansEffet > 0) {
    // Named apart: a window outside every vacation is the one mistake a
    // hand-typed grid makes that the openings screen alone would bury.
    detail = $localize`:@@accueil.detail.ouvertures.fenetres:${anomalies}:count: anomalie(s), dont ${fenetresSansEffet}:fenetres: fenêtre(s) hors de toute vacation, ${standsJamaisOuverts}:fermes: stand(s) jamais ouvert(s)`;
  } else if (anomalies > 0) {
    detail = $localize`:@@accueil.detail.ouvertures.anomalies:${anomalies}:count: anomalie(s), ${standsJamaisOuverts}:fermes: stand(s) jamais ouvert(s)`;
  } else {
    detail = $localize`:@@accueil.detail.ouvertures.ok:Aucune anomalie`;
  }
  return {
    id: 'ouvertures',
    titre: $localize`:@@accueil.ligne.ouvertures:Ouvertures des stands`,
    statut,
    detail,
    lien: {
      route: '/stands',
      libelle: $localize`:@@accueil.lien.ouvertures:Voir les stands`,
    },
  };
}

function besoin(etat: EtatEdition): LigneEtat {
  const { animateurs, minimum, manque, typologiesEnRetrait, statut } = etat.besoin;
  let detail: string;
  if (statut === 'A_FAIRE') {
    detail = $localize`:@@accueil.detail.besoin.aFaire:Le besoin se calcule une fois stands, créneaux et animateurs saisis`;
  } else if (manque > 0) {
    detail = $localize`:@@accueil.detail.besoin.manque:${animateurs}:animateurs: animateurs pour un minimum de ${minimum}:minimum: : il en manque ${manque}:manque:`;
  } else {
    detail = $localize`:@@accueil.detail.besoin.ok:${animateurs}:animateurs: animateurs pour un minimum de ${minimum}:minimum:`;
  }
  // For information: a category below the past editions never makes the step one to do.
  if (statut !== 'A_FAIRE' && typologiesEnRetrait > 0) {
    detail += $localize`:@@accueil.detail.besoin.historique: · pour information, ${typologiesEnRetrait}:count: typologie(s) moins bien dotée(s) que lors des éditions passées`;
  }
  return {
    id: 'besoin',
    titre: $localize`:@@accueil.ligne.besoin:Besoin en animateurs`,
    statut,
    detail,
    lien: {
      route: '/diagnostic',
      queryParams: { onglet: 'besoin' },
      libelle: $localize`:@@accueil.lien.besoin:Voir le besoin`,
    },
  };
}

/**
 * The last solve, read in sentences — the « Lecture du score » the Solveur
 * shows — and never as `0hard/-2982medium/…`, which tells an organiser
 * nothing. Once there is a plan, the line leads to it.
 */
function resolution(etat: EtatEdition): LigneEtat {
  const bloc = etat.resolution;
  const titre = $localize`:@@accueil.ligne.resolution:Dernier calcul`;
  const solveur: LienEtat = {
    route: '/journee',
    queryParams: { onglet: 'calculer' },
    libelle: $localize`:@@accueil.lien.resolution:Ouvrir Calculer`,
  };
  if (bloc.solveEnCours) {
    return {
      id: 'resolution',
      titre,
      statut: bloc.statut,
      detail: $localize`:@@accueil.detail.resolution.enCours:Calcul en cours`,
      lien: solveur,
    };
  }
  if (!bloc.resolue) {
    return {
      id: 'resolution',
      titre,
      statut: bloc.statut,
      detail: $localize`:@@accueil.detail.resolution.jamais:Aucun calcul pour le moment`,
      lien: solveur,
    };
  }
  const quand = formatInstant(bloc.resoluLe);
  const parts = [$localize`:@@accueil.detail.resolution.date:Calculé le ${quand}:date:`];
  if (bloc.faisable === false && bloc.lecture.length === 0) {
    parts.push($localize`:@@accueil.detail.resolution.infaisable:règles obligatoires en défaut`);
  }
  if (bloc.dataStale) {
    parts.push($localize`:@@accueil.detail.resolution.stale:données modifiées depuis`);
  }
  return {
    id: 'resolution',
    titre,
    statut: bloc.statut,
    detail: parts.join(' · '),
    // The verdict and the sentence after it: the rest is the Solveur's page.
    lecture: bloc.lecture.slice(0, LECTURE_SENTENCES),
    retouche: bloc.planChangedSince,
    lien: {
      route: '/journee',
      queryParams: { date: etat.evenement.aujourdhui },
      libelle: $localize`:@@voirPlanning.label:Voir le planning`,
    },
  };
}

/** How many sentences of the reading the line carries: the verdict and the one after it. */
const LECTURE_SENTENCES = 2;

function problemes(etat: EtatEdition): LigneEtat {
  const { bloquants, avertissements, reglesAnalysees, statut } = etat.problemes;
  let detail: string;
  if (statut === 'A_FAIRE') {
    detail = $localize`:@@accueil.detail.problemes.aFaire:Le diagnostic attend les référentiels`;
  } else if (bloquants > 0) {
    detail = $localize`:@@accueil.detail.problemes.comptage:${bloquants}:bloquants: bloquant(s) · ${avertissements}:avertissements: avertissement(s)`;
  } else if (avertissements > 0) {
    // Nothing blocks: the figure is read, not acted upon. A plan with zero
    // warnings does not exist on a real event, so it is said as a report.
    detail = $localize`:@@accueil.detail.problemes.avertissements:${avertissements}:avertissements: avertissement(s), rien de bloquant`;
  } else {
    detail = reglesAnalysees
      ? $localize`:@@accueil.detail.problemes.ok:Aucun problème signalé`
      : // Nothing has measured the rules since the application started: an
        // acknowledgement here would be one nobody earned.
        $localize`:@@accueil.detail.problemes.nonMesure:Règles non analysées depuis le démarrage`;
  }
  return {
    id: 'problemes',
    titre: $localize`:@@accueil.ligne.problemes:Problèmes`,
    statut,
    detail,
    lien: {
      route: '/diagnostic',
      queryParams: { onglet: 'problemes' },
      libelle: $localize`:@@accueil.lien.problemes:Voir les problèmes`,
    },
  };
}

/**
 * The step between a plan that holds and a plan somebody has actually read,
 * counted in days accepted.
 */
function relecture(etat: EtatEdition): LigneEtat {
  const { journees, journeesValidees, statut } = etat.relecture;
  let detail: string;
  if (journees === 0) {
    detail = $localize`:@@accueil.detail.relecture.sansJournee:La relecture attend une grille de créneaux`;
  } else if (statut === 'A_FAIRE') {
    detail = $localize`:@@accueil.detail.relecture.aFaire:Aucune journée relue sur ${journees}:total:`;
  } else {
    detail = $localize`:@@accueil.detail.relecture.comptage:${journeesValidees}:validees: journée(s) relue(s) sur ${journees}:total:`;
  }
  return {
    id: 'relecture',
    titre: $localize`:@@accueil.ligne.relecture:Relecture`,
    statut,
    detail,
    lien: {
      route: '/journee',
      libelle: $localize`:@@accueil.lien.relecture:Relire une journée`,
    },
  };
}

function publication(etat: EtatEdition): LigneEtat {
  const { jamaisPublie, dernierePublicationLe, personnesAPrevenir, statut, envoisEnEchec } =
    etat.publication;
  let detail: string;
  let queryParams: Record<string, string> | undefined;
  if (etat.resolution.solveEnCours) {
    // Publishing is refused while a solve runs, and the count is read off a
    // plan about to be rewritten: the line says wait, not « publish ».
    detail = $localize`:@@accueil.detail.publication.solveEnCours:Calcul en cours : la publication attend la fin`;
  } else if (jamaisPublie) {
    detail = $localize`:@@accueil.detail.publication.jamais:Jamais publié`;
  } else if (personnesAPrevenir > 0) {
    detail = $localize`:@@accueil.detail.publication.aPrevenir:${personnesAPrevenir}:count: personne(s) à prévenir`;
  } else if (envoisEnEchec > 0) {
    // Nothing changed for them, they simply never received it: never « à jour ».
    detail = $localize`:@@accueil.detail.publication.echecs:${envoisEnEchec}:count: envoi(s) en échec`;
    queryParams = { filtre: 'echec' };
  } else {
    const quand = formatInstant(dernierePublicationLe);
    detail = $localize`:@@accueil.detail.publication.aJour:À jour, publié le ${quand}:date:`;
  }
  return {
    id: 'publication',
    titre: $localize`:@@accueil.ligne.publication:Publication`,
    statut,
    detail,
    lien: {
      // Its own screen since issue #320, no longer a card of the solver's.
      route: '/publication',
      queryParams,
      libelle:
        queryParams === undefined
          ? $localize`:@@accueil.lien.publication:Publier`
          : $localize`:@@accueil.lien.publication.echecs:Voir les envois en échec`,
    },
  };
}

/**
 * The acknowledgements, and whether anybody chases the silent: the nightly
 * reminders only leave the active edition, which the detail says. The line
 * leads to the people who have not answered while there are any — and, with
 * the edition inactive and somebody never reminded, also to the Éditions page
 * where it is activated; once everybody has answered, to the list alone. An alert
 * only once the reminder delay set there has passed — except for a failed
 * send, counted apart and linked first: waiting changes nothing to it.
 */
function confirmations(etat: EtatEdition, compte: CompteAccueil): LigneEtat {
  const {
    confirmes,
    relances,
    silencieux,
    echecsEnvoi,
    statut,
    relancesAutomatiques,
    delaiRelanceHeures,
  } = etat.confirmations;
  const titre = $localize`:@@accueil.ligne.confirmations:Accusés de réception`;
  if (statut === 'A_FAIRE') {
    return {
      id: 'confirmations',
      titre,
      statut,
      detail: $localize`:@@accueil.detail.confirmations.aFaire:Les accusés de réception suivent la publication`,
      lien: {
        route: '/animateurs',
        libelle: $localize`:@@accueil.lien.confirmations.voir:Voir les animateurs`,
      },
    };
  }
  const comptage = $localize`:@@accueil.detail.confirmations.comptage:${confirmes}:confirmes: confirmé(s) · ${relances}:relances: relancé(s) · ${silencieux}:silencieux: silencieux`;
  const heures = delaiRelanceHeures;
  const relance = relancesAutomatiques
    ? $localize`:@@accueil.detail.confirmations.relancesActives:relance automatique après ${heures}:heures: h`
    : $localize`:@@accueil.detail.confirmations.relancesEditionInactive:pas de relance automatique : édition inactive`;
  // A failed send is not a silence: counted apart, and first to act on —
  // an address to correct or a phone call, which no reminder replaces.
  const echecs =
    echecsEnvoi > 0
      ? ' · ' +
        $localize`:@@accueil.detail.confirmations.echecsEnvoi:${echecsEnvoi}:echecs: échec(s) d'envoi`
      : '';
  let lien: LienEtat;
  if (echecsEnvoi > 0) {
    lien = {
      route: '/animateurs',
      queryParams: { envoi: 'echec' },
      libelle: $localize`:@@accueil.lien.confirmations.echecs:Voir les échecs d'envoi`,
    };
  } else if (relances + silencieux > 0) {
    lien = {
      // Diffuser's table, on the people who have not answered: their
      // reminder is one click away there.
      route: '/publication',
      queryParams: { filtre: 'silencieux' },
      libelle: $localize`:@@accueil.lien.confirmations.silencieux:Voir qui n'a pas répondu`,
    };
  } else {
    lien = {
      route: '/animateurs',
      libelle: $localize`:@@accueil.lien.confirmations.voir:Voir les animateurs`,
    };
  }
  const ligne: LigneEtat = {
    id: 'confirmations',
    titre,
    statut,
    detail: `${comptage}${echecs} · ${relance}`,
    lien,
  };
  // The reminders only leave the active edition (ADR 0072): activating it
  // only helps somebody no reminder reached yet — an administrator's gesture.
  if (!relancesAutomatiques && silencieux > 0) {
    if (compte.admin) {
      ligne.lienSecondaire = {
        route: '/editions',
        libelle: $localize`:@@accueil.lien.confirmations.activerEdition:Activer l'édition`,
      };
    } else {
      ligne.detail +=
        ' · ' +
        $localize`:@@accueil.detail.confirmations.demanderActivation:demandez à un administrateur de l'activer`;
    }
  }
  return ligne;
}

function foire(etat: EtatEdition): LigneEtat {
  const { ouverte, demandesEnAttente, statut } = etat.foire;
  let detail: string;
  if (statut === 'A_FAIRE') {
    detail = $localize`:@@accueil.detail.foire.aFaire:Les échanges s'ouvrent après la publication`;
  } else if (demandesEnAttente > 0) {
    detail = $localize`:@@accueil.detail.foire.enAttente:${demandesEnAttente}:count: demande(s) en attente`;
  } else if (ouverte) {
    detail = $localize`:@@accueil.detail.foire.ouverte:Foire ouverte, aucune demande en attente`;
  } else {
    detail = $localize`:@@accueil.detail.foire.fermee:Foire fermée, aucune demande en attente`;
  }
  return {
    id: 'foire',
    titre: $localize`:@@accueil.ligne.foire:Foire au planning`,
    statut,
    detail,
    lien: {
      route: '/echanges',
      libelle: $localize`:@@accueil.lien.foire:Voir les échanges`,
    },
  };
}

/**
 * The checklist in the guide's order, from the first record to the
 * acknowledged plan. The coherence report, once read, lets the coherence line
 * count its subjects — identical anomalies merged — beside its anomalies.
 */
export function buildLignes(
  etat: EtatEdition,
  coherenceReport: CoherenceReport | null = null,
  phaseCourante: EditionPhase | null = null,
  compte: CompteAccueil = ADMINISTRATEUR,
): LigneEtat[] {
  const lignes = [
    referentiels(etat),
    phase(etat, phaseCourante),
    coherence(etat, coherenceReport),
    collecte(etat),
    ouvertures(etat),
    besoin(etat),
    resolution(etat),
    problemes(etat),
    relecture(etat),
    publication(etat),
    confirmations(etat, compte),
    foire(etat),
  ];
  return compte.lecteur ? lignes.map((ligne) => voir(ligne, voirLigne(ligne))) : lignes;
}

/** The line or item with its link worded « Voir… », when it read as an action. */
function voir<T extends { lien?: LienEtat }>(element: T, libelle: string | null): T {
  return libelle && element.lien ? { ...element, lien: { ...element.lien, libelle } } : element;
}

/** What a lecteur reads on a checklist link that names an action; `null` when it already says « Voir ». */
function voirLigne(ligne: LigneEtat): string | null {
  const query = ligne.lien?.queryParams ?? {};
  switch (ligne.id) {
    case 'referentiels':
      return ligne.statut === 'FAIT' || query['etat']
        ? null
        : $localize`:@@accueil.lecteur.referentiels:Voir les référentiels`;
    case 'collecte':
      return $localize`:@@accueil.lecteur.disponibilites:Voir les disponibilités`;
    case 'resolution':
      return query['onglet'] === 'calculer'
        ? $localize`:@@accueil.lecteur.calcul:Voir le calcul`
        : null;
    case 'relecture':
      return $localize`:@@accueil.lecteur.journees:Voir les journées`;
    case 'publication':
      return ligne.lien?.queryParams
        ? null
        : $localize`:@@accueil.lecteur.publication:Voir la publication`;
    default:
      return null;
  }
}

/** What a lecteur reads on a « À traiter » link that names an action; `null` when it already says « Voir ». */
function voirAujourdhui(item: TodayItem): string | null {
  switch (item.id) {
    case 'declarations':
      return $localize`:@@accueil.lecteur.declarations:Voir les déclarations`;
    case 'echanges':
      return $localize`:@@accueil.lien.foire:Voir les échanges`;
    case 'relecture':
      return $localize`:@@accueil.lecteur.journees:Voir les journées`;
    case 'donnees':
      // With the solve's instant the line already says « Voir les fiches modifiées ».
      return item.lien.route === '/parametres'
        ? null
        : $localize`:@@accueil.lecteur.calcul:Voir le calcul`;
    case 'prevenir':
      return $localize`:@@accueil.lecteur.prevenir:Voir qui prévenir`;
    default:
      return null;
  }
}

export function summarizeLignes(lignes: readonly LigneEtat[]): BilanEtat {
  return {
    faits: lignes.filter((ligne) => ligne.statut === 'FAIT').length,
    attention: lignes.filter((ligne) => ligne.statut === 'ATTENTION').length,
    info: lignes.filter((ligne) => ligne.statut === 'INFO').length,
    aFaire: lignes.filter((ligne) => ligne.statut === 'A_FAIRE').length,
  };
}

/* ------------------------ « À traiter aujourd'hui » ------------------------ */

/** One subject of the box: its sentence, whether it is an alert, and the screen that settles it. */
export interface TodayItem {
  id: string;
  /** The subject in one sentence, its figures included. */
  sentence: string;
  alerte: boolean;
  lien: LienEtat;
}

/** How many dates the « journées à relire » sentence spells out. */
const DAYS_CITED = 4;

function formatDate(iso: string | null): string {
  return iso ? new Date(iso).toLocaleDateString(intlLocale()) : '';
}

/**
 * The subjects of « À traiter aujourd'hui », those with something to say
 * only. Empty means the box is not drawn: « rien à traiter » reads as an
 * absence, not as one more green block.
 */
export function buildToday(etat: EtatEdition, compte: CompteAccueil = ADMINISTRATEUR): TodayItem[] {
  const items = [
    ...requestItems(etat.aTraiter, etat.resolution.resoluLe),
    ...failureItems(etat.aTraiter),
  ]
    // The nightly backup is the instance's, its tab the administrators'.
    .filter((item) => compte.admin || item.id !== 'sauvegarde');
  return compte.lecteur ? items.map((item) => voir(item, voirAujourdhui(item))) : items;
}

/** What waits on the organiser: declarations, swaps, days to read, the silent, a stale solve. */
function requestItems(bloc: EtatEdition['aTraiter'], resoluLe: string | null): TodayItem[] {
  const items: TodayItem[] = [];
  if (bloc.declarationsEnAttente > 0) {
    const count = bloc.declarationsEnAttente;
    const depuis = formatDate(bloc.plusAncienneDeclaration);
    items.push({
      id: 'declarations',
      sentence: depuis
        ? $localize`:@@accueil.aTraiter.declarations:${count}:count: déclaration(s) de disponibilité à appliquer ou refuser, la plus ancienne reçue le ${depuis}:date:`
        : $localize`:@@accueil.aTraiter.declarationsSansDate:${count}:count: déclaration(s) de disponibilité à appliquer ou refuser`,
      alerte: false,
      lien: {
        route: '/animateurs',
        // The pending ones only, the oldest first: the declarations this line counts.
        queryParams: { onglet: 'disponibilites', statut: 'en-attente' },
        libelle: $localize`:@@accueil.aTraiter.lien.declarations:Traiter les déclarations`,
      },
    });
  }
  if (bloc.echangesAArbitrer > 0) {
    const count = bloc.echangesAArbitrer;
    const overdue = bloc.echangesEnAlerte;
    const threshold = bloc.seuilAncienneteJours;
    items.push({
      id: 'echanges',
      sentence:
        overdue > 0
          ? $localize`:@@accueil.aTraiter.echangesAnciens:${count}:count: demande(s) d'échange à arbitrer, dont ${overdue}:anciennes: en attente depuis plus de ${threshold}:seuil: jour(s)`
          : $localize`:@@accueil.aTraiter.echanges:${count}:count: demande(s) d'échange à arbitrer`,
      alerte: overdue > 0,
      lien: {
        route: '/echanges',
        // The requests to arbitrate only, the longest waiting first: the ones this line counts.
        queryParams: { statut: 'a-arbitrer' },
        libelle: $localize`:@@accueil.aTraiter.lien.echanges:Arbitrer les échanges`,
      },
    });
  }
  if (bloc.journeesNonRelues.length > 0) {
    const count = bloc.journeesNonRelues.length;
    const horizon = bloc.horizonJours;
    const cited = bloc.journeesNonRelues.slice(0, DAYS_CITED).map(libelleJour);
    const dates = cited.join(', ') + (count > DAYS_CITED ? '…' : '');
    const first = bloc.journeesNonRelues[0];
    const firstLabel = libelleJour(first);
    items.push({
      id: 'relecture',
      sentence: $localize`:@@accueil.aTraiter.relecture:${count}:count: journée(s) à relire dans les ${horizon}:horizon: prochains jours : ${dates}:dates:`,
      alerte: false,
      lien: {
        route: '/journee',
        queryParams: { date: first },
        libelle: $localize`:@@accueil.aTraiter.lien.relecture:Relire le ${firstLabel}:jour:`,
      },
    });
  }
  if (bloc.silencieuxARelancer > 0) {
    const count = bloc.silencieuxARelancer;
    const jours = bloc.silenceJours;
    items.push({
      id: 'silencieux',
      sentence: $localize`:@@accueil.aTraiter.silencieux:${count}:count: personne(s) sans réponse depuis plus de ${jours}:jours: jour(s), jamais relancée(s)`,
      alerte: false,
      lien: {
        route: '/animateurs',
        // The filter the Animateurs page reads from its address (issue #504),
        // narrowed to the never reminded: the people this line counts.
        queryParams: { silence: String(jours), relance: 'jamais' },
        libelle: $localize`:@@accueil.aTraiter.lien.silencieux:Voir qui relancer`,
      },
    });
  }
  if (bloc.donneesModifiees) {
    items.push({
      id: 'donnees',
      sentence: $localize`:@@accueil.aTraiter.donnees:Des données ont changé depuis le dernier calcul`,
      alerte: false,
      // Which fiches moved since that solve, when its instant is known; Calculer otherwise.
      lien: resoluLe
        ? {
            route: '/parametres',
            queryParams: { onglet: 'historique', depuis: resoluLe, vue: 'fiches' },
            libelle: $localize`:@@accueil.aTraiter.lien.donneesFiches:Voir les fiches modifiées`,
          }
        : {
            route: '/journee',
            queryParams: { onglet: 'calculer' },
            libelle: $localize`:@@accueil.aTraiter.lien.donnees:Ouvrir Calculer`,
          },
    });
  }
  return items;
}

/** What failed or did not leave: the backup, the night's sends, then who to warn. */
function failureItems(bloc: EtatEdition['aTraiter']): TodayItem[] {
  const items: TodayItem[] = [];
  if (bloc.sauvegardeEnEchec) {
    const quand = formatInstant(bloc.sauvegardeEchecLe);
    items.push({
      id: 'sauvegarde',
      sentence: quand
        ? $localize`:@@accueil.aTraiter.sauvegarde:La sauvegarde de nuit a échoué le ${quand}:date:`
        : $localize`:@@accueil.aTraiter.sauvegardeSansDate:La dernière sauvegarde de nuit a échoué`,
      alerte: true,
      lien: {
        route: '/parametres',
        queryParams: { onglet: 'instance' },
        libelle: $localize`:@@accueil.aTraiter.lien.sauvegarde:Paramètres › Instance`,
      },
    });
  }
  if (bloc.rappelsNonEnvoyes > 0) {
    const count = bloc.rappelsNonEnvoyes;
    items.push({
      id: 'rappels',
      sentence: $localize`:@@accueil.aTraiter.rappels:${count}:count: rappel(s) de la veille non envoyé(s), faute d'adresse : à prévenir à la main`,
      alerte: true,
      lien: {
        route: '/',
        queryParams: { type: 'alertes' },
        fragment: 'a-traiter',
        libelle: $localize`:@@accueil.aTraiter.lien.alertesNuit:Voir qui`,
      },
    });
  }
  if (bloc.relancesNonEnvoyees > 0) {
    const count = bloc.relancesNonEnvoyees;
    items.push({
      id: 'relances',
      sentence: $localize`:@@accueil.aTraiter.relances:${count}:count: relance(s) non partie(s) depuis la publication`,
      alerte: true,
      lien: {
        route: '/',
        queryParams: { type: 'alertes' },
        fragment: 'a-traiter',
        libelle: $localize`:@@accueil.aTraiter.lien.alertesNuit:Voir qui`,
      },
    });
  }
  if (bloc.envoisEnEchec > 0) {
    const count = bloc.envoisEnEchec;
    items.push({
      id: 'envois',
      sentence: $localize`:@@accueil.aTraiter.envois:${count}:count: personne(s) sans leur planning : l'envoi a échoué`,
      alerte: true,
      lien: {
        // The rows Diffuser lists under this filter are the ones counted.
        route: '/publication',
        queryParams: { filtre: 'echec' },
        libelle: $localize`:@@accueil.lien.publication.echecs:Voir les envois en échec`,
      },
    });
  }
  if (bloc.personnesAPrevenir > 0) {
    const count = bloc.personnesAPrevenir;
    items.push({
      id: 'prevenir',
      sentence: $localize`:@@accueil.aTraiter.prevenir:${count}:count: personne(s) à prévenir d'un planning qui a changé`,
      alerte: false,
      lien: {
        route: '/publication',
        libelle: $localize`:@@accueil.aTraiter.lien.prevenir:Publier`,
      },
    });
  }
  return items;
}

/* ------------------------------ The day under way ----------------------------- */

/** The event's first line: « Aujourd'hui — J5 · 60 stands ouverts · … », or nothing outside the event. */
export function buildJour(etat: EtatEdition): string | null {
  const jour = etat.evenement.jour;
  if (etat.evenement.phase !== 'EVENEMENT' || jour === null) {
    return null;
  }
  const { numero, standsOuverts, placesVides, absents, echangesAArbitrer } = jour;
  return $localize`:@@accueil.jour.ligne:Aujourd'hui — J${numero}:numero: · ${standsOuverts}:stands: stand(s) ouvert(s) · ${placesVides}:places: siège(s) vide(s) · ${absents}:absents: absent(s) · ${echangesAArbitrer}:echanges: échange(s) à arbitrer`;
}

/** An edition with nothing entered yet: the page offers three ways to start instead of the checklist. */
export function isEmptyEdition(etat: EtatEdition): boolean {
  const { stands, animateurs, creneaux } = etat.referentiels;
  return stands === 0 && animateurs === 0 && creneaux === 0;
}
