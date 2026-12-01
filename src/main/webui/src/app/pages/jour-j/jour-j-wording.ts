// What the event-day screen says, kept out of the component so the sentences
// are pinned down without a DOM — the convention `publication.ts` and
// `affectation-explanation-rules.ts` already follow.
//
// Everything here is a pure function of what the server answered. The screen is
// read standing up, on a phone, while somebody is waiting: each sentence has to
// be true and short, and none of them may imply more than the server said.

import type {
  AnimateurAffecte,
  PersonSeat,
  CreneauJourJ,
  EtatJourJ,
  MuralAlert,
  PosteAPourvoir,
  SuggestionReparation,
  SuggestionsReparation,
} from '../../core/models';
import { parseDateKey } from '../../core/date-utils';
import { intlLocale } from '../../core/locale';
import { formatHeure } from '../../core/time-of-day';

/**
 * `2026-07-09T01:00:00` → `01:00`. The reference moment is a full instant, since
 * a journée running past midnight ends on the next calendar date; what the
 * operator needs off it is the time of day.
 */
export function heureDe(instant: string | null | undefined): string {
  return instant ? formatHeure(instant.split('T')[1]) : '';
}

/** `14:00 – 18:00`, the one label every row of this screen is anchored on. */
export function plage(debut: string | null | undefined, fin: string | null | undefined): string {
  return `${formatHeure(debut)} – ${formatHeure(fin)}`;
}

/**
 * How much of the journée is still ahead: « 3 créneaux restants sur 8 ». States
 * the denominator on purpose — "3 remaining" alone reads as "3 in total" at a
 * glance, and the whole screen is about what is left rather than what was.
 *
 * A journée with no timeslot at all is not a finished one, and saying so would
 * be a lie the operator acts on: it gets its own sentence.
 */
export function resumeDuJour(etat: EtatJourJ | null): string {
  if (!etat) {
    return '';
  }
  if (etat.creneauxDuJour === 0) {
    return $localize`:@@jourJ.resume.vide:Aucun créneau n'est programmé ce jour-là : il n'y a pas de journée à couvrir.`;
  }
  const restants = etat.creneauxRestants.length;
  if (restants === 0) {
    return $localize`:@@jourJ.resume.termine:La journée est terminée : plus aucun créneau à couvrir.`;
  }
  if (restants === 1) {
    return $localize`:@@jourJ.resume.restant:Dernier créneau sur ${etat.creneauxDuJour}:total:, à partir de ${heureDe(etat.maintenant)}:heure: (heure du serveur)`;
  }
  return $localize`:@@jourJ.resume.restants:${restants}:restants: créneaux restants sur ${etat.creneauxDuJour}:total:, à partir de ${heureDe(etat.maintenant)}:heure: (heure du serveur)`;
}

/**
 * « J5 · 60 stands ouverts · 2 vacations restantes »: the day at a glance, as
 * the header of Aujourd'hui states it. The rank is left out before the event
 * (a day before the first one has none).
 */
export function dayHeader(etat: EtatJourJ | null): string {
  if (!etat) {
    return '';
  }
  const stands =
    etat.standsOuverts === 1
      ? $localize`:@@aujourdhui.entete.stand:1 stand ouvert`
      : $localize`:@@aujourdhui.entete.stands:${etat.standsOuverts}:count: stands ouverts`;
  const restants = etat.creneauxRestants.length;
  const vacations =
    restants === 1
      ? $localize`:@@aujourdhui.entete.vacation:1 vacation restante`
      : $localize`:@@aujourdhui.entete.vacations:${restants}:count: vacations restantes`;
  const parties =
    etat.jourNumero > 0 ? [`J${etat.jourNumero}`, stands, vacations] : [stands, vacations];
  return parties.join(' · ');
}

/** One counter of the header of Aujourd'hui that is not zero: a link to where it is dealt with. */
export interface DayCounter {
  libelle: string;
  /** A section of this very page… */
  section?: string;
  /** …or another screen. */
  lien?: string;
}

/**
 * The counters of the header: those that count something, each a control; the
 * zeros folded into one sentence, « Rien à signaler : aucun absent, … », so a
 * calm day reads in one line on a phone rather than five buttons saying zero.
 */
export interface DayCounters {
  actifs: DayCounter[];
  /** Empty when every counter counts something. */
  calme: string;
}

