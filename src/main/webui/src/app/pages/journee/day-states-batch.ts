// The pure half of « plusieurs journées » (a range moved to one state at once):
// which days to leave alone by default, what each outcome says, and how the
// report reads — tested without rendering.

import { BatchReport, DayBatchIssue, DayPreview, DayResult, DayState } from '../../core/models';

/**
 * The days a range passes unless the organiser includes them: a prerequisite
 * *known* to be missed (an empty seat, a hard breach). « Non vérifié » is not a
 * reason to pass a day, and a day without timeslot is passed whatever is asked.
 */
export function defaultPassed(days: readonly DayPreview[]): string[] {
  return days
    .filter(
      (day) => !day.sansCreneau && day.prerequis.some((item) => item.connu && !item.satisfait),
    )
    .map((day) => day.jour);
}

/** The days a range would really write: those with a timeslot and not passed. */
export function daysConcerned(days: readonly DayPreview[], passed: ReadonlySet<string>): number {
  return days.filter((day) => !day.sansCreneau && !passed.has(day.jour)).length;
}

/** Only « Figée » asks first: it lays one lock per day. « Relue » and « À relire » do not. */
export function needsConfirmation(etat: DayState): boolean {
  return etat === 'FIGEE';
}

/** What an outcome says on screen. */
export function issueLabel(issue: DayBatchIssue): string {
  switch (issue) {
    case 'POSEE':
      return $localize`:@@journee.lot.issue.posee:Posée`;
    case 'DEJA':
      return $localize`:@@journee.lot.issue.deja:Déjà dans cet état`;
    case 'REFUSEE':
      return $localize`:@@journee.lot.issue.refusee:Refusée`;
    default:
      return $localize`:@@journee.lot.issue.passee:Passée`;
  }
}

/** Why a day was passed or refused; the server's own sentence for a refusal. */
export function reasonLabel(result: DayResult): string {
  if (result.issue === 'REFUSEE') {
    return result.raison ?? '';
  }
  if (result.issue !== 'PASSEE') {
    return '';
  }
  return result.raison === 'sans_creneau'
    ? $localize`:@@journee.lot.raison.sansCreneau:aucun créneau ce jour-là`
    : $localize`:@@journee.lot.raison.choisie:laissée de côté`;
}

/** « 2 posées, 1 déjà dans cet état, 0 refusée, 1 passée » — the one sentence the page keeps. */
export function reportSentence(report: BatchReport): string {
  const posees = report.posees;
  const deja = report.dejaDansCetEtat;
  const refusees = report.refusees;
  const passees = report.passees;
  return $localize`:@@journee.lot.bilan:${posees}:posees: posée(s), ${deja}:deja: déjà dans cet état, ${refusees}:refusees: refusée(s), ${passees}:passees: passée(s).`;
}
