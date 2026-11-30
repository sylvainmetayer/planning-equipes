// The value of a named API key is shown once, kept in a signal and forgotten: never read back from the list.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { ApiKeysApi } from '../../core/api/api-keys-api';
import { McpApi } from '../../core/api/mcp-api';
import { ApiError } from '../../core/api.service';
import { EditionStore } from '../../core/edition.store';
import { ApiKey } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { ApiKeysCard } from './api-keys-card';

const KEY: ApiKey = {
  id: 'k1',
  nom: 'Tableau de bord',
  role: 'LECTEUR',
  editions: ['E1'],
  prefixe: 'apk_abcd',
  creeLe: '2026-11-01T08:00:00Z',
  expireLe: null,
  derniereUtilisationLe: null,
  dernierRefusLe: null,
  revoqueeLe: null,
  ancienneExpireLe: null,
  statut: 'ACTIVE',
};

describe('ApiKeysCard', () => {
  let card: ApiKeysCard;
  let api: {
    list: ReturnType<typeof vi.fn>;
    create: ReturnType<typeof vi.fn>;
    rotate: ReturnType<typeof vi.fn>;
    revoke: ReturnType<typeof vi.fn>;
  };
  let confirm: { ask: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    api = {
      list: vi.fn(() => Promise.resolve([KEY])),
      create: vi.fn(() => Promise.resolve({ cle: KEY, valeur: 'apk_abcdVALEUR' })),
      rotate: vi.fn(() => Promise.resolve({ cle: KEY, valeur: 'apk_efghNOUVELLE' })),
      revoke: vi.fn(() => Promise.resolve({ ...KEY, statut: 'REVOQUEE' })),
    };
    confirm = { ask: vi.fn(() => Promise.resolve(true)) };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: ApiKeysApi, useValue: api },
        { provide: ConfirmService, useValue: confirm },
        { provide: NotificationService, useValue: { notify: vi.fn() } },
        { provide: McpApi, useValue: { reauthenticate: vi.fn() } },
        { provide: AdminApi, useValue: { logout: vi.fn() } },
        { provide: EditionStore, useValue: { editions: () => [{ id: 'E1', nom: '2026' }] } },
      ],
    });
    card = TestBed.createComponent(ApiKeysCard).componentInstance;
  });

  it('shows the value of a new key once, and forgets it', async () => {
    card['nom'].set('Tableau de bord');
    card['editionIds'].set(['E1']);
    await card['create']();
    expect(api.create).toHaveBeenCalledWith({
      nom: 'Tableau de bord',
      role: 'LECTEUR',
      editions: ['E1'],
      expireLe: null,
    });
    expect(card['montree']()?.valeur).toBe('apk_abcdVALEUR');
    card['oublier']();
    expect(card['montree']()).toBeNull();
  });

  it('renews with the overlap typed, and shows the new value', async () => {
    card['recouvrement'].set(30);
    await card['renew'](KEY);
    expect(api.rotate).toHaveBeenCalledWith('k1', 30);
    expect(card['montree']()?.valeur).toBe('apk_efghNOUVELLE');
  });

  it('revokes only once confirmed', async () => {
    confirm.ask.mockResolvedValueOnce(false);
    await card['revoke'](KEY);
    expect(api.revoke).not.toHaveBeenCalled();
    await card['revoke'](KEY);
    expect(api.revoke).toHaveBeenCalledWith('k1');
  });

  it('asks to sign in again when the last sign-in is too old', async () => {
    api.create.mockRejectedValue(
      new ApiError(409, 'conflict', 'Reconnectez-vous', 'RECONNEXION_REQUISE_LOCAL'),
    );
    card['nom'].set('x');
    card['editionIds'].set(['E1']);
    await card['create']();
    expect(card['reconnexion']()).toBe('LOCAL');
    expect(card['montree']()).toBeNull();
  });
});