/** « 3 absents », « 1 place vide nouvelle »…: singular and plural said whole, never « (s) ». */
export function dayCounters(etat: EtatJourJ, nouvelles: number, connues: number): DayCounters {
  const missing = etat.absences.length;
  const echanges = etat.echangesAArbitrer;
  const aPrevenir = etat.aPrevenir.length;
  const late = etat.signalements.filter((each) => each.delayMinutes).length;
  const manques = etat.manques.length;
  const all: {
    count: number;
    none: () => string;
    some: () => string;
    at: Omit<DayCounter, 'libelle'>;
  }[] = [
    {
      count: missing,
      none: () => $localize`:@@aujourdhui.compteur.absents.aucun:aucun absent`,
      some: () =>
        missing === 1
          ? $localize`:@@aujourdhui.compteur.absents.un:1 absent`
          : $localize`:@@aujourdhui.compteur.absents:${missing}:count: absents`,
      at: { section: 'aujourdhui-absences' },
    },
    {
      count: late,
      none: () => $localize`:@@aujourdhui.compteur.retards.aucun:aucun retard annoncé`,
      some: () =>
        late === 1
          ? $localize`:@@aujourdhui.compteur.retards.un:1 retard annoncé`
          : $localize`:@@aujourdhui.compteur.retards:${late}:count: retards annoncés`,
      at: { section: 'aujourdhui-retards' },
    },
    {
      count: manques,
      none: () => $localize`:@@aujourdhui.compteur.manques.aucun:aucun manque signalé`,
      some: () =>
        manques === 1
          ? $localize`:@@aujourdhui.compteur.manques.un:1 manque signalé par un stand`
          : $localize`:@@aujourdhui.compteur.manques:${manques}:count: manques signalés par des stands`,
      at: { section: 'aujourdhui-retards' },
    },
    {
      count: nouvelles,
      none: () => $localize`:@@aujourdhui.compteur.nouvelles.aucune:aucun siège vide nouveau`,
      some: () =>
        nouvelles === 1
          ? $localize`:@@aujourdhui.compteur.nouvelles.une:1 siège vide nouveau`
          : $localize`:@@aujourdhui.compteur.nouvelles:${nouvelles}:count: sièges vides nouveaux`,
      at: { section: 'aujourdhui-nouveau' },
    },
    {
      count: connues,
      none: () => $localize`:@@aujourdhui.compteur.connues.aucune:aucun siège vide connu`,
      some: () =>
        connues === 1
          ? $localize`:@@aujourdhui.compteur.connues.une:1 siège vide connu`
          : $localize`:@@aujourdhui.compteur.connues:${connues}:count: sièges vides connus`,
      at: { section: 'aujourdhui-connues' },
    },
    {
      count: echanges,
      none: () => $localize`:@@aujourdhui.compteur.echanges.aucun:aucun échange à arbitrer`,
      some: () =>
        echanges === 1
          ? $localize`:@@aujourdhui.compteur.echanges.un:1 échange à arbitrer`
          : $localize`:@@aujourdhui.compteur.echanges:${echanges}:count: échanges à arbitrer`,
      at: { lien: '/echanges' },
    },
    {
      count: aPrevenir,
      none: () => $localize`:@@aujourdhui.compteur.aPrevenir.aucun:personne à prévenir`,
      some: () =>
        aPrevenir === 1
          ? $localize`:@@aujourdhui.compteur.aPrevenir.un:1 personne à prévenir`
          : $localize`:@@aujourdhui.compteur.aPrevenir:${aPrevenir}:count: personnes à prévenir`,
      at: { lien: '/publication' },
    },
  ];
  const zeros = all.filter((counter) => counter.count === 0).map((counter) => counter.none());
  const liste = zeros.join(', ');
  const actifs = all
    .filter((counter) => counter.count > 0)
    .map((counter) => ({ ...counter.at, libelle: counter.some() }));
  // Beside a counter that counts something, « Rien à signaler » would contradict it.
  const calme =
    zeros.length === 0
      ? ''
      : actifs.length === 0
        ? $localize`:@@aujourdhui.compteur.rien:Rien à signaler : ${liste}:liste:`
        : $localize`:@@aujourdhui.compteur.rienDautre:Rien d'autre à signaler : ${liste}:liste:`;
  return { actifs, calme };
}

