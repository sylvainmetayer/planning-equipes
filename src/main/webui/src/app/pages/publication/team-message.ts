// The writing of the « Message à l'équipe » tab: what a scope is called, the day
// the words stay on show by default, and the key one send is drawn under.

import type { TeamMessageScope } from '../../core/models';

/** The scopes in the order the screen offers them. */
export const TEAM_MESSAGE_SCOPES: readonly TeamMessageScope[] = [
  'TOUS',
  'JOUR',
  'STAND',
  'SILENCIEUX',
  'CATEGORIE',
];

/** How long the words stay on top of the espace unless the organiser says otherwise, in days. */
export const DEFAULT_DISPLAY_DAYS = 7;

/** Called lazily (never at module scope): `$localize` needs the catalogue `main.ts` loads. */
export function scopeLabel(scope: TeamMessageScope): string {
  switch (scope) {
    case 'TOUS':
      return $localize`:@@message.portee.tous:Tout le monde`;
    case 'JOUR':
      return $localize`:@@message.portee.jour:Un jour`;
    case 'STAND':
      return $localize`:@@message.portee.stand:Un stand`;
    case 'SILENCIEUX':
      return $localize`:@@message.portee.silencieux:Les silencieux`;
    case 'CATEGORIE':
      return $localize`:@@message.portee.categorie:Une catégorie de jeu`;
  }
}

/** Whether a scope narrows to a value (a day, a stand, a category). */
export function needsValue(scope: TeamMessageScope): boolean {
  return scope === 'JOUR' || scope === 'STAND' || scope === 'CATEGORIE';
}

/** `YYYY-MM-DD` of the day `days` after `from`, in the browser's calendar. */
export function dayAfter(from: Date, days: number): string {
  const day = new Date(from.getFullYear(), from.getMonth(), from.getDate() + days);
  const pad = (n: number): string => String(n).padStart(2, '0');
  return `${day.getFullYear()}-${pad(day.getMonth() + 1)}-${pad(day.getDate())}`;
}

/** A key for one send: a double click sends under the same one, the next message draws another. */
export function newSendKey(): string {
  return crypto.randomUUID();
}
