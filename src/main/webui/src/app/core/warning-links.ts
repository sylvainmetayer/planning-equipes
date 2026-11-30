// The « Aller à… » links of the write-time warnings. The server says where each
// one is to be looked into (`Avertissement.targets`, typed screens and ids,
// never parsed from a sentence); this turns a target into an address the screen
// reads its filter from. A link only opens a screen: nothing is written on the
// user's behalf.

import { Avertissement, TargetScreen, WarningTarget } from './models';
import { LienNotification, NotifyOptions } from './notification.service';

/** The `?ids=` filter of a list, or none when the target names no row. */
function idsParam(ids: readonly string[]): Record<string, string> {
  return ids.length > 0 ? { ids: ids.join(',') } : {};
}

/** The screen a target opens, filtered on its rows. Exhaustive: a new screen does not compile without its link. */
export function linkOfTarget(target: WarningTarget): LienNotification {
  const screen: TargetScreen = target.screen;
  switch (screen) {
    case 'ANIMATEURS':
      return {
        route: '/animateurs',
        queryParams: idsParam(target.ids),
        libelle: $localize`:@@warning.link.animateurs:Aller aux animateurs concernés`,
      };
    case 'STAND':
      return {
        route: target.ids.length > 0 ? `/stands/${target.ids[0]}` : '/stands',
        libelle: $localize`:@@warning.link.stand:Aller au stand`,
      };
    case 'CRENEAUX':
      return {
        route: '/calendrier',
        queryParams: idsParam(target.ids),
        libelle: $localize`:@@warning.link.creneaux:Aller aux créneaux`,
      };
    case 'STANDS_RESERVE_MAJEURS':
      return {
        route: '/stands',
        queryParams: { majeurs: '1' },
        libelle: $localize`:@@warning.link.standsMajeurs:Aller aux stands réservés aux majeurs`,
      };
    case 'VERROUILLAGES':
      return {
        route: '/regles',
        queryParams: { onglet: 'verrouillages', ...idsParam(target.ids) },
        libelle: $localize`:@@warning.link.verrouillages:Aller aux verrouillages concernés`,
      };
    case 'VERROUILLAGES_ANIMATEURS':
      return {
        route: '/regles',
        queryParams: {
          onglet: 'verrouillages',
          ...(target.ids.length > 0 ? { animateur: target.ids.join(',') } : {}),
        },
        libelle: $localize`:@@warning.link.verrouillagesAnimateurs:Aller aux verrouillages de la personne`,
      };
  }
}

/** The distinct links of some warnings, in the order the server gave them. */
export function linksOf(avertissements: readonly Avertissement[]): LienNotification[] {
  const seen = new Set<string>();
  const links: LienNotification[] = [];
  for (const target of avertissements.flatMap((avertissement) => avertissement.targets ?? [])) {
    const link = linkOfTarget(target);
    const key = JSON.stringify([link.route, link.queryParams ?? {}]);
    if (!seen.has(key)) {
      seen.add(key);
      links.push(link);
    }
  }
  return links;
}

/** What a notification of these warnings offers: the first link, and the others next to it. */
export function linkOptionsOf(
  avertissements: readonly Avertissement[],
): Pick<NotifyOptions, 'lien' | 'autresLiens'> {
  const [lien, ...autresLiens] = linksOf(avertissements);
  return lien ? { lien, ...(autresLiens.length > 0 ? { autresLiens } : {}) } : {};
}
