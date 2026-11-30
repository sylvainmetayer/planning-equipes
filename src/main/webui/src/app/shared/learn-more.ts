// « En savoir plus » where the question arises: a link to the section of the
// guide that answers it. The sections a screen may name are listed here, so a
// spec holds every one of them to a section the guide actually has.

import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** The sections of the guide a screen links to; `learn-more.spec.ts` checks each exists. */
export const LEARN_MORE_SECTIONS = [
  'lire-les-resultats',
  'phase-de-l-edition',
  'consignes',
  'configuration-solveur',
  'relecture',
] as const;

export type LearnMoreSection = (typeof LEARN_MORE_SECTIONS)[number];

@Component({
  selector: 'app-learn-more',
  imports: [RouterLink],
  template: `<a routerLink="/aide" [fragment]="section()" i18n="@@enSavoirPlus">En savoir plus</a>`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LearnMore {
  readonly section = input.required<LearnMoreSection>();
}
