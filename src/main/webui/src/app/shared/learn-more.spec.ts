// Every « En savoir plus » leads to a section of the guide that exists, and
// so does the shortcut list's « Voir l'aide » for every screen it can name.

import { describe, expect, it } from 'vitest';
import { buildHelpSections } from '../pages/aide/aide-content';
import { LEARN_MORE_SECTIONS } from './learn-more';

describe('LEARN_MORE_SECTIONS', () => {
  it('names only sections the guide has', () => {
    const ids = buildHelpSections().map((section) => section.id);
    for (const section of LEARN_MORE_SECTIONS) {
      expect(ids, section).toContain(section);
    }
  });
});
