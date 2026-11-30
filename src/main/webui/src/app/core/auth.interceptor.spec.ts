import { HttpErrorResponse, HttpRequest, type HttpEvent } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection, signal } from '@angular/core';
import { DefaultUrlSerializer, Navigation, Router, UrlTree } from '@angular/router';
import { throwError, of, firstValueFrom, type Observable } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authInterceptor, loginUrl, safeReturnPath } from './auth.interceptor';
import { SESSION_DRAFT_STORAGE, draftKey, writeDraft } from './brouillon-formulaire';
import { memoryStorage } from './testing/brouillon';

class FakeRouter {
  navigateByUrl = vi.fn(() => Promise.resolve(true));
  readonly currentNavigation = signal<Navigation | null>(null);
  serializeUrl = (url: UrlTree) => new DefaultUrlSerializer().serialize(url);
}

/** Runs the interceptor on `url` with a next handler answering `status`. */
function interceptWithError(url: string, status: number): Observable<HttpEvent<unknown>> {
  const next = vi.fn().mockReturnValue(throwError(() => new HttpErrorResponse({ status, url })));
  return TestBed.runInInjectionContext(() => authInterceptor(new HttpRequest('GET', url), next));
}

describe('authInterceptor', () => {
  let router: FakeRouter;
  let sessionDrafts: ReturnType<typeof memoryStorage>;

  beforeEach(() => {
    // The interceptor reads the page's address for `?retour=`: start at the
    // root, whatever an earlier spec run in the same worker left there.
    window.history.replaceState(null, '', '/');
    router = new FakeRouter();
    sessionDrafts = memoryStorage();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: Router, useValue: router },
        { provide: SESSION_DRAFT_STORAGE, useValue: sessionDrafts },
      ],
    });
  });

  // Recovering an entry after the session expired is what the drafts are
  // for: the 401 keeps them, only the explicit logout purges (site/src/docs/installer/rgpd.md §7).
  it('keeps the session drafts on the 401 that sends to /login', async () => {
    writeDraft(sessionDrafts, draftKey('animateur', 'a1'), {}, null);

    await expect(firstValueFrom(interceptWithError('/api/stands', 401))).rejects.toBeTruthy();

    expect(router.navigateByUrl).toHaveBeenCalledWith('/login');
    expect(sessionDrafts).toHaveLength(1);
  });

  it('renvoie vers /login sur un 401 des API admin, en repropageant l’erreur', async () => {
    await expect(firstValueFrom(interceptWithError('/api/stands', 401))).rejects.toMatchObject({
      status: 401,
    });
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login');
  });

  it('carries the screen it was on, its tab and filters, to the login page', async () => {
    history.replaceState(null, '', '/animateurs?onglet=disponibilites&q=dupont');
    try {
      await expect(firstValueFrom(interceptWithError('/api/stands', 401))).rejects.toBeTruthy();
    } finally {
      history.replaceState(null, '', '/');
    }

    expect(router.navigateByUrl).toHaveBeenCalledWith(
      '/login?retour=%2Fanimateurs%3Fonglet%3Ddisponibilites%26q%3Ddupont',
    );
  });

  it('ne renvoie pas vers /login sur un 403 : un organisateur refusé reste dans l’application', async () => {
    await expect(firstValueFrom(interceptWithError('/api/stands', 403))).rejects.toMatchObject({
      status: 403,
    });
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('laisse tranquilles les routes publiques par conception', async () => {
    await expect(
      firstValueFrom(interceptWithError('/api/espace-animateur/jeton-1', 401)),
    ).rejects.toMatchObject({ status: 401 });
    await expect(firstValueFrom(interceptWithError('/api/auth/me', 401))).rejects.toMatchObject({
      status: 401,
    });
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('ne redirige ni sur un autre statut, ni hors /api', async () => {
    await expect(firstValueFrom(interceptWithError('/api/stands', 500))).rejects.toMatchObject({
      status: 500,
    });
    await expect(
      firstValueFrom(interceptWithError('/i18n/messages.en.json', 401)),
    ).rejects.toMatchObject({ status: 401 });
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('un appel réussi traverse sans détour', async () => {
    const next = vi.fn().mockReturnValue(of({ type: 0 } as HttpEvent<unknown>));
    const event = await firstValueFrom(
      TestBed.runInInjectionContext(() =>
        authInterceptor(new HttpRequest('GET', '/api/stands'), next),
      ),
    );
    expect(event).toEqual({ type: 0 });
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });
});

// The return after signing in again: the screen, its tab and its filters —
// and never another site.
describe('the return address', () => {
  it('keeps an internal path whole, query and fragment included', () => {
    expect(safeReturnPath('/journee?date=2026-07-15&vue=stand#x')).toBe(
      '/journee?date=2026-07-15&vue=stand#x',
    );
    expect(loginUrl('/animateurs?q=a')).toBe('/login?retour=%2Fanimateurs%3Fq%3Da');
    expect(loginUrl('/')).toBe('/login');
  });

  it.each([
    null,
    '',
    'https://evil.example/',
    '//evil.example',
    '/\\evil.example',
    '/\tevil',
    'javascript:alert(1)',
    'animateurs',
    '/login?retour=%2F',
  ])('sends %s home', (retour) => {
    expect(safeReturnPath(retour)).toBe('/');
  });
});
