// The expiry journey: a warning two minutes before the end, extended in one
// gesture, and at the end the login page with the address of origin.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { Subject } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApi } from './api/admin-api';
import {
  SessionExpirationService,
  WARNING_BEFORE_S,
  nextReadIn,
} from './session-expiration.service';
import { Fake, fakeOf, provideFake } from './testing/fake';

describe('SessionExpirationService', () => {
  let adminApi: Fake<AdminApi>;
  let restante: number | null;
  let closed: Subject<boolean>;
  const open = vi.fn();
  const close = vi.fn();
  const setEnd = vi.fn();
  const navigateByUrl = vi.fn();

  beforeEach(() => {
    vi.useFakeTimers();
    restante = 3600;
    closed = new Subject<boolean>();
    open.mockReset().mockImplementation(() => ({
      afterClosed: () => closed,
      close: () => {
        close();
        closed.next(false);
      },
      componentInstance: { setEnd },
    }));
    close.mockReset();
    setEnd.mockReset();
    navigateByUrl.mockReset();
    adminApi = fakeOf<AdminApi>({
      sessionExpiration: () => Promise.resolve({ secondesRestantes: restante }),
      keepAlive: () => {
        restante = 8 * 3600;
        return Promise.resolve({
          authentifie: true,
          nom: 'admin',
          roles: ['admin'],
          compteId: null,
          lectureSeule: false,
        });
      },
    });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(AdminApi, adminApi),
        { provide: MatDialog, useValue: { open } },
        { provide: Router, useValue: { navigateByUrl } },
      ],
    });
    history.replaceState(null, '', '/journee?date=2026-07-15&vue=stand');
  });

  afterEach(() => {
    TestBed.inject(SessionExpirationService).stop();
    vi.unstubAllGlobals();
    history.replaceState(null, '', '/');
    vi.useRealTimers();
  });

  /** Lets the pending read settle. */
  async function settle(): Promise<void> {
    await vi.advanceTimersByTimeAsync(0);
  }

  it('says nothing while the end is far, and reads again before the warning is due', async () => {
    restante = WARNING_BEFORE_S + 30;
    TestBed.inject(SessionExpirationService).start();
    await settle();
    expect(open).not.toHaveBeenCalled();

    restante = WARNING_BEFORE_S;
    await vi.advanceTimersByTimeAsync(30_000);

    expect(open).toHaveBeenCalledOnce();
    expect(open.mock.calls[0][1]).toMatchObject({ role: 'alertdialog' });
  });

  it('extends the session in one gesture, and the warning goes', async () => {
    restante = 90;
    TestBed.inject(SessionExpirationService).start();
    await settle();
    expect(open).toHaveBeenCalledOnce();

    closed.next(true);
    await settle();

    expect(adminApi.keepAlive).toHaveBeenCalledOnce();
    expect(adminApi.sessionExpiration).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(60_000);
    expect(open).toHaveBeenCalledOnce();
  });

  it('shows the warning once, and follows an end moved by another tab', async () => {
    restante = 100;
    TestBed.inject(SessionExpirationService).start();
    await settle();

    restante = 95;
    await vi.advanceTimersByTimeAsync(5_000);

    expect(open).toHaveBeenCalledOnce();
    expect(setEnd).toHaveBeenCalledOnce();

    // Extended in another tab: the shared cookie now has hours left.
    restante = 8 * 3600;
    await vi.advanceTimersByTimeAsync(5_000);
    expect(close).toHaveBeenCalled();
  });

  it('goes to the login page at the end, the address of origin along', async () => {
    // Its own address, not the tab's: another spec of the same worker may move the shared one
    // while the fake clock runs.
    vi.stubGlobal('location', {
      pathname: '/journee',
      search: '?date=2026-07-15&vue=stand',
      hash: '',
    });
    restante = 5;
    TestBed.inject(SessionExpirationService).start();
    await settle();

    restante = 0;
    await vi.advanceTimersByTimeAsync(5_000);

    expect(navigateByUrl).toHaveBeenCalledWith(
      '/login?retour=%2Fjournee%3Fdate%3D2026-07-15%26vue%3Dstand',
    );
  });

  it('warns about nothing when the server cannot tell', async () => {
    restante = null;
    TestBed.inject(SessionExpirationService).start();
    await settle();

    expect(open).not.toHaveBeenCalled();
    expect(nextReadIn(null)).toBe(300);
  });
});
