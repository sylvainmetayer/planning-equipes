import { describe, expect, it } from 'vitest';
import { ApiKey } from '../../core/models';
import { draftComplete, sortKeys, toDemande } from './api-keys';

const BASE = {
  nom: '  Tableau de bord ',
  role: 'LECTEUR' as const,
  editions: ['E1'],
  expiresOn: '',
};

function key(id: string, statut: ApiKey['statut'], creeLe: string): ApiKey {
  return {
    id,
    nom: id,
    role: 'LECTEUR',
    editions: ['E1'],
    prefixe: 'apk_abcd',
    creeLe,
    expireLe: null,
    derniereUtilisationLe: null,
    dernierRefusLe: null,
    revoqueeLe: null,
    ancienneExpireLe: null,
    statut,
  };
}

describe('the named API key draft', () => {
  it('needs a name and at least one edition', () => {
    expect(draftComplete(BASE)).toBe(true);
    expect(draftComplete({ ...BASE, nom: '   ' })).toBe(false);
    expect(draftComplete({ ...BASE, editions: [] })).toBe(false);
  });

  it('sends a trimmed name and no expiry when none is typed', () => {
    expect(toDemande(BASE)).toEqual({
      nom: 'Tableau de bord',
      role: 'LECTEUR',
      editions: ['E1'],
      expireLe: null,
    });
  });

  it('turns a chosen day into the end of that day', () => {
    const demande = toDemande({ ...BASE, expiresOn: '2027-03-30' });
    expect(new Date(demande.expireLe as string).getTime()).toBe(
      new Date('2027-03-30T23:59:59').getTime(),
    );
  });

  it('lists the keys in force first, newest first', () => {
    const sorted = sortKeys([
      key('vieille', 'REVOQUEE', '2026-01-01T00:00:00Z'),
      key('ancienne', 'ACTIVE', '2026-02-01T00:00:00Z'),
      key('récente', 'ACTIVE', '2026-03-01T00:00:00Z'),
    ]);
    expect(sorted.map((k) => k.id)).toEqual(['récente', 'ancienne', 'vieille']);
  });
});
