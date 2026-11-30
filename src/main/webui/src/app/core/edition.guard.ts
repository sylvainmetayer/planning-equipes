// Picks the edition this browser works in before the admin shell loads, when
// nothing was ever picked. The server never chooses for a request that names
// no edition (ADR 0072): it refuses it, so the choice has to be made here,
// once, before any screen fires a request.

import { Injector, inject } from '@angular/core';
import { CanActivateFn, Router, UrlTree } from '@angular/router';
import { EditionsApi } from './api/editions-api';
import { Edition } from './models';
import {
  getStoredEditionId,
  setStoredEditionId,
  setStoredEditionIdAndOpen,
} from './edition-courante';
import { SessionStore } from './session.store';

/** The query parameter a link printed by the server names its edition with (`ApplicationLinks`). */
export const EDITION_LINK_PARAM = 'edition';

/**
 * The edition a browser that never chose lands in: the active one — the
 * event under way — or, between two events, the most recently created one.
 * `null` only for an empty list, which the server never answers (the last
 * edition cannot be deleted).
 */
export function firstEditionChoice(editions: readonly Edition[]): Edition | null {
  return editions.find((edition) => edition.active) ?? editions.at(-1) ?? null;
}

/**
 * Lets the admin shell load once an edition is stored. A stored choice is
 * trusted as is: if it names an edition someone deleted, the server answers
 * `EDITION_INCONNUE` and `editionInterceptor` starts over from here. A failed
 * listing (a 401 on an expired session) lets the navigation go on — the
 * auth interceptor is already on its way to /login.
 *
 * A link naming its edition (`?edition=`, a mail's) is settled here, before
 * any screen reads or writes: the tab's own edition opens it as is; another
 * one the account may read is asked first — « l'ouvrir ? » switches this tab,
 * a refusal lands on the home screen of the tab's edition; one it may not read
 * is said without naming it. Either way no screen opens in an edition the
 * link is not about.
 */
export const editionChosenGuard: CanActivateFn = (route, state) => {
  const linked = route.queryParamMap.get(EDITION_LINK_PARAM);
  if (!linked) {
    return chooseEditionIfNone(inject(EditionsApi), inject(SessionStore)).then(() => true);
  }
  return openLink(linked, state.url, inject(Injector));
};

export async function openLink(
  linked: string,
  url: string,
  injector: Injector,
): Promise<UrlTree | false> {
  const editionsApi = injector.get(EditionsApi);
  const session = injector.get(SessionStore);
  const router = injector.get(Router);
  const withoutEdition = router.parseUrl(url);
  delete withoutEdition.queryParams[EDITION_LINK_PARAM];
  let editions: Edition[];
  try {
    editions = await editionsApi.list();
  } catch {
    return withoutEdition; // Reported by the interceptors: nothing to compare.
  }
  const target = editions.find((edition) => edition.id === linked);
  const onglet = getStoredEditionId();
  if (!target) {
    await chooseEditionIfNone(editionsApi, session);
    const { NotificationService } = await import('./notification.service');
    injector.get(NotificationService).notify({
      title: $localize`:@@edition.lien.horsDroits.titre:Lien non ouvert`,
      message: $localize`:@@edition.lien.horsDroits:Ce lien concerne une édition que ce compte ne peut pas ouvrir, ou qui n'existe plus.`,
      variant: 'warning',
    });
    return router.parseUrl('/');
  }
  if (target.id === onglet) {
    return withoutEdition;
  }
  if (!onglet) {
    // A browser that never chose: the link chooses.
    setStoredEditionId(target.id);
    await session.refresh();
    return withoutEdition;
  }
  const { ConfirmService } = await import('../shared/confirm-dialog');
  const nom = target.nom;
  const courant = editions.find((edition) => edition.id === onglet)?.nom ?? '';
  const confirmed = await injector.get(ConfirmService).ask({
    title: $localize`:@@edition.lien.question:Ce lien concerne l'édition ${nom}:nom: : l'ouvrir ?`,
    message: $localize`:@@edition.lien.explication:Cet onglet travaille sur ${courant}:courant:. L'ouvrir fait passer cet onglet sur ${nom}:nom: ; sinon, vous restez sur l'accueil de ${courant}:courant:.`,
    confirmLabel: $localize`:@@edition.lien.ouvrir:Ouvrir`,
    cancelLabel: $localize`:@@edition.lien.rester:Rester`,
  });
  if (!confirmed) {
    return router.parseUrl('/');
  }
  // A full load, as any switch: no screen keeps the previous edition's rows.
  setStoredEditionIdAndOpen(target.id, router.serializeUrl(withoutEdition));
  return false;
}

/**
 * Stores a first choice when the browser holds none; never fails. The session
 * was read before, naming no edition: it is read again, since whether it only
 * reads is said per edition.
 */
async function chooseEditionIfNone(editionsApi: EditionsApi, session: SessionStore): Promise<void> {
  if (getStoredEditionId()) {
    return;
  }
  try {
    const choice = firstEditionChoice(await editionsApi.list());
    if (choice) {
      setStoredEditionId(choice.id);
      await session.refresh();
    }
  } catch {
    // Reported by the interceptors; nothing to choose from.
  }
}