/** « 15 h 00 » from `15:00` or `15:00:00`: the interface's own way to say an hour. */
export function timeInWords(time: string): string {
  const [h, m] = time.split(':');
  return $localize`:@@aujourdhui.heure:${h}:h: h ${m}:m:`;
}

/**
 * « mardi 10 août, 15 h 00 »: the server's day and hour in words, the clock
 * the whole screen is read against — never the phone's.
 */
export function dateLongue(etat: EtatJourJ | null): string {
  if (!etat) {
    return '';
  }
  const jour = parseDateKey(etat.date).toLocaleDateString(intlLocale(), {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });
  const [h, m] = heureDe(etat.maintenant).split(':');
  return h && m ? $localize`:@@aujourdhui.dateLongue:${jour}:jour:, ${h}:h: h ${m}:m:` : jour;
}

/**
 * What is left unpublished, said where the replacement was made: « Prévenir
 * les N personnes » publishes to them and nobody else. Empty when nothing
 * differs from what was sent.
 */
export function prevenirLibelle(nombre: number): string {
  if (nombre === 0) {
    return '';
  }
  return nombre === 1
    ? $localize`:@@aujourdhui.prevenir.une:Prévenir la personne concernée`
    : $localize`:@@aujourdhui.prevenir.plusieurs:Prévenir les ${nombre}:count: personnes`;
}

/** The sentence above that button: what still differs from the plan sent. */
export function nonPublieLibelle(nombre: number): string {
  if (nombre === 0) {
    return $localize`:@@aujourdhui.nonPublie.aucun:Tout le monde a reçu la dernière version de son planning.`;
  }
  return nombre === 1
    ? $localize`:@@aujourdhui.nonPublie.une:1 personne a un planning différent de celui qu'elle a reçu.`
    : $localize`:@@aujourdhui.nonPublie.plusieurs:${nombre}:count: personnes ont un planning différent de celui qu'elles ont reçu.`;
}

/** One person found by the search: named, reachable, and what marking them absent frees. */
export interface PersonneTrouvee {
  animateurId: string;
  nomAffiche: string;
  telephone: string | null;
  /** Seats held over the remaining timeslots, 0 for somebody not on duty. */
  postesRestants: number;
  absent: boolean;
  /** The seat under way, or the next one; `null` when none is left today. */
  prochainPoste: PersonSeat | null;
}

/**
 * Where somebody is, or goes next: « En ce moment : Stand · Lieu · jusqu'à 18:00 »,
 * « Ensuite : Stand · Lieu · 14:00 – 18:00 », or the sentence saying nothing is left.
 */
export function positionPersonne(poste: PersonSeat | null): string {
  if (!poste) {
    return $localize`:@@aujourdhui.position.aucun:Rien de prévu pour la suite de la journée`;
  }
  const lieu = poste.lieu ? ` · ${poste.lieu}` : '';
  return poste.enCours
    ? $localize`:@@aujourdhui.position.enCours:En ce moment : ${poste.standNom}:stand:${lieu}:lieu: · jusqu'à ${formatHeure(poste.heureFin)}:heure:`
    : $localize`:@@aujourdhui.position.ensuite:Ensuite : ${poste.standNom}:stand:${lieu}:lieu: · ${plage(poste.heureDebut, poste.heureFin)}:heures:`;
}

/** Lower case, accents dropped: « Hélène » is found by « helene ». */
function plie(haystack: string): string {
  return haystack
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toLowerCase();
}

/**
 * The search of Aujourd'hui: every word typed must appear in the name, the id
 * or the phone number — the one a missed call shows, typed with or without
 * its spaces. Nothing below two characters — a single letter matches half the roster
 * and the list would be the 86 buttons this search replaced. At most
 * {@link RESULTATS_MAX} people, on duty first.
 */
