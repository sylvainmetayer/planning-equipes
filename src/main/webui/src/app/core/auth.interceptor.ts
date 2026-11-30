import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { throwError } from 'rxjs';
import { catchError } from 'rxjs/operators';

/**
 * Sends the visitor to /login whenever an admin API call answers 401: the
 * session is missing or expired (issue #165). A 403 is not a login problem —
 * an organiser is refused the instance's settings and keeps working — so it
 * stays an error the screen shows; the person signed in with no right at all is
 * taken to /login by `SessionStore` once the session is read. The espace
 * animateur, the wall display and the auth endpoints are left alone: they are
 * public by design, a 401 there would be a real error to surface, not a login
 * redirect.
 *
 * The drafts are left alone: recovering an entry after the session expired
 * is what they are for, and the fiche animateur's lives in this tab's
 * sessionStorage, which nobody else reads. Only the explicit logout purges
 * them (site/src/docs/installer/rgpd.md §7).
 *
 * The address the visitor was on — or going to, when a navigation's own call
 * was refused — rides along as `?retour=`, so signing in again lands back on
 * the screen, its tab and its filters (`safeReturnPath` keeps it internal).
 */
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const router = inject(Router);
  return next(request).pipe(
    catchError((error: unknown) => {
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        request.url.startsWith('/api/') &&
        !request.url.startsWith('/api/espace-animateur/') &&
        !request.url.startsWith('/api/mural/') &&
        !request.url.startsWith('/api/auth/')
      ) {
        const navigation = router.currentNavigation();
        const target = navigation
          ? router.serializeUrl(navigation.extractedUrl)
          : location.pathname + location.search + location.hash;
        // Already on the way to /login: a second refusal must not overwrite the return.
        if (!target.startsWith('/login')) {
          void router.navigateByUrl(loginUrl(target));
        }
      }
      return throwError(() => error);
    }),
  );
};

/** The login page, told where to come back to — nowhere when that is the home screen. */
export function loginUrl(target: string): string {
  const retour = safeReturnPath(target);
  return retour === '/' ? '/login' : `/login?retour=${encodeURIComponent(retour)}`;
}

/**
 * A path of this application to come back to after signing in, never another
 * site: anything else — absolute, protocol-relative, a backslash or a control
 * character a browser would read as `//`, the login page itself — is the home
 * screen. The server holds the same rule for the provider's return
 * (`AuthResource.safeReturn`).
 */
export function safeReturnPath(retour: string | null | undefined): string {
  if (
    !retour ||
    !retour.startsWith('/') ||
    retour.startsWith('//') ||
    // eslint-disable-next-line no-control-regex -- the control characters are what is refused
    /[\\\u0000-\u001f]/.test(retour)
  ) {
    return '/';
  }
  try {
    const base = 'https://retour.invalid';
    if (new URL(retour, base).origin !== base) {
      return '/';
    }
  } catch {
    return '/';
  }
  return /^\/login(?:[/?#]|$)/.test(retour) ? '/' : retour;
}
