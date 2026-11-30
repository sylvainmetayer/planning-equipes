// Wording of the publication block (`/api/planning/publication`, issue #245).
//
// The count is a piece of pending work, not a warning: it names how many
// people are waiting to be told, goes to zero once they have been, and stays
// there. Kept apart from the component so the sentences can be pinned down
// without a DOM.

import type { ApercuPublication, PlannedPublicationView, RapportPublication } from './models';

/**
 * The button's own label, count included: « Publier — 3 personnes concernées ».
 * With nobody concerned it says so instead of inviting a click that would be
 * refused server-side.
 */
export function libellePublier(apercu: ApercuPublication | null): string {
  if (!apercu || apercu.nombreConcernes === 0) {
    return $localize`:@@publication.bouton.rien:Tout le monde est à jour`;
  }
  return apercu.nombreConcernes === 1
    ? $localize`:@@publication.bouton.une:Publier — 1 personne concernée`
    : $localize`:@@publication.bouton.plusieurs:Publier — ${apercu.nombreConcernes}:count: personnes concernées`;
}

/**
 * Why the button is unavailable, in one sentence — or an empty string when it
 * is available. A disabled control that does not say why is a dead end.
 */
export function raisonIndisponible(apercu: ApercuPublication | null): string {
  if (!apercu) {
    return '';
  }
  if (apercu.solveEnCours) {
    return $localize`:@@publication.bloque.solve:Un calcul est en cours sur cette édition : la publication est suspendue pendant le calcul, elle figerait un plan sur le point d'être réécrit.`;
  }
  if (apercu.planVide) {
    return $localize`:@@publication.bloque.vide:Aucun planning enregistré à publier.`;
  }
  return '';
}

/**
 * « Jamais publié » or the date of the last publication, as a plain fact.
 * Takes anything carrying the date — the publication preview of the Solveur
 * page, the confirmation synthesis of the Animateurs page — so both screens
 * word it the same way.
 */
export function libelleDernierePublication(
  apercu: Pick<ApercuPublication, 'dernierePublicationLe'> | null,
  locale: string,
): string {
  if (!apercu?.dernierePublicationLe) {
    return $localize`:@@publication.derniere.jamais:Jamais publié`;
  }
  const quand = new Date(apercu.dernierePublicationLe).toLocaleString(locale, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });
  return $localize`:@@publication.derniere.le:Dernière publication le ${quand}:quand:`;
}

/**
 * Folds a publication report into a one-line title plus optional details
 * naming who was skipped (no address) or failed — the admin acts on names,
 * not counts.
 */
export function resumePublication(rapport: RapportPublication): {
  titre: string;
  details?: string;
} {
  if (rapport.envoiLance) {
    return {
      titre: $localize`:@@publication.resume.lance:Envoi lancé : les messages partent en arrière-plan ; suivez-le dans Diffuser › Envoyer.`,
    };
  }
  const titre = $localize`:@@publication.resume.succes:Planning publié — ${rapport.envoyes}:count: personne(s) prévenue(s)`;
  const details: string[] = [];
  if (rapport.sansEmail.length > 0) {
    details.push(
      $localize`:@@publication.resume.sansEmail:Sans adresse e-mail : ${rapport.sansEmail.join(', ')}:noms:`,
    );
  }
  if (rapport.echecs.length > 0) {
    details.push(
      $localize`:@@publication.resume.echecs:Échec de l'envoi : ${rapport.echecs.join(', ')}:noms:`,
    );
  }
  // Said in the same breath as the sends, and not as a warning: deferring
  // somebody is a decision the admin just took, and what they need back is the
  // confirmation that nothing was lost by taking it.
  if (rapport.differes.length > 0) {
    details.push(
      $localize`:@@publication.resume.differes:Non prévenu(s), à reprendre à la prochaine publication : ${rapport.differes.join(', ')}:noms:`,
    );
  }
  return { titre, details: details.length > 0 ? details.join(' — ') : undefined };
}

/** An instant read in the instance's zone, with the zone's name beside it: « 12/12/2026 09:00 (Europe/Paris) ». */
export function plannedHour(instant: string, zone: string, locale: string): string {
  const quand = new Date(instant).toLocaleString(locale, {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone: zone,
  });
  return `${quand} (${zone})`;
}

/**
 * Where the planned send stands, in one sentence the Diffuser screen shows
 * twice — above the button and over the table of the sends. Empty when there
 * never was one.
 */
export function plannedSentence(view: PlannedPublicationView | null, locale: string): string {
  const planned = view?.planifiee;
  if (!view || !planned) {
    return '';
  }
  const quand = plannedHour(planned.envoyerLe, view.fuseau, locale);
  switch (planned.etat) {
    case 'EN_ATTENTE':
    case 'EN_COURS':
      return $localize`:@@publication.planifiee.attente:Messages planifiés pour le ${quand}:quand:. Le plan est déjà publié ; les messages partent au premier passage horaire qui suit, avec le plan en vigueur alors.`;
    case 'ENVOYEE': {
      const envoyes = planned.envoyes ?? 0;
      return $localize`:@@publication.planifiee.envoyee:Envoi planifié pour le ${quand}:quand: effectué : ${envoyes}:count: personne(s) jointe(s).`;
    }
    case 'ANNULEE':
      return $localize`:@@publication.planifiee.annulee:Envoi planifié pour le ${quand}:quand: annulé : personne n'a été écrit.`;
    case 'MANQUEE':
      return $localize`:@@publication.planifiee.manquee:Envoi planifié pour le ${quand}:quand: manqué : le serveur était arrêté depuis plus de 12 h. Rien n'est parti.`;
    case 'EDITION_INACTIVE':
      return $localize`:@@publication.planifiee.inactive:Envoi planifié pour le ${quand}:quand: annulé : l'édition n'était plus active.`;
    case 'SANS_OBJET':
      return $localize`:@@publication.planifiee.sansObjet:Envoi planifié pour le ${quand}:quand: sans objet : tout le monde avait déjà été prévenu.`;
  }
}
