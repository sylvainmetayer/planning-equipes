// The words of an absence reported from the espace (issue #533) that both
// sides read: the animateur in their espace, the organisation on the day's
// screen. One wording for the one closed list.

import { MotifSignalement } from './models';

/** The reason, as the animateur chose it — a closed list. */
export function motifLabel(motif: MotifSignalement): string {
  switch (motif) {
    case 'PERSONNEL':
      return $localize`:@@espace.signalement.motif.personnel:Raison personnelle`;
    case 'TRANSPORT':
      return $localize`:@@espace.signalement.motif.transport:Transport`;
    case 'AUTRE':
      return $localize`:@@espace.signalement.motif.autre:Autre raison`;
  }
}

/** The durations a late arrival can announce, in minutes — the server's closed list. */
export const DELAYS: readonly number[] = [15, 30, 60, 120];

/** « 30 minutes », « 1 heure »: how late, as the animateur chose it. */
export function delayLabel(minutes: number): string {
  switch (minutes) {
    case 15:
      return $localize`:@@espace.signalement.retard.duree.15:15 minutes`;
    case 30:
      return $localize`:@@espace.signalement.retard.duree.30:30 minutes`;
    case 60:
      return $localize`:@@espace.signalement.retard.duree.60:1 heure`;
    default:
      return $localize`:@@espace.signalement.retard.duree.120:2 heures ou plus`;
  }
}

/** « Retard d'environ 30 minutes »: the late arrival, said on both sides. */
export function lateLabel(minutes: number): string {
  const duree = delayLabel(minutes);
  return $localize`:@@espace.signalement.retard.libelle:Retard d'environ ${duree}:duree:`;
}
