import { ActivatedRouteSnapshot } from '@angular/router';
import { describe, expect, it } from 'vitest';
import { aideSectionOf } from './aide-section';

function route(data: Record<string, unknown>, child: ActivatedRouteSnapshot | null = null) {
  return { data, firstChild: child } as ActivatedRouteSnapshot;
}

describe('aideSectionOf', () => {
  const tree = route(
    {},
    route({ aide: 'ecran-planning', aideOnglets: { calculer: 'ecran-calculer' } }),
  );

  it('names the section of the screen, or of the tab the address names', () => {
    expect(aideSectionOf(tree, '/journee')).toBe('ecran-planning');
    expect(aideSectionOf(tree, '/journee?onglet=calculer')).toBe('ecran-calculer');
    expect(aideSectionOf(tree, '/journee?onglet=inconnu')).toBe('ecran-planning');
  });

  it('names nothing for a screen without a section', () => {
    expect(aideSectionOf(route({}), '/')).toBeUndefined();
  });
});
