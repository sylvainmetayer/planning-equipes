// The second factor page: the secret, the QR code and the backup codes live in signals and nowhere else.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApi } from '../../core/api/admin-api';
import { TotpApi } from '../../core/api/totp-api';
import { ApiError } from '../../core/api.service';
import { TotpEnrollment, TotpStatus } from '../../core/models';
import { ConfirmService } from '../../shared/confirm-dialog';
import { ComptePage } from './compte-page';

const OFF: TotpStatus = { eligible: true, actif: false, codesSecoursRestants: 0, disponible: true };
const ON: TotpStatus = { ...OFF, actif: true, codesSecoursRestants: 8 };
const ENROLLMENT: TotpEnrollment = {
  enrolement: 'v1:sealed',
  cle: 'ABCD-EFGH',
  uri: 'otpauth://totp/x',
  qr: 'data:image/png;base64,AAAA',
};

describe('ComptePage', () => {
  let page: ComptePage;
  let api: Record<
    'status' | 'begin' | 'activate' | 'regenerateBackupCodes' | 'disable',
    ReturnType<typeof vi.fn>
  >;
  let confirm: { ask: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    api = {
      status: vi.fn(() => Promise.resolve(OFF)),
      begin: vi.fn(() => Promise.resolve(ENROLLMENT)),
      activate: vi.fn(() => Promise.resolve({ codes: ['AAAA-BBBB-CCCC'] })),
      regenerateBackupCodes: vi.fn(() => Promise.resolve({ codes: ['DDDD-EEEE-FFFF'] })),
      disable: vi.fn(() => Promise.resolve()),
    };
    confirm = { ask: vi.fn(() => Promise.resolve(true)) };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: TotpApi, useValue: api },
        { provide: ConfirmService, useValue: confirm },
        { provide: AdminApi, useValue: { logout: vi.fn() } },
      ],
    });
    page = TestBed.createComponent(ComptePage).componentInstance;
  });

  it('activates with the sealed secret and the typed code, then shows the backup codes once', async () => {
    await page['begin']();
    expect(page['enrolement']()).toEqual(ENROLLMENT);
    page['code'].set(' 123456 ');
    api.status.mockResolvedValue(ON);
    await page['activate']();
    expect(api.activate).toHaveBeenCalledWith('v1:sealed', '123456');
    expect(page['codesSecours']()).toEqual(['AAAA-BBBB-CCCC']);
    expect(page['enrolement']()).toBeNull();
    expect(page['code']()).toBe('');
    page['hideCodes']();
    expect(page['codesSecours']()).toBeNull();
  });

  it('keeps nothing in the browser storage', async () => {
    const setItem = vi.spyOn(Storage.prototype, 'setItem');
    await page['begin']();
    page['code'].set('123456');
    await page['activate']();
    expect(setItem).not.toHaveBeenCalled();
    setItem.mockRestore();
  });

  it('disables only once confirmed', async () => {
    confirm.ask.mockResolvedValueOnce(false);
    await page['disable']();
    expect(api.disable).not.toHaveBeenCalled();
    await page['disable']();
    expect(api.disable).toHaveBeenCalledTimes(1);
  });

  it('asks to sign in again when the last sign-in is too old', async () => {
    api.regenerateBackupCodes.mockRejectedValue(
      new ApiError(409, 'conflict', 'Reconnectez-vous', 'RECONNEXION_REQUISE_LOCAL'),
    );
    await page['regenerate']();
    expect(page['reconnexion']()).toBe('LOCAL');
    expect(page['codesSecours']()).toBeNull();
    expect(page['erreur']()).toBe('');
  });

  it('forgets the secret when the page goes', async () => {
    await page['begin']();
    page.ngOnDestroy();
    expect(page['enrolement']()).toBeNull();
  });
});
