// The pure side of « Simuler des désistements »: a probability said as a
// sentence, the bound a run met.

import { intlLocale } from '../../core/locale';
import { WithdrawalSimulation } from '../../core/models';

/** « environ 3 chances sur 10 »: a probability rounded to tenths, said in words. */
export function chancesSur10(probabilite: number): string {
  if (probabilite <= 0) {
    return $localize`:@@desistements.chances.aucune:aucune chance sur 10`;
  }
  if (probabilite >= 1) {
    return $localize`:@@desistements.chances.certain:10 chances sur 10`;
  }
  const dixiemes = Math.round(probabilite * 10);
  if (dixiemes === 0) {
    return $localize`:@@desistements.chances.moinsDeUne:moins d'une chance sur 10`;
  }
  if (dixiemes === 10) {
    return $localize`:@@desistements.chances.presque:presque 10 chances sur 10`;
  }
  return dixiemes === 1
    ? $localize`:@@desistements.chances.une:environ 1 chance sur 10`
    : $localize`:@@desistements.chances.plusieurs:environ ${dixiemes}:nombre: chances sur 10`;
}

/** The uncertainty of the draws, in one sentence. */
export function phraseIncertitude(simulation: WithdrawalSimulation): string {
  const points = Math.max(1, Math.round(simulation.margin * 100));
  const tirages = simulation.drawsDone;
  return $localize`:@@desistements.incertitude:Avec ${tirages}:tirages: tirages, chaque chance est juste à ${points}:points: points près, 95 fois sur 100 ; le taux saisi reste une hypothèse.`;
}

/** The bound that cut the run short, said; `null` when the draws asked were all made. */
export function phraseBorne(simulation: WithdrawalSimulation): string | null {
  const faits = simulation.drawsDone;
  const demandes = simulation.drawsRequested;
  switch (simulation.bound) {
    case 'SIZE':
      return $localize`:@@desistements.borne.taille:Le plan est grand : ${faits}:faits: tirages sur les ${demandes}:demandes: demandés, pour tenir dans la mémoire du serveur.`;
    case 'TIME':
      return $localize`:@@desistements.borne.duree:Durée maximale atteinte : ${faits}:faits: tirages sur les ${demandes}:demandes: demandés.`;
    default:
      return null;
  }
}

/** A percentage the way the screen writes it: « 8 % », « 12,5 % ». */
export function pourcent(valeur: number): string {
  return new Intl.NumberFormat(intlLocale(), { style: 'percent', maximumFractionDigits: 1 }).format(
    valeur,
  );
}