export function searchPeople(etat: EtatJourJ | null, requete: string): PersonneTrouvee[] {
  const mots = plie(requete.trim()).split(/\s+/).filter(Boolean);
  if (!etat || mots.join('').length < 2) {
    return [];
  }
  const onDuty = new Map(
    etat.animateursDeService.map((animateur) => [animateur.animateurId, animateur]),
  );
  return etat.animateurs
    .filter((animateur) => {
      const telephone = animateur.telephone ?? '';
      const haystack = plie(
        `${animateur.nomAffiche} ${animateur.animateurId} ${telephone} ${telephone.replace(/\D/g, '')}`,
      );
      return mots.every((mot) => haystack.includes(mot));
    })
    .map((animateur) => ({
      animateurId: animateur.animateurId,
      nomAffiche: animateur.nomAffiche,
      telephone: animateur.telephone,
      postesRestants: onDuty.get(animateur.animateurId)?.postesRestants ?? 0,
      absent: onDuty.get(animateur.animateurId)?.absent ?? false,
      prochainPoste: onDuty.get(animateur.animateurId)?.prochainPoste ?? null,
    }))
    .sort(
      (gauche, droite) =>
        Number(droite.postesRestants > 0) - Number(gauche.postesRestants > 0) ||
        gauche.nomAffiche.localeCompare(droite.nomAffiche),
    )
    .slice(0, RESULTATS_MAX);
}

/** How many people the search lists at most: a phone screen, not a roster. */
export const RESULTATS_MAX = 8;

/** The wall display's alert, worded for Aujourd'hui — the same calculation, read on a phone. */
export function alerteLibelle(alerte: MuralAlert): string {
  const bornes = plage(heureDe(alerte.start), heureDe(alerte.end));
  switch (alerte.type) {
    case 'NEW_EMPTY_SEATS':
      return $localize`:@@aujourdhui.alerte.nouveaux:${alerte.standNom}:stand: · ${bornes}:bornes: : ${alerte.count}:count: siège(s) vide(s) depuis ce matin`;
    case 'STARTING_SOON':
      return $localize`:@@aujourdhui.alerte.bientot:${alerte.standNom}:stand: · commence à ${heureDe(alerte.start)}:heure: avec ${alerte.count}:count: siège(s) vide(s)`;
    case 'BREAK_WITHOUT_RELAY':
      return $localize`:@@aujourdhui.alerte.pause:${alerte.standNom}:stand: · pause de ${alerte.nom ?? ''}:nom: sans relais, ${bornes}:bornes:`;
  }
}

/** « 2 créneaux restants » under a name, so the tap target says what it costs. */
export function chargeRestante(animateur: Pick<AnimateurAffecte, 'postesRestants'>): string {
  if (animateur.postesRestants === 0) {
    return $localize`:@@aujourdhui.charge.aucune:Pas de service sur les créneaux restants`;
  }
  return animateur.postesRestants === 1
    ? $localize`:@@jourJ.charge.un:1 créneau restant`
    : $localize`:@@jourJ.charge.plusieurs:${animateur.postesRestants}:count: créneaux restants`;
}

/**
 * What the suggestion list is, said in full: the assistant stops at its
 * plafond, and a truncated list presented bare reads as "there is nobody else".
 * Always states the two counts when they differ, and says nothing when they do
 * not — a caveat that shows every time stops being read. The count is of every
 * candidate simulated so far, « Chercher plus loin » included.
 */
export function suggestionsScope(suggestions: SuggestionsReparation | null): string {
  if (!suggestions) {
    return '';
  }
  const vus = candidatesSeen(suggestions);
  if (vus >= suggestions.candidatsEligibles) {
    return $localize`:@@jourJ.suggestions.exhaustif:Tous les candidats éligibles (${suggestions.candidatsEligibles}:eligibles:) ont été évalués.`;
  }
  return $localize`:@@jourJ.suggestions.tronque:Les ${vus}:evalues: premiers candidats éligibles sur ${suggestions.candidatsEligibles}:eligibles: ont été évalués : la liste est la meilleure de ce qui a été vu, pas tout le vivier.`;
}

/** Nobody viable, said as a result rather than as an empty list. */
export function aucuneSuggestion(suggestions: SuggestionsReparation | null): boolean {
  return suggestions !== null && suggestions.suggestions.length === 0;
}

/**
 * How many candidates « Chercher plus loin » asks for at once: the server's
 * ceiling (`SUGGESTIONS_PLAFOND_MAX`). The first search stays at the default
 * twenty — it is the one that has to answer fast —; the ones after it are
 * asked for because the first found nobody.
 */
export const SEARCH_FURTHER_CAP = 100;

