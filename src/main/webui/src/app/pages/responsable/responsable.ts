// What the « Mon stand » screen says about a shift, kept out of the component so it is
// tested without rendering. Wordings are built on call, never at module scope.

import { toDateKey } from '../../core/date-utils';
import { StandResponsable, VacationResponsable } from '../../core/models';

/** « 10:00 – 12:00 », read off the two local date-times of a shift. */
export function windowLabel(vacation: Pick<VacationResponsable, 'debut' | 'fin'>): string {
  return `${vacation.debut.slice(11, 16)} – ${vacation.fin.slice(11, 16)}`;
}

/** The staffing of a shift: its seats, and how many are still to fill. */
export function staffingLabel(vacation: Pick<VacationResponsable, 'pourvus' | 'vides'>): string {
  const places = vacation.pourvus + vacation.vides;
  const base =
    places === 1
      ? $localize`:@@responsable.effectif.une:1 place`
      : $localize`:@@responsable.effectif.n:${places}:places: places`;
  return vacation.vides > 0
    ? $localize`:@@responsable.effectif.vides:${base}:base: — ${vacation.vides}:vides: à pourvoir`
    : base;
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
