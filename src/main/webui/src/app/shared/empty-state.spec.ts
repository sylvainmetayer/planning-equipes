// The preparation follows the menu: an empty screen sends back to the first
// step still missing before it, never to one already done.

import { describe, expect, it } from 'vitest';
import { etapeManquante } from './empty-state';

const rien = { typologies: true, stands: true, calendrier: true, animateurs: true };

describe('etapeManquante', () => {
  it('sends back to the first missing step, in the order of the menu', () => {
    expect(etapeManquante('animateurs', rien)!.route).toBe('/stands');
    expect(etapeManquante('animateurs', rien)!.queryParams).toEqual({ onglet: 'typologies' });
    expect(etapeManquante('animateurs', { ...rien, typologies: false })).toMatchObject({
      route: '/stands',
      label: 'Saisir les stands',
    });
    expect(
      etapeManquante('animateurs', { ...rien, typologies: false, stands: false }),
    ).toMatchObject({ route: '/calendrier', label: 'Générer les créneaux' });
  });

  it('asks for nothing once every step before is filled, nor before the first', () => {
    expect(
      etapeManquante('animateurs', {
        ...rien,
        typologies: false,
        stands: false,
        calendrier: false,
      }),
    ).toBeNull();
    expect(etapeManquante('typologies', rien)).toBeNull();
    // The calendar does not wait for the animateurs, which come after it.
    expect(etapeManquante('calendrier', { ...rien, typologies: false, stands: false })).toBeNull();
  });
});
