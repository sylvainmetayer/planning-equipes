import { HttpErrorResponse, HttpRequest, HttpResponse } from '@angular/common/http';
import { firstValueFrom, of, throwError } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { editionInterceptor } from './edition.interceptor';
import { clearStoredEditionId, getStoredEditionId, setStoredEditionId } from './edition-courante';
import { EditionStore } from './edition.store';
import { NotificationService } from './notification.service';
import { SessionStore } from './session.store';

/** Runs the interceptor and hands back the request that reached the next handler. */
function intercept(url: string): HttpRequest<unknown> {
  const next = vi.fn().mockReturnValue(of(new HttpResponse()));
  TestBed.runInInjectionContext(() => editionInterceptor(new HttpRequest('GET', url), next));
  return next.mock.calls[0][0] as HttpRequest<unknown>;
}

describe('editionInterceptor', () => {
  afterEach(() => {
    clearStoredEditionId();
    sessionStorage.clear();
    localStorage.clear();
  });

  it('sends no header until an edition has been picked', () => {
    expect(intercept('/api/stands').headers.has('X-Edition-Id')).toBe(false);
  });

  it('tags backend calls with the stored edition', () => {
    localStorage.setItem('planning-equipes.editionId', 'ANNEE-2026');
    expect(intercept('/api/stands').headers.get('X-Edition-Id')).toBe('ANNEE-2026');
  });

  it('writes in the edition this tab shows, whatever another tab chose since', () => {
    setStoredEditionId('ANNEE-2026');
    // Another tab of this browser switches to 2025.
    localStorage.setItem('planning-equipes.editionId', 'ANNEE-2025');

    const next = vi.fn().mockReturnValue(of(new HttpResponse()));
    TestBed.runInInjectionContext(() =>
      editionInterceptor(new HttpRequest('PUT', '/api/stands/S1', {}), next),
    );

    expect((next.mock.calls[0][0] as HttpRequest<unknown>).headers.get('X-Edition-Id')).toBe(
      'ANNEE-2026',
    );
  });

  it('leaves non-API requests alone', () => {
    localStorage.setItem('planning-equipes.editionId', 'ANNEE-2026');
    expect(intercept('/i18n/messages.en.json').headers.has('X-Edition-Id')).toBe(false);
  });

  it('forgets a stored edition the server no longer knows, so the guard picks again', async () => {
    localStorage.setItem('planning-equipes.editionId', 'SUPPRIMEE');
    // A reload has just happened: the interceptor must not loop on another one.
    sessionStorage.setItem('planning-equipes.editionReload', String(Date.now()));
    const refusal = new HttpErrorResponse({
      status: 400,
      error: { message: 'inconnue', code: 'EDITION_INCONNUE' },
    });
    const next = vi.fn().mockReturnValue(throwError(() => refusal));

    await expect(
      firstValueFrom(
        TestBed.runInInjectionContext(() =>
          editionInterceptor(new HttpRequest('GET', '/api/stands'), next),
        ),
      ),
    ).rejects.toBe(refusal);
    expect(getStoredEditionId()).toBeNull();
  });

  it('keeps the stored edition on any other refusal', async () => {
    localStorage.setItem('planning-equipes.editionId', 'E1');
    const refusal = new HttpErrorResponse({ status: 400, error: { message: 'invalide' } });
    const next = vi.fn().mockReturnValue(throwError(() => refusal));

    await expect(
      firstValueFrom(
        TestBed.runInInjectionContext(() =>
          editionInterceptor(new HttpRequest('GET', '/api/stands'), next),
        ),
      ),
    ).rejects.toBe(refusal);
    expect(getStoredEditionId()).toBe('E1');
  });

  async function refuseInactive(admin: boolean): Promise<{
    notify: ReturnType<typeof vi.fn>;
    reload: ReturnType<typeof vi.fn>;
  }> {
    const notify = vi.fn();
    const reload = vi.fn().mockResolvedValue(undefined);
    TestBed.configureTestingModule({
      providers: [
        { provide: NotificationService, useValue: { notify } },
        { provide: EditionStore, useValue: { reload } },
        { provide: SessionStore, useValue: { isAdmin: () => admin } },
      ],
    });
    const refusal = new HttpErrorResponse({
      status: 409,
      error: { message: 'inactive', code: 'EDITION_INACTIVE' },
    });
    const next = vi.fn().mockReturnValue(throwError(() => refusal));

    await expect(
      firstValueFrom(
        TestBed.runInInjectionContext(() =>
          editionInterceptor(new HttpRequest('POST', '/api/planning/publication', null), next),
        ),
      ),
    ).rejects.toBe(refusal);
    await vi.waitFor(() => expect(reload).toHaveBeenCalled());
    return { notify, reload };
  }

  it('tells the user about an outward action refused by an inactive edition', async () => {
    const { notify, reload } = await refuseInactive(true);
    expect(notify).toHaveBeenCalledTimes(1);
    expect(notify.mock.calls[0][0]).toMatchObject({
      variant: 'error',
      lien: { route: '/editions' },
    });
    // The tab missed the deactivation: the editions are read again, the buttons grey out.
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('sends anybody but an administrator to one, with no link to a page that refuses them', async () => {
    const { notify } = await refuseInactive(false);
    expect(notify.mock.calls[0][0].message).toContain('Demandez à un administrateur');
    expect(notify.mock.calls[0][0].lien).toBeUndefined();
  });

  it('stays silent on any other 409', async () => {
    const notify = vi.fn();
    TestBed.configureTestingModule({
      providers: [{ provide: NotificationService, useValue: { notify } }],
    });
    const refusal = new HttpErrorResponse({ status: 409, error: { code: 'REFERENTIEL_FIGE' } });
    const next = vi.fn().mockReturnValue(throwError(() => refusal));

    await expect(
      firstValueFrom(
        TestBed.runInInjectionContext(() =>
          editionInterceptor(new HttpRequest('POST', '/api/stands', null), next),
        ),
      ),
    ).rejects.toBe(refusal);
    expect(notify).not.toHaveBeenCalled();
  });
});
