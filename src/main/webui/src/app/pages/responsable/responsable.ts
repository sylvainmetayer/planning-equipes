// What the « Mon stand » screen says about a shift, kept out of the component so it is
// tested without rendering. Wordings are built on call, never at module scope.

import { toDateKey } from '../../core/date-utils';
import { ContactResponsable, StandResponsable, VacationResponsable } from '../../core/models';

/** « 10:00 – 12:00 », read off the two local date-times of a shift. */
export function windowLabel(vacation: Pick<VacationResponsable, 'debut' | 'fin'>): string {
  return `${vacation.debut.slice(11, 16)} – ${vacation.fin.slice(11, 16)}`;
}

/** « 1 place à pourvoir », « 3 places à pourvoir ». */
export function toFillLabel(vides: number): string {
  return vides === 1
    ? $localize`:@@responsable.aPourvoir.une:1 place à pourvoir`
    : $localize`:@@responsable.aPourvoir.n:${vides}:vides: places à pourvoir`;
}

/** The staffing of a shift: « Complet (2/2) », or « 1 sur 2 — 1 place à pourvoir ». */
export function staffingLabel(vacation: Pick<VacationResponsable, 'pourvus' | 'vides'>): string {
  const { pourvus, vides } = vacation;
  const places = pourvus + vides;
  return vides > 0
    ? $localize`:@@responsable.effectif.partiel:${pourvus}:pourvus: sur ${places}:places: — ${toFillLabel(vides)}:aPourvoir:`
    : $localize`:@@responsable.effectif.complet:Complet (${pourvus}:pourvus:/${places}:places:)`;
}

/** The seats still to fill today and over the whole event, for the head of a stand. */
export function vacancyLabel(stand: Pick<StandResponsable, 'vacations'>, today: string): string {
  const total = stand.vacations.reduce((n, v) => n + v.vides, 0);
  const aujourdhui = stand.vacations
    .filter((v) => dayOf(v) === today)
    .reduce((n, v) => n + v.vides, 0);
  if (total === 0) {
    return $localize`:@@responsable.bilan.aucune:Toutes les places sont pourvues`;
  }
  const jour =
    aujourdhui === 0
      ? $localize`:@@responsable.bilan.aucuneAujourdhui:Aucune place à pourvoir aujourd'hui`
      : $localize`:@@responsable.bilan.aujourdhui:${toFillLabel(aujourdhui)}:aPourvoir: aujourd'hui`;
  return $localize`:@@responsable.bilan.total:${jour}:aujourdhui:, ${total}:total: sur l'événement`;
}

/** « Prénom Nom », the only thing a name is. */
export function personLabel(personne: { prenom: string; nom: string }): string {
  return `${personne.prenom} ${personne.nom}`.trim();
}

/** The names holding a shift, comma separated. */
export function personLabels(vacation: Pick<VacationResponsable, 'personnes'>): string {
  return vacation.personnes.map(personLabel).join(', ');
}

/** The shifts of a stand grouped by day, in the order they start. */
export function daysOf(stand: Pick<StandResponsable, 'vacations'>): {
  jour: string;
  vacations: VacationResponsable[];
}[] {
  const byDay = new Map<string, VacationResponsable[]>();
  for (const vacation of stand.vacations) {
    const jour = vacation.debut.slice(0, 10);
    byDay.set(jour, [...(byDay.get(jour) ?? []), vacation]);
  }
  return [...byDay].map(([jour, vacations]) => ({ jour, vacations }));
}

/** The organisation's contact trimmed; `null` when it names neither a phone nor an address. */
export function contactOf(contact: ContactResponsable | null): ContactResponsable | null {
  const telephone = contact?.telephone?.trim() || null;
  const email = contact?.email?.trim() || null;
  return telephone || email ? { telephone, email } : null;
}

/** The day of a shift, as `AAAA-MM-JJ`. */
const dayOf = (vacation: Pick<VacationResponsable, 'debut'>): string => vacation.debut.slice(0, 10);

/** `AAAA-MM-JJTHH:mm`, comparable as text with the start and the end of a shift. */
function minuteKey(maintenant: Date): string {
  return `${toDateKey(maintenant)}T${String(maintenant.getHours()).padStart(2, '0')}:${String(
    maintenant.getMinutes(),
  ).padStart(2, '0')}`;
}

/** What the « Aujourd'hui » block of a stand says, read at one moment. */
export interface RepereStand {
  /** The shift under way, `null` between two of them. */
  enCours: VacationResponsable | null;
  /** The next shift of today. */
  suivante: VacationResponsable | null;
  /** The shifts of today after the next one. */
  reste: VacationResponsable[];
  /** Today falls between the first and the last day of the stand: the block is worth showing. */
  actif: boolean;
  /** Every shift of the stand is over: the event is done. */
  termine: boolean;
  /** Active, with no shift at all today: an answer, not a hole. */
  ferme: boolean;
}

/** The shifts of a stand around `maintenant`; the clock comes in so it is tested on any day. */
export function repereOf(
  stand: Pick<StandResponsable, 'vacations'>,
  maintenant: Date,
): RepereStand {
  const now = minuteKey(maintenant);
  const today = toDateKey(maintenant);
  const vacations = stand.vacations;
  const enCours =
    vacations.find((v) => v.debut.slice(0, 16) <= now && now < v.fin.slice(0, 16)) ?? null;
  const aVenir = vacations.filter((v) => dayOf(v) === today && v.debut.slice(0, 16) > now);
  const jours = vacations.map(dayOf).sort((a, b) => a.localeCompare(b));
  const dansLEvenement = jours.length > 0 && jours[0] <= today && today <= jours[jours.length - 1];
  return {
    enCours,
    suivante: aVenir[0] ?? null,
    reste: aVenir.slice(1),
    termine: vacations.length > 0 && vacations.every((v) => v.fin.slice(0, 16) <= now),
    actif: dansLEvenement,
    ferme: dansLEvenement && !enCours && !vacations.some((v) => dayOf(v) === today),
  };
}

/** The days before today (folded away) and the days after it; today is the block above them. */
export function splitDays(
  stand: Pick<StandResponsable, 'vacations'>,
  today: string,
): { passes: ReturnType<typeof daysOf>; avenir: ReturnType<typeof daysOf> } {
  const jours = daysOf(stand);
  return {
    passes: jours.filter((j) => j.jour < today),
    avenir: jours.filter((j) => j.jour > today),
  };
}
