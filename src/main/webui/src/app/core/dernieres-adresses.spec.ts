import { describe, expect, it } from 'vitest';
import { DernieresAdresses, pathOf, ficheQuittee } from './dernieres-adresses';

describe('DernieresAdresses', () => {
  it('reopens the last address of a screen, and the bare screen from itself', () => {
    const adresses = new DernieresAdresses();
    adresses.noter('/journee?date=2026-07-15&vue=stand', 'Planning');
    adresses.noter('/diagnostic?onglet=problemes', 'Diagnostic');

    expect(adresses.target('/journee', '/diagnostic')).toBe('/journee?date=2026-07-15&vue=stand');
    expect(adresses.target('/journee', '/journee')).toBe('/journee');
    expect(adresses.target('/stands', '/journee')).toBe('/stands');
  });

  it('offers the screens and fiches of the tab, newest first, once each, the one on display aside', () => {
    const adresses = new DernieresAdresses();
    adresses.noter('/animateurs?q=martin', 'Animateurs');
    adresses.noter('/animateurs/A7', 'Fiche animateur');
    adresses.noter('/animateurs?q=martin&sort=nom', 'Animateurs');

    expect(adresses.precedentes().map((adresse) => adresse.url)).toEqual(['/animateurs/A7']);
    expect(adresses.recentes()[0].url).toBe('/animateurs?q=martin&sort=nom');
  });

  it('forgets everything at once', () => {
    const adresses = new DernieresAdresses();
    adresses.noter('/animateurs?q=martin', 'Animateurs');

    adresses.oublier();

    expect(adresses.recentes()).toEqual([]);
    expect(adresses.target('/animateurs', '/')).toBe('/animateurs');
  });

  it('keeps nothing in the browser storage: an address may name somebody', () => {
    const before = JSON.stringify({ ...localStorage, ...sessionStorage });
    new DernieresAdresses().noter('/animateurs?q=martin', 'Animateurs');

    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).toBe(before);
  });
});

describe('ficheQuittee', () => {
  it('names the fiche left for its list, and nothing for another move', () => {
    expect(ficheQuittee('/animateurs/A7', '/animateurs')).toBe('A7');
    expect(ficheQuittee('/stands/S%201', '/stands')).toBe('S 1');
    expect(ficheQuittee('/animateurs', '/stands')).toBeNull();
    expect(ficheQuittee('/stands/S1/x', '/stands')).toBeNull();
    expect(ficheQuittee(null, '/stands')).toBeNull();
    expect(pathOf('/journee?date=x#y')).toBe('/journee');
  });
});
