import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminApi } from './api/admin-api';
import { KEEP_ALIVE_EVERY_MS, SessionActivity } from './session-activity';
import { Fake, fakeOf, provideFake } from './testing/fake';

describe('SessionActivity', () => {
  let adminApi: Fake<AdminApi>;
  const handlers: ((event: Event) => void)[] = [];

  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T09:00:00Z'));
    adminApi = fakeOf<AdminApi>({
      keepAlive: () =>
        Promise.resolve({
          authentifie: true,
          nom: null,
          roles: [],
          compteId: null,
          lectureSeule: false,
        }),
    });
    TestBed.configureTestingModule({ providers: [provideFake(AdminApi, adminApi)] });
    handlers.length = 0;
    vi.spyOn(document, 'addEventListener').mockImplementation((_type, handler) => {
      handlers.push(handler as (event: Event) => void);
    });
    TestBed.inject(SessionActivity).start();
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  /** The browser alone makes `isTrusted` true, so the listener is called with an event that says so. */
  function gesture(isTrusted: boolean): void {
    for (const handler of handlers) {
      handler({ isTrusted } as Event);
    }
  }

  it('sends a keep-alive on a real gesture, at most once per period', () => {
    gesture(true);
    gesture(true);
    expect(adminApi.keepAlive).toHaveBeenCalledTimes(1);

    vi.advanceTimersByTime(KEEP_ALIVE_EVERY_MS + 1);
    gesture(true);
    expect(adminApi.keepAlive).toHaveBeenCalledTimes(2);
  });

  it('ignores a script: an untrusted event, and the passing of time, keep nothing alive', () => {
    gesture(false);
    vi.advanceTimersByTime(10 * KEEP_ALIVE_EVERY_MS);
    expect(adminApi.keepAlive).not.toHaveBeenCalled();
  });

  it('does not let a failed keep-alive escape', async () => {
    adminApi.keepAlive.mockRejectedValueOnce(new Error('offline'));
    gesture(true);
    await vi.advanceTimersByTimeAsync(0);
    expect(adminApi.keepAlive).toHaveBeenCalledOnce();
  });
});
