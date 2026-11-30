// The step marks of the menu: five entries — Préparer, Planning, Diagnostic,
// Diffuser, Aujourd'hui — each with done, under way or to do, read from the
// states the server already gives the home checklist (`EtatEdition`), never
// judged again here. Pure, called at runtime so `$localize` resolves after the
// catalog is loaded.

import { EtatEdition, StatutEtat } from '../core/models';

export type EtatPastille = 'fait' | 'en-cours' | 'a-faire';

export interface PastilleEtape {
  etat: EtatPastille;
  /** A few characters beside the mark when they help (« 3/14 »), else empty. */
  texte: string;
  /** What follows the entry's name for a screen reader: « en cours, 3 journées relues sur 14 ». */
  description: string;
}

/** The server's state of a block: « pour information » and « à vérifier » both still move. */
function depuisStatut(statut: StatutEtat): EtatPastille {
  return statut === 'FAIT' ? 'fait' : statut === 'A_FAIRE' ? 'a-faire' : 'en-cours';
}

export function etatPastilleLabel(etat: EtatPastille): string {
  switch (etat) {
    case 'fait':
      return $localize`:@@nav.pastille.fait:fait`;
    case 'en-cours':
      return $localize`:@@nav.pastille.enCours:en cours`;
    case 'a-faire':
      return $localize`:@@nav.pastille.aFaire:à faire`;
  }
}

function pastille(etat: EtatPastille, texte = '', detail = ''): PastilleEtape {
  const label = etatPastilleLabel(etat);
  return { etat, texte, description: detail ? `${label}, ${detail}` : label };
}

/** The marks by menu entry id (`nav-groups.ts`); an entry absent from it carries none. */
export function pastillesEtapes(etat: EtatEdition): Record<string, PastilleEtape> {
  const { relecture, problemes, publication, evenement } = etat;

  const lu = relecture.journeesValidees;
  const total = relecture.journees;
  // The count only once there is a plan to read: « 0/14 » before any solve says nothing.
  const planning =
    !etat.resolution.resolue || total === 0
      ? pastille(depuisStatut(relecture.statut))
      : pastille(
          depuisStatut(relecture.statut),
          $localize`:@@nav.pastille.planning.texte:${lu}:lu:/${total}:total: relues`,
          $localize`:@@nav.pastille.planning.detail:${lu}:lu: journée(s) relue(s) sur ${total}:total:`,
        );

  // Nothing blocking is the step done: a real plan always carries warnings.
  const bloquants = problemes.bloquants;
  const diagnostic =
    problemes.statut === 'A_FAIRE'
      ? pastille('a-faire')
      : problemes.statut === 'ATTENTION'
        ? bloquants > 0
          ? pastille(
              'en-cours',
              String(bloquants),
              $localize`:@@nav.pastille.diagnostic.detail:${bloquants}:count: problème(s) bloquant(s)`,
            )
          : pastille(
              'en-cours',
              '',
              $localize`:@@nav.pastille.diagnostic.nonMesure:règles non analysées`,
            )
        : pastille('fait');

  const aPrevenir = publication.personnesAPrevenir;
  const diffuser =
    publication.statut === 'ATTENTION' && aPrevenir > 0
      ? pastille(
          'en-cours',
          String(aPrevenir),
          $localize`:@@nav.pastille.diffuser.detail:${aPrevenir}:count: personne(s) à prévenir`,
        )
      : pastille(depuisStatut(publication.statut));

  const numero = evenement.jour?.numero ?? null;
  const aujourdhui =
    evenement.phase === 'APRES'
      ? pastille('fait')
      : evenement.phase === 'EVENEMENT'
        ? numero === null
          ? pastille('en-cours')
          : pastille(
              'en-cours',
              $localize`:@@nav.pastille.aujourdhui.texte:J${numero}:numero:`,
              $localize`:@@nav.pastille.aujourdhui.detail:jour ${numero}:numero: de l'événement`,
            )
        : pastille('a-faire');

  return {
    preparer: pastille(depuisStatut(etat.referentiels.statut)),
    planning,
    diagnostic,
    diffuser,
    aujourdhui,
  };
}

/** The mark's shape, so the state reads without its colour. */
export function iconePastille(etat: EtatPastille): string {
  switch (etat) {
    case 'fait':
      return 'check_circle';
    case 'en-cours':
      return 'timelapse';
    case 'a-faire':
      return 'radio_button_unchecked';
  }
}
