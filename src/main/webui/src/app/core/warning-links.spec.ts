import { describe, expect, it } from 'vitest';
import { routes } from '../app.routes';
import { Avertissement, TargetScreen } from './models';
import { linkOfTarget, linkOptionsOf } from './warning-links';

/** Every screen a warning can lead to: a new one does not compile without its line here. */
const SCREENS: Record<TargetScreen, true> = {
  ANIMATEURS: true,
  STAND: true,
  CRENEAUX: true,
  STANDS_RESERVE_MAJEURS: true,
  VERROUILLAGES: true,
  VERROUILLAGES_ANIMATEURS: true,
};

/** The path patterns of the admin shell, `:id` standing for one segment. */
const PATHS = routes
  .flatMap((route) => [route, ...(route.children ?? [])])
  .map((r) => r.path ?? '');

function exists(route: string): boolean {
  const segments = route.replace(/^\//, '').split('/');
  return PATHS.some((path) => {
    const pattern = path.split('/');
    return (
      pattern.length === segments.length &&
      pattern.every((part, i) => part.startsWith(':') || part === segments[i])
    );
  });
}

describe('warning links', () => {
  it.each(Object.keys(SCREENS) as TargetScreen[])('%s opens a route that exists', (screen) => {
    const link = linkOfTarget({ screen, ids: ['7'] });
    expect(exists(link.route)).toBe(true);
    expect(link.libelle).not.toBe('');
  });

  it('filters the screen on the row', () => {
    expect(linkOfTarget({ screen: 'ANIMATEURS', ids: ['A1', 'A2'] }).queryParams).toEqual({
      ids: 'A1,A2',
    });
    expect(linkOfTarget({ screen: 'STAND', ids: ['S1'] }).route).toBe('/stands/S1');
    expect(linkOfTarget({ screen: 'VERROUILLAGES_ANIMATEURS', ids: ['A1'] }).queryParams).toEqual({
      onglet: 'verrouillages',
      animateur: 'A1',
    });
  });

  it('offers a minor both the adults-only stands and the locks, once each', () => {
    const mineur: Avertissement = {
      type: 'MINEUR_PENDANT_EVENEMENT',
      message: 'x',
      targets: [
        { screen: 'STANDS_RESERVE_MAJEURS', ids: [] },
        { screen: 'VERROUILLAGES_ANIMATEURS', ids: ['A1'] },
      ],
    };
    const options = linkOptionsOf([mineur, mineur]);
    expect(options.lien?.queryParams).toEqual({ majeurs: '1' });
    expect(options.autresLiens).toHaveLength(1);
  });

  it('offers nothing for a warning without target', () => {
    expect(linkOptionsOf([{ type: 'STAND_JAMAIS_OUVERT', message: 'x', targets: [] }])).toEqual({});
  });
});
