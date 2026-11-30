import { describe, expect, it } from 'vitest';
import { TeamMessageScope } from '../../core/models';
import { DEFAULT_DISPLAY_DAYS, dayAfter, needsValue, newSendKey, scopeLabel } from './team-message';

describe('team message', () => {
  it("laisse l'affichage à 7 jours par défaut, au jour près, mois et année compris", () => {
    expect(DEFAULT_DISPLAY_DAYS).toBe(7);
    expect(dayAfter(new Date(2026, 6, 28, 23, 30), 7)).toBe('2026-08-04');
    expect(dayAfter(new Date(2026, 11, 27), 7)).toBe('2027-01-03');
  });

  it('dit quelles portées demandent une valeur', () => {
    const withoutValue: TeamMessageScope[] = ['TOUS', 'SILENCIEUX'];
    const withValue: TeamMessageScope[] = ['JOUR', 'STAND', 'CATEGORIE'];
    expect(withoutValue.some((scope) => needsValue(scope))).toBe(false);
    expect(withValue.every((scope) => needsValue(scope))).toBe(true);
  });

  it('nomme chaque portée', () => {
    expect(scopeLabel('TOUS')).toBe('Tout le monde');
    expect(scopeLabel('CATEGORIE')).toContain('catégorie');
  });

  it('tire une clé différente à chaque envoi', () => {
    expect(newSendKey()).not.toBe(newSendKey());
  });
});