/** How many eligible candidates the searches on this seat have simulated, from the first one. */
export function candidatesSeen(suggestions: SuggestionsReparation): number {
  return suggestions.depuis + suggestions.candidatsEvalues;
}

/** Whether eligible candidates remain that no search on this seat has simulated. */
export function hasUnseenCandidates(suggestions: SuggestionsReparation | null): boolean {
  return suggestions !== null && candidatesSeen(suggestions) < suggestions.candidatsEligibles;
}

/** The next batch: from where the searches stopped, as many as the server allows at once. */
export function nextBatch(suggestions: SuggestionsReparation): {
  depuis: number;
  plafond: number;
} {
  return { depuis: candidatesSeen(suggestions), plafond: SEARCH_FURTHER_CAP };
}

/**
 * A further batch merged into what the earlier ones found, read as one search
 * from the first candidate: the counts cover every candidate simulated, and
 * the list stays best first — a better replacement found further down comes
 * up top, a tie keeps the earlier batch first. A person the two batches both
 * name (the ranking moved with the plan in between) is listed once.
 */
export function mergeSuggestions(
  deja: SuggestionsReparation,
  suite: SuggestionsReparation,
): SuggestionsReparation {
  const nommes = new Set(deja.suggestions.map((suggestion) => suggestion.animateurId));
  const suggestions = [
    ...deja.suggestions,
    ...suite.suggestions.filter((suggestion) => !nommes.has(suggestion.animateurId)),
  ].sort((a, b) => compareScores(b.delta, a.delta));
  return {
    ...suite,
    depuis: deja.depuis,
    candidatsEvalues: candidatesSeen(suite) - deja.depuis,
    suggestions,
  };
}

function compareScores(a: SuggestionReparation['delta'], b: SuggestionReparation['delta']): number {
  return a.hardScore - b.hardScore || a.mediumScore - b.mediumScore || a.softScore - b.softScore;
}

/**
 * Every eligible candidate was simulated and none can take the seat: said as
 * a verdict on the whole pool, not on « the candidates evaluated ».
 */
export function nobodyForTheSeat(suggestions: SuggestionsReparation | null): string {
  if (!suggestions || !aucuneSuggestion(suggestions) || hasUnseenCandidates(suggestions)) {
    return '';
  }
  return $localize`:@@aujourdhui.suggestions.personne:Personne parmi les ${suggestions.candidatsEligibles}:eligibles: candidats éligibles ne peut tenir ce siège sans enfreindre une règle obligatoire.`;
}

/**
 * Why a hole cannot be repaired from here. A lock is the operator saying "this
 * one does not move", and the write refuses it server-side: better to say so
 * than to offer a button that answers 400.
 */
export function blocageDuPoste(poste: PosteAPourvoir): string {
  return poste.verrouille
    ? $localize`:@@jourJ.poste.verrouille:Ce siège est verrouillé : levez le verrou avant d'y affecter quelqu'un.`
    : '';
}

/** `HH:MM` of a timeslot, with the one under way marked as such. */
export function libelleCreneau(creneau: CreneauJourJ): string {
  const bornes = plage(creneau.heureDebut, creneau.heureFin);
  return creneau.enCours
    ? $localize`:@@jourJ.creneau.enCours:${bornes}:bornes: (en cours)`
    : bornes;
}

/**
 * Display name of an animateur the suggestions only name by id.
 *
 * Read from the roster, not from the on-duty list: the best replacement is
 * somebody *free* at that hour, so the people this has to name are precisely
 * the ones missing from `animateursDeService` — named from there alone, the
 * main action button read « anim-73 ».
 *
 * Falls back to the raw id rather than to an empty cell: an unnamed candidate is
 * still a candidate, and blanking them would hide a real option.
 */
export function nomDuCandidat(etat: EtatJourJ | null, animateurId: string): string {
  const connu = (etat?.animateurs ?? []).find((candidat) => candidat.animateurId === animateurId);
  return connu ? connu.nomAffiche : animateurId;
}

/**
 * True when this candidate is already holding a seat over the remaining
 * timeslots — worth flagging on the button, because taking the hole means
 * adding to a day they are already working, not filling an idle one.
 */
export function dejaDeService(etat: EtatJourJ | null, animateurId: string): boolean {
  return (etat?.animateursDeService ?? []).some((candidat) => candidat.animateurId === animateurId);
}
