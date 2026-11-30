// Every « En savoir plus » leads to a section of the guide that exists, and
// so does the shortcut list's « Voir l'aide » for every screen it can name.

import { describe, expect, it } from 'vitest';
import { buildHelpSections } from '../pages/aide/aide-content';
import { SECTIONS_EN_SAVOIR_PLUS } from './en-savoir-plus';

describe('SECTIONS_EN_SAVOIR_PLUS', () => {
  it('names only sections the guide has', () => {
    const ids = buildHelpSections().map((section) => section.id);
    for (const section of SECTIONS_EN_SAVOIR_PLUS) {
      expect(ids, section).toContain(section);
    }
  });
});
