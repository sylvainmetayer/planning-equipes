// « Poser une consigne » (the Planning page's « Plus » menu) is offered on a day
// still to come only: the server lays a consigne on days strictly after its
// today, and a link it would refuse is not a link.

import { describe, expect, it } from 'vitest';
import { peutPoserConsigne } from './consigne-ligne';

describe('peutPoserConsigne', () => {
  it('offers to lay a consigne on a day to come', () => {
    expect(peutPoserConsigne('2026-07-12', '2026-07-10')).toBe(true);
  });

  it('does not offer it on today, on a past day, nor before today is known', () => {
    expect(peutPoserConsigne('2026-07-10', '2026-07-10')).toBe(false);
    expect(peutPoserConsigne('2026-07-09', '2026-07-10')).toBe(false);
    expect(peutPoserConsigne('2026-07-12', null)).toBe(false);
  });
});
