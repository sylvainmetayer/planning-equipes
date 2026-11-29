// What the day book reads: the days of the plan with their state and what is
// wrong with each, and the one read of the plan the three « Relire » pages
// share. Pure but for `chargerDonnees`, which only calls the services it is given.

import { AnalysesApi } from '../../core/api/analyses-api';
import { parseDateKey } from '../../core/date-utils';
import { intlLocale } from '../../core/locale';
import {
  DayState,
  DayStateView,
  Emplacement,
  GroupedArrivalReport,
  PlanningEvenement,
  RapportPauses,
  TypologieItem,
  WalkSequenceReport,
} from '../../core/models';
import { PlanningStateService } from '../../core/planning-state.service';
import { JourEvenement, SyntheseJournee, planningDays, syntheseJournee } from '../journee/journee';

/** The plan and the analyses the day page and the rail draw from; a failed analysis is `null`, never a failed page. */
export interface DonneesRelecture {
  planning: PlanningEvenement;
  typologies: TypologieItem[];
  pauses: RapportPauses | null;
  emplacements: Emplacement[];
  walks: WalkSequenceReport | null;
  groupedArrivals: GroupedArrivalReport | null;
}

/** Reads the persisted plan and what the day page lays beside it, in one round. */
export async function chargerDonnees(
  analyses: AnalysesApi,
  state: PlanningStateService,
): Promise<DonneesRelecture> {
  const [planning, typologies, pauses, emplacements, walks, groupedArrivals] = await Promise.all([
    state.loadForDisplay(),
    analyses.typologies().catch(() => []),
    analyses.breaks().catch(() => null),
    analyses.emplacements().catch(() => []),
    analyses.walks().catch(() => null),
    analyses.groupedArrivals().catch(() => null),
  ]);
  return {
    planning,
    typologies,
    pauses: pauses && typeof pauses === 'object' && 'journees' in pauses ? pauses : null,
    emplacements,
    walks: walks && typeof walks === 'object' && 'walks' in walks ? walks : null,
    groupedArrivals:
      groupedArrivals && typeof groupedArrivals === 'object' && 'groups' in groupedArrivals
        ? groupedArrivals
        : null,
  };
}

/** One line of the day book. */
export interface LigneJour {
  jour: JourEvenement;
  etat: DayState;
  synthese: SyntheseJournee;
  /** What is wrong, in the words of the line: empty when nothing is. */
  anomalies: Anomalie[];
}

export interface Anomalie {
  id: 'vides' | 'pauses';
  gravite: 'bad' | 'warn';
  texte: string;
}

function anomalies(synthese: SyntheseJournee): Anomalie[] {
  const liste: Anomalie[] = [];
  if (synthese.vides !== null && synthese.vides > 0) {
    const count = synthese.vides;
    liste.push({
      id: 'vides',
      gravite: 'bad',
      texte: $localize`:@@relire.anomalie.vides:${count}:count: poste(s) vide(s)`,
    });
  }
  if (synthese.unrelievedBreaks !== null && synthese.unrelievedBreaks > 0) {
    const count = synthese.unrelievedBreaks;
    liste.push({
      id: 'pauses',
      gravite: 'warn',
      texte: $localize`:@@relire.anomalie.pauses:${count}:count: pause(s) sans relais`,
    });
  }
  return liste;
}

/** The days of the plan, in order, each with its state (« à relire » until a reading says otherwise). */
export function lignesJours(
  postes: PlanningEvenement['postes'],
  pauses: RapportPauses | null,
  etats: readonly DayStateView[],
): LigneJour[] {
  return planningDays(postes ?? []).map((jour) => {
    const synthese = syntheseJournee(postes ?? [], jour.jour, pauses);
    return {
      jour,
      etat: etats.find((etat) => etat.jour === jour.date)?.etat ?? 'A_RELIRE',
      synthese,
      anomalies: anomalies(synthese),
    };
  });
}

/** « jeudi 12 août »; the day's number when the timeslot carries no date. */
export function libelleJourLong(jour: JourEvenement): string {
  if (!jour.date) {
    return jour.title;
  }
  return parseDateKey(jour.date).toLocaleDateString(intlLocale(), {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });
}

export function etatLabel(etat: DayState): string {
  switch (etat) {
    case 'FIGEE':
      return $localize`:@@journee.relecture.figee:Figée`;
    case 'RELUE':
      return $localize`:@@journee.relecture.relue:Relue`;
    case 'A_RELIRE':
      return $localize`:@@journee.relecture.aRelire:À relire`;
  }
}

/** The glyph that says the state without colour: the chip is never the only signal. */
export function etatIcon(etat: DayState): string {
  return etat === 'FIGEE' ? 'lock' : etat === 'RELUE' ? 'task_alt' : 'fact_check';
}
