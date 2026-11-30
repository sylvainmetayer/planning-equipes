// What a session opens — shared by the login page and the interface that reads it.

import { StatutSession } from './models';

/** The role that opens everything, the instance's settings included. */
export const ROLE_ADMIN = 'admin';

/** The role that opens the editions its rights name, and nothing of the instance. */
export const ROLE_ORGANISATEUR = 'organisateur';

/** The role that reads the published shifts of its own stands, and nothing else. */
export const ROLE_RESPONSABLE = 'responsable_stand';

/** The role that reads one edition's compliance report, and nothing else. */
export const ROLE_RH = 'rh';

/** The role that sees what an organiser sees in its editions and changes nothing (ADR 0099). */
export const ROLE_LECTEUR = 'lecteur';

/** True when someone is signed in but no role of the application opens anything for them. */
export function signedInWithoutAccess(statut: StatutSession): boolean {
  return (
    statut.authentifie &&
    !statut.roles.includes(ROLE_ADMIN) &&
    !statut.roles.includes(ROLE_ORGANISATEUR) &&
    !statut.roles.includes(ROLE_LECTEUR) &&
    !statut.roles.includes(ROLE_RESPONSABLE) &&
    !statut.roles.includes(ROLE_RH)
  );
}

/** True for a person whose only door is « Mon stand »: none of the administration's. */
export function responsableOnly(statut: StatutSession): boolean {
  return (
    statut.authentifie &&
    statut.roles.includes(ROLE_RESPONSABLE) &&
    !statut.roles.includes(ROLE_ADMIN) &&
    !statut.roles.includes(ROLE_ORGANISATEUR) &&
    !statut.roles.includes(ROLE_LECTEUR)
  );
}

/** True for a person whose only door is the compliance report: none of the administration's, no stand. */
export function rhOnly(statut: StatutSession): boolean {
  return (
    statut.authentifie &&
    statut.roles.includes(ROLE_RH) &&
    !statut.roles.includes(ROLE_ADMIN) &&
    !statut.roles.includes(ROLE_ORGANISATEUR) &&
    !statut.roles.includes(ROLE_LECTEUR) &&
    !statut.roles.includes(ROLE_RESPONSABLE)
  );
}

/**
 * True while the edition this browser works in is only read by the session: the server says so per edition
 * (a lecteur right there, no organiser one), so an account reading one edition and organising another writes
 * in the second. It only hides the actions; the server refuses every write (403).
 */
export function lectureSeule(statut: StatutSession | null): boolean {
  return statut?.lectureSeule ?? false;
}

/** What a page reserved to the administrators says to anybody else, instead of failing call by call. */
export function reserveAuxAdministrateurs(): string {
  return $localize`:@@session.reserveAdmin:Cette page est réservée aux administrateurs de l'instance : demandez à l'un d'eux.`;
}

/**
 * The role the session holds on the edition this browser works in, as the account menu says it; `null`
 * for a session no role of the administration opens.
 */
export function roleSurEdition(statut: StatutSession | null): string | null {
  if (statut === null) {
    return null;
  }
  if (statut.roles.includes(ROLE_ADMIN)) {
    return $localize`:@@session.role.admin:Administrateur`;
  }
  if (statut.lectureSeule) {
    return $localize`:@@session.role.lecteur:Lecteur`;
  }
  return statut.roles.includes(ROLE_ORGANISATEUR)
    ? $localize`:@@session.role.organisateur:Organisateur`
    : null;
}
