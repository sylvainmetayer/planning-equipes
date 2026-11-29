import { inject } from '@angular/core';
import { editionChosenGuard } from './core/edition.guard';
import { etapeEnCoursGuard } from './core/fil-edition.guard';
import { responsableGuard } from './core/responsable.guard';
import { CanActivateFn, Params, RedirectFunction, Router, Routes } from '@angular/router';
import { TODAY_ANCHOR } from './core/date-mock.service';
import type { AnimateursPage } from './pages/animateurs/animateurs-page';
import { IMPORT_CARDS } from './pages/imports/imports';
import type { ReglesPage } from './pages/regles/regles-page';
import type { StandFichePage } from './pages/stand-fiche/stand-fiche-page';

/**
 * One route per functional block; every page is lazy-loaded. A `title` names
 * the page and nothing else: the product name is appended by
 * `core/branding-title.strategy.ts`, from the deployment's configuration. Admin pages live
 * under the admin shell (toolbar + drawer, behind the admin session); /login,
 * the espace animateur (issue #165) and the wall display render standalone,
 * without any admin chrome or polling.
 */
/**
 * The four day screens and the four diagnostic screens became one page each:
 * their addresses redirect and carry their query params along, renamed where
 * the new page owns the key (`vue` was the rail's own selector, it now names
 * the rendering; `jour` is understood by the page for the bookmarks that carry
 * it). A bookmark, a link of the help or a link printed elsewhere still lands
 * on the screen it named.
 */
/** How a former screen's query param travels: its key renamed, and its values translated when they changed too. */
type ParamRename = string | { key: string; values: Record<string, string> };

/** A query param as `String()` would print it: a repeated param is joined by commas. */
function paramText(value: string | readonly string[]): string {
  return typeof value === 'string' ? value : value.join(',');
}

/**
 * A former screen the Planning page (`/journee`) absorbed: its address lands
 * there with the params that name the axis and the rendering, and carries
 * every other param along — renamed where the page owns the key under another
 * name, dropped where it names nothing any more (`''`). A param the former
 * screen gave never overrides the ones that say where it landed.
 */
function redirectToPlanning(
  fixed: Record<string, string>,
  renames: Record<string, ParamRename> = {},
): RedirectFunction {
  return ({ queryParams }) => {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(fixed)) {
      params.set(key, value);
    }
    for (const [key, value] of Object.entries(queryParams)) {
      if (value === undefined || value === null) {
        continue;
      }
      const rename = renames[key];
      const renamedKey = typeof rename === 'string' ? rename : (rename?.key ?? key);
      const text = paramText(value);
      const renamedValue = typeof rename === 'object' ? (rename.values[text] ?? text) : text;
      if (renamedKey !== '' && !(renamedKey in fixed)) {
        params.set(renamedKey, renamedValue);
      }
    }
    const query = params.toString();
    return query ? `/journee?${query}` : '/journee';
  };
}

function redirectToJournee(
  vue: string,
  renames: Record<string, ParamRename> = {},
  mode?: string,
): RedirectFunction {
  return redirectToPlanning(mode ? { vue, mode } : { vue }, renames);
}

/**
 * The Heatmap drew stands × days, or animateurs × days under `view=animateur`:
 * the two grids of the Planning page (issue #713).
 */
const heatmapToPlanning: RedirectFunction = (route) =>
  redirectToPlanning(
    { axe: route.queryParams['view'] === 'animateur' ? 'personne' : 'stand' },
    { view: '' },
  )(route);

/**
 * The Heures screen sorted by its payroll columns, under names of its own:
 * « Par personne » sorts by the fields of the reports it joins.
 */
const HOURS_SORT: Record<string, string> = {
  animateur: 'nom',
  total: 'heuresTotal',
  dimanche: 'heuresDimanche',
  jourFerie: 'heuresJourFerie',
  nuit: 'heuresNuit',
};

/**
 * The Équité table and the Heures report are the Diagnostic's Charge tab: their
 * addresses land on it with the state the tab reads (the sort, the empty
 * columns, the people without rest, the plan the hours are read on, the name
 * filter) and nothing else. `values` renames the values of
 * a sort the former screen wrote under names of its own.
 */
const CHARGE_KEYS = ['q', 'sort', 'dir', 'colonnes', 'sansRepos', 'source'] as const;

export function chargeUrl(queryParams: Params, sortValues: Record<string, string> = {}): string {
  const params = new URLSearchParams({ onglet: 'charge' });
  for (const key of CHARGE_KEYS) {
    const value = queryParams[key];
    if (value !== undefined && value !== null && value !== '') {
      const text = paramText(value as string | readonly string[]);
      // The former screens filtered on `q`, the tab on `nom` (`q` is the Risques tab's).
      params.set(
        key === 'q' ? 'nom' : key,
        key === 'sort' && Object.hasOwn(sortValues, text) ? sortValues[text] : text,
      );
    }
  }
  return `/diagnostic?${params.toString()}`;
}

/**
 * The breaks and the meals are the Diagnostic's « Repas et pauses » tab. A day
 * the former address named — `jour`, or the Planning page's `date` — goes along
 * as the tab's `jour`; the other keys of the former views are not the tab's.
 */
export function repasPausesUrl(queryParams: Params): string {
  const jour = [queryParams['jour'], queryParams['date']].find(
    (valeur) => typeof valeur === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(valeur),
  );
  const suffixe = jour ? `&jour=${jour}` : '';
  return `/diagnostic?onglet=repas-pauses${suffixe}`;
}

const equiteToCharge: RedirectFunction = (route) =>
  equityFicheUrl(route.queryParams) ?? chargeUrl(route.queryParams, { animateur: 'nom' });

function redirectToDiagnostic(onglet: string): RedirectFunction {
  return redirectToOnglet('diagnostic', onglet);
}

/**
 * A former screen that became a tab: its address keeps its own query params
 * and gains the `onglet`; `dropped` names the params of a view that did not
 * survive the move.
 */
function redirectToOnglet(
  page: string,
  onglet: string,
  dropped: readonly string[] = [],
): RedirectFunction {
  return ({ queryParams }) => {
    const params = new URLSearchParams();
    params.set('onglet', onglet);
    for (const [key, valeur] of Object.entries(queryParams)) {
      if (key !== 'onglet' && !dropped.includes(key) && valeur !== undefined && valeur !== null) {
        params.set(key, paramText(valeur));
      }
    }
    return `/${page}?${params.toString()}`;
  };
}

/**
 * The bench — the Banc de touche screen, then the `banc` tab of the
 * Diagnostic — became « Qui peut tenir ce siège ? » in the Siège panel of the
 * Journée. Its addresses land there with their `creneau` and `stand`: the
 * page resolves them to a seat, moves to its day and opens the panel on it.
 */
export function benchToJournee(queryParams: Params): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(queryParams)) {
    if (key !== 'onglet' && value !== undefined && value !== null) {
      params.set(key, paramText(value as string | readonly string[]));
    }
  }
  const query = params.toString();
  return query ? `/journee?${query}` : '/journee';
}

/**
 * `/timeline?animateur=X`: the « Timeline animateur » screen became the
 * « Planning » section of the fiche, which the address opens; without a person
 * it lands on the list the fiches are reached from.
 */
export function timelineToFiche(queryParams: Params): string {
  const animateur = queryParams['animateur'];
  const id = typeof animateur === 'string' ? animateur.trim() : '';
  return id ? `/animateurs/${encodeURIComponent(id)}?section=timeline` : '/animateurs';
}

/**
 * `/stands?edit=S1` — the eight links that name a stand to fix (a problem, a
 * warning, the combined calendar…): the stand has a page of its own, which
 * the link opens with its identity form. The locations tab keeps its own
 * `edit`, which names a location.
 */
export function standEditToFicheUrl(queryParams: Params): string | null {
  const edit = queryParams['edit'];
  if (typeof edit !== 'string' || edit.trim() === '' || queryParams['onglet'] !== undefined) {
    return null;
  }
  return `/stands/${encodeURIComponent(edit.trim())}?modifier=1`;
}

/**
 * The former opening hours screen (`/ouvertures`, then the « Horaires des
 * stands » tab of `/calendrier`) is gone with its grid: an address of it lands on
 * the fiche of the stand it names (`stand`, else the first of `stands`), or on
 * the list of the stands.
 */
export function openingsToStandsUrl(queryParams: Params): string {
  const named = [queryParams['stand'], String(queryParams['stands'] ?? '').split(',')[0]]
    .map((value) => (typeof value === 'string' ? value.trim() : ''))
    .find((value) => value !== '');
  return named ? `/stands/${encodeURIComponent(named)}` : '/stands';
}

/** Guard of `/calendrier`: `?onglet=horaires`, the retired tab, is redirected. */
export const retiredHorairesTab: CanActivateFn = (route) =>
  route.queryParamMap.get('onglet') === 'horaires'
    ? inject(Router).parseUrl(openingsToStandsUrl(route.queryParams))
    : true;

export const standEditToFiche: CanActivateFn = (route) => {
  const url = standEditToFicheUrl(route.queryParams);
  return url ? inject(Router).parseUrl(url) : true;
};

/**
 * `/equite?vue=fiche&animateur=X`: the « Fiche » reading of the Équité screen
 * — one person's indicators and the radar — lives on the fiche animateur now,
 * in its « Charge et équité » section, the radar's `axes` and `comparer`
 * kept. Null for any other address of `/equite`, which is the person axis of
 * the Planning page.
 */
export function equityFicheUrl(queryParams: Params): string | null {
  const animateur = queryParams['animateur'];
  const id = typeof animateur === 'string' ? animateur.trim() : '';
  if (queryParams['vue'] !== 'fiche' || !id) {
    return null;
  }
  const params = new URLSearchParams({ section: 'equite' });
  for (const key of ['axes', 'comparer']) {
    const value = queryParams[key];
    if (value !== undefined && value !== null && value !== '') {
      params.set(key, paramText(value as string | readonly string[]));
    }
  }
  return `/animateurs/${encodeURIComponent(id)}?${params.toString()}`;
}

/**
 * The views the Planning page gave up in 4.0 (it keeps Jour, Stand, Personne
 * and Carte): their addresses land on the screen that holds their reading
 * today — the synthesis of « Par personne » in the Diagnostic's Charge, the
 * table by game category in the Diagnostic's Besoin, the
 * breaks and the meals in the Diagnostic's « Repas et pauses », what changed since the publication
 * on the day's row of Diffuser — until the screens built for them exist
 * (Besoin). A day named by `date` (or an ISO `jour`) goes
 * along where the target reads one.
 */
export function planningFormerViewUrl(queryParams: Params): string | null {
  const text = (key: string): string => {
    const value = queryParams[key];
    return typeof value === 'string' ? value : '';
  };
  if (text('axe') === 'typologie') {
    return '/diagnostic?onglet=besoin&section=typologie';
  }
  // The person axis read as a synthesis — `rendu`, the 3.x `vue`, or the summary
  // sort and `colonnes=toutes` the links written before it had a name carry.
  const personAxis = text('vue') === 'personne' || text('axe') === 'personne';
  const rendu =
    text('rendu') ||
    (['jour', 'stand', 'personne', 'carte'].includes(text('vue')) ? '' : text('vue'));
  const impliedSort = text('sort') !== '' && text('sort') !== 'nom';
  if (
    personAxis &&
    (rendu === 'synthese' || (rendu === '' && (impliedSort || text('colonnes') === 'toutes')))
  ) {
    return chargeUrl(queryParams);
  }
  switch (text('vue')) {
    case 'pauses':
      return repasPausesUrl(queryParams);
    case 'changements': {
      const jour = [text('date'), text('jour')].find((valeur) =>
        /^\d{4}-\d{2}-\d{2}$/.test(valeur),
      );
      return `/publication?onglet=envoyer${jour ? `&jour=${jour}` : ''}`;
    }
    default:
      return null;
  }
}

export const planningFormerViews: CanActivateFn = (route) => {
  const url = planningFormerViewUrl(route.queryParams);
  return url ? inject(Router).parseUrl(url) : true;
};

/** `/diagnostic?onglet=banc…`: the tab is gone, its address goes to the Journée. */
export const benchTabToJournee: CanActivateFn = (route) =>
  route.queryParamMap.get('onglet') === 'banc'
    ? inject(Router).parseUrl(benchToJournee(route.queryParams))
    : true;

/** A renamed page: its former address lands on the new one, every query param along. */
function redirectKeepingQuery(path: string): RedirectFunction {
  return ({ queryParams }) => {
    const params = new URLSearchParams();
    for (const [key, valeur] of Object.entries(queryParams)) {
      if (valeur !== undefined && valeur !== null) {
        params.set(key, paramText(valeur));
      }
    }
    const query = params.toString();
    return query ? `/${path}?${query}` : `/${path}`;
  };
}

/**
 * A former screen of what Fichiers gathers: its address lands on a tab of the
 * page (`onglet`), and on one card of the Importer tab (`cible`) when the
 * former screen named one — the Imports page's own `onglet` becomes that
 * `cible`, unless that card was withdrawn in 4.0 (the CSV of every referential
 * but the animateurs', the stand matrix): the address then lands on the tab
 * alone. Every other query param travels along.
 */
function redirectToFichiers(onglet: string, importCard?: string): RedirectFunction {
  return ({ queryParams, fragment }) => {
    const params = new URLSearchParams();
    // The end-of-event archive was a fragment of the Export page.
    params.set('onglet', fragment === 'archive-evenement' ? 'archive' : onglet);
    const former = queryParams['onglet'];
    const formerCard = onglet === 'importer' && former ? paramText(former) : undefined;
    const card =
      importCard ??
      (formerCard !== undefined && (IMPORT_CARDS as readonly string[]).includes(formerCard)
        ? formerCard
        : undefined);
    if (card !== undefined) {
      params.set('cible', card);
    }
    for (const [key, valeur] of Object.entries(queryParams)) {
      if (key !== 'onglet' && key !== 'cible' && valeur !== undefined && valeur !== null) {
        params.set(key, paramText(valeur));
      }
    }
    return `/fichiers?${params.toString()}`;
  };
}

/**
 * The two tabs Débogage gave up to Fichiers — the bundled scenarios and the
 * YAML validator — redirect before the page is built, and so does the
 * simulated clock's field (`?focus=date-du-jour`, the toolbar's former link),
 * which lives in Paramètres › Instance now; every other address of `/debug`
 * is served as it is.
 */
const FORMER_DEBUG_TABS: Readonly<Record<string, string>> = {
  donnees: 'exemples',
  yaml: 'verifier',
};

/**
 * `/aujourdhui?onglet=realise`, the tab the realised had until 4.0, lands on
 * the Mesures d'édition, its other query params kept.
 */
export const redirectFormerRealiseTab: CanActivateFn = (route) => {
  if (route.queryParamMap.get('onglet') !== 'realise') {
    return true;
  }
  const queryParams = { ...route.queryParams };
  delete queryParams['onglet'];
  return inject(Router).createUrlTree(['/mesures'], { queryParams });
};

function redirectFormerDebugTabs(route: { queryParamMap: { get(name: string): string | null } }) {
  if (route.queryParamMap.get('focus') === TODAY_ANCHOR) {
    return inject(Router).createUrlTree(['/parametres'], {
      queryParams: { onglet: 'instance', focus: TODAY_ANCHOR },
    });
  }
  // Own keys only: `?onglet=constructor` must not read Object's prototype.
  const tab = route.queryParamMap.get('onglet') ?? '';
  const card = Object.hasOwn(FORMER_DEBUG_TABS, tab) ? FORMER_DEBUG_TABS[tab] : null;
  return card === null
    ? true
    : inject(Router).createUrlTree(['/fichiers'], {
        queryParams: { onglet: 'importer', cible: card },
      });
}

/**
 * `/constraints` became « Règles du planning » (`/regles`). The rule a link
 * named — `?regle=` from a « Que faire ? » action, or the `#rule` anchor the
 * card of a rule used to carry — becomes the `regle` the page opens its panel
 * on; the page picks the tab from the rule itself, which a redirection cannot
 * know. A `#categorie-…` anchor named a card that no longer exists: dropped.
 */
export const redirectConstraintsToRegles: RedirectFunction = ({ queryParams, fragment }) => {
  const params = new URLSearchParams();
  for (const [key, valeur] of Object.entries(queryParams)) {
    if (valeur !== undefined && valeur !== null) {
      params.set(key, paramText(valeur));
    }
  }
  if (!params.has('regle') && fragment && !fragment.startsWith('categorie-')) {
    params.set('regle', fragment);
  }
  // The former screen listed the rules first: `onglet=regles` is the tab that does.
  if (!params.has('regle') && !params.has('onglet')) {
    params.set('onglet', 'regles');
  }
  return `/regles?${params.toString()}`;
};

/** `/editions/comparer?a=&b=` → the « Éditions » view of `/comparer`, with its pair. */
export const redirectEditionComparison: RedirectFunction = ({ queryParams }) => {
  const params = new URLSearchParams({ vue: 'editions' });
  for (const key of ['a', 'b']) {
    const value = queryParams[key];
    if (typeof value === 'string' && value) {
      params.set(key, value);
    }
  }
  return `/comparer?${params.toString()}`;
};

/**
 * `/kpi` (the Autopsie) became « Versions du plan » (issue #702). Its
 * `?edition=*` listed every edition's solves, which the page still does under
 * `?editions=toutes`; a single edition, a rank of the replay or a dosage
 * filter has nothing left to land on.
 */
export const redirectKpiToVersions: RedirectFunction = ({ queryParams }) =>
  queryParams['edition'] === '*'
    ? '/journee?onglet=versions&editions=toutes'
    : '/journee?onglet=versions';

/**
 * The Solveur page became the « Calculer » tab of the Planning page (4.0), and
 * its « Versions du plan » tab the Planning's neighbouring one: the address
 * lands on the tab it named, its other params kept (`editions=toutes`, a 3.x
 * `comparer=` the versions screen sends on to « Comparer deux versions »).
 */
export const redirectSolveurToPlanning: RedirectFunction = (route) =>
  redirectToOnglet(
    'journee',
    route.queryParams['onglet'] === 'versions' ? 'versions' : 'calculer',
  )(route);

/**
 * Paramètres became four sections (`/api/parametres/{section}`): the legal
 * parameters are its « Légal » tab, the automatic e-mails its « Notifications »
 * one — reached by the former `?onglet=emails` or by the `#emails` anchor of
 * « Édition » — and the solve budget its « Calcul » one, which was a tab of
 * Règles du planning (`redirectCalculToParametres`). A bookmark lands where the
 * setting went, the other query params kept; `globaux` is read as `instance` by
 * the page itself.
 */
export const parametresOngletsDeplaces: CanActivateFn = (route) => {
  const onglet = route.queryParamMap.get('onglet');
  const verslNotifications =
    onglet === 'emails' ||
    ((onglet === null || onglet === 'edition') && route.fragment === 'emails');
  if (onglet !== 'legaux' && !verslNotifications) {
    return true;
  }
  const router = inject(Router);
  const queryParams: Record<string, string> = {};
  for (const key of route.queryParamMap.keys) {
    if (key !== 'onglet') {
      queryParams[key] = route.queryParamMap.getAll(key).join(',');
    }
  }
  return router.createUrlTree(['/parametres'], {
    queryParams: { ...queryParams, onglet: onglet === 'legaux' ? 'legal' : 'notifications' },
  });
};

/** `/regles?onglet=calcul` became « Paramètres › Calcul »: any other tab of Règles opens as it is. */
export const redirectCalculToParametres: CanActivateFn = (route) => {
  if (route.queryParamMap.get('onglet') !== 'calcul') {
    return true;
  }
  const queryParams: Record<string, string> = {};
  for (const key of route.queryParamMap.keys) {
    queryParams[key] = route.queryParamMap.getAll(key).join(',');
  }
  return inject(Router).createUrlTree(['/parametres'], { queryParams });
};

/**
 * `/diagnostic?onglet=fragilite|former|tension…`: the three are sections of the
 * Risques tab now — the address opens that tab scrolled to the section
 * (`section=`), its other params kept (the fragility filters, the day) — as
 * does `?onglet=besoin&section=former`, where « À former » sat before.
 */
export const formerTabsToRisques: CanActivateFn = (route) => {
  const onglet = route.queryParamMap.get('onglet');
  // P82's landing on « À former », the foot of Besoin before it moved here.
  if (onglet === 'besoin' && route.queryParamMap.get('section') === 'former') {
    return inject(Router).parseUrl(risquesUrl('former', route.queryParams));
  }
  if (onglet !== 'fragilite' && onglet !== 'former' && onglet !== 'tension') {
    return true;
  }
  return inject(Router).parseUrl(risquesUrl(onglet, route.queryParams));
};

/** The Risques tab on one section, the other params travelling with it. */
function risquesUrl(section: string, queryParams: Params): string {
  const params = new URLSearchParams();
  params.set('onglet', 'risques');
  params.set('section', section);
  for (const [key, value] of Object.entries(queryParams)) {
    if (key !== 'onglet' && key !== 'section' && value !== undefined && value !== null) {
      params.set(key, paramText(value as string | readonly string[]));
    }
  }
  return `/diagnostic?${params.toString()}`;
}

/**
 * The Marge disponible screen became two places of the Diagnostic: its « avant »
 * reading is a column of Besoin, its « après » and « tension » readings merged
 * into the Tension section of Risques. `mode` names where, and goes; every
 * other param travels.
 */
export function margeToDiagnostic(queryParams: Params): string {
  const mode = queryParams['mode'];
  if (mode === 'apres' || mode === 'tension') {
    return risquesUrl('tension', { ...queryParams, mode: undefined });
  }
  const params = new URLSearchParams();
  params.set('onglet', 'besoin');
  for (const [key, value] of Object.entries(queryParams)) {
    if (key !== 'mode' && key !== 'onglet' && value !== undefined && value !== null) {
      params.set(key, paramText(value as string | readonly string[]));
    }
  }
  return `/diagnostic?${params.toString()}`;
}

// `data.aide` names the section of the guide (`pages/aide/content/`) the toolbar's « ? » opens on that screen.
const adminRoutes: Routes = [
  {
    // The application opens on the step in progress (the thread of the edition):
    // `/` leads to its landing. The former home — where the edition stands in
    // its cycle (issue #485) — stays the way in of an empty edition and the
    // fallback when the state cannot be read; its address is `/etat-edition`.
    path: '',
    pathMatch: 'full',
    title: () => $localize`:@@route.accueil:État de l'édition`,
    data: { aide: 'ecran-accueil' },
    canActivate: [etapeEnCoursGuard],
    loadComponent: () => import('./pages/accueil/accueil-page').then((m) => m.AccueilPage),
  },
  {
    path: 'etat-edition',
    title: () => $localize`:@@route.accueil:État de l'édition`,
    data: { aide: 'ecran-accueil' },
    loadComponent: () => import('./pages/accueil/accueil-page').then((m) => m.AccueilPage),
  },
  {
    // « Relire »: the day book, one line per day of the edition with its state…
    path: 'relire',
    title: () => $localize`:@@route.relire:Relire`,
    data: { aide: 'ecran-planning' },
    loadComponent: () => import('./pages/relire/relire-page').then((m) => m.RelirePage),
  },
  {
    // …the reports that cover every day, in three groups…
    path: 'relire/edition',
    title: () => $localize`:@@route.relireEdition:Toute l'édition`,
    data: { aide: 'ecran-problemes' },
    loadComponent: () =>
      import('./pages/relire/relire-edition-page').then((m) => m.RelireEditionPage),
  },
  {
    // …and one page per day (`AAAA-MM-JJ`).
    path: 'relire/:date',
    title: () => $localize`:@@route.relireJour:Journée à relire`,
    data: { aide: 'ecran-planning' },
    loadComponent: () => import('./pages/relire/relire-jour-page').then((m) => m.RelireJourPage),
  },
  // The Solveur page is the « Calculer » tab of the Planning page since 4.0,
  // its « Versions du plan » the tab beside it.
  { path: 'solveur', redirectTo: redirectSolveurToPlanning },
  {
    path: 'debug',
    title: () => $localize`:@@route.debug:Débogage`,
    data: { aide: 'ecran-debug' },
    canActivate: [redirectFormerDebugTabs],
    loadComponent: () => import('./pages/debug/debug-page').then((m) => m.DebugPage),
  },
  // The alerts, the anomalies of the referential and the history of the
  // application's messages are one feed under « À traiter aujourd'hui » of the
  // home screen: the bell lands there, the former address on its messages.
  { path: 'notifications', redirectTo: () => '/etat-edition?type=messages#a-traiter' },
  {
    // The event day's hub (ADR 0066): what « Mode jour J » became.
    path: 'aujourdhui',
    title: () => $localize`:@@route.aujourdhui:Aujourd'hui`,
    data: { aide: 'ecran-aujourdhui' },
    canActivate: [redirectFormerRealiseTab],
    loadComponent: () => import('./pages/jour-j/jour-j-page').then((m) => m.JourJPage),
  },
  {
    // What an edition leaves behind (issue #272): the realised against the
    // published plan, and the indicators of its solves, as two views
    // (`?vue=realise`, the default, or `?vue=indicateurs`).
    path: 'mesures',
    title: () => $localize`:@@route.mesures:Mesures d'édition`,
    data: { aide: 'ecran-mesures' },
    loadComponent: () => import('./pages/mesures/mesures-page').then((m) => m.MesuresPage),
  },
  // The former address, kept for the bookmarks and the links already sent;
  // its query parameters travel with it.
  { path: 'jour-j', redirectTo: redirectKeepingQuery('aujourdhui') },
  // The gap between the published plan and the plan held, per stand and per
  // elapsed day, was the « Réalisé vs planifié » tab of Aujourd'hui: it is a
  // view of the Mesures d'édition since 4.0.
  { path: 'realise', redirectTo: redirectKeepingQuery('mesures') },
  {
    path: 'diagnostic',
    title: () => $localize`:@@route.diagnostic:Diagnostic`,
    data: {
      aide: 'ecran-problemes',
      aideOnglets: {
        besoin: 'ecran-besoin',
        risques: 'ecran-risques',
        charge: 'ecran-charge',
        'repas-pauses': 'ecran-repas-pauses',
        conformite: 'ecran-conformite',
      },
    },
    canActivate: [benchTabToJournee, formerTabsToRisques],
    // An old `onglet=` followed from inside the page changes the query alone:
    // the redirections above must run on it too, not only on the way in.
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
    loadComponent: () => import('./pages/diagnostic/diagnostic-page').then((m) => m.DiagnosticPage),
  },
  // The screens the Diagnostic page gathers, kept for the bookmarks; the
  // bench's own went on to the Journée with it.
  { path: 'problemes', redirectTo: redirectToDiagnostic('problemes') },
  { path: 'staffing', redirectTo: redirectToDiagnostic('besoin') },
  { path: 'fragilite', redirectTo: ({ queryParams }) => risquesUrl('fragilite', queryParams) },
  { path: 'marge', redirectTo: ({ queryParams }) => margeToDiagnostic(queryParams) },
  { path: 'banc-de-touche', redirectTo: ({ queryParams }) => benchToJournee(queryParams) },
  {
    path: 'echanges',
    title: () => $localize`:@@route.echanges:Échanges`,
    data: { aide: 'ecran-echanges', aideOnglets: { stats: 'ecran-echanges-stats' } },
    loadComponent: () => import('./pages/echanges/echanges-page').then((m) => m.EchangesPage),
  },
  // What the animateurs declared became a tab of Animateurs, its covoiturage tab kept.
  {
    path: 'disponibilites',
    redirectTo: (route) =>
      redirectToOnglet(
        'animateurs',
        route.queryParams['onglet'] === 'covoiturage' ? 'covoiturage' : 'disponibilites',
      )(route),
  },
  // Not `/mcp`: that very path is the backend's MCP transport endpoint. The
  // screen became the « MCP » tab of Paramètres.
  { path: 'mcp-client', redirectTo: redirectToOnglet('parametres', 'mcp') },
  {
    path: 'parametres',
    title: () => $localize`:@@route.parametres:Paramètres`,
    data: {
      aide: 'ecran-edition',
      aideOnglets: {
        notifications: 'ecran-notifications',
        legal: 'ecran-legal',
        organisation: 'ecran-organisation',
        calcul: 'ecran-calcul',
        mural: 'ecran-mural',
        comptes: 'ecran-comptes',
        instance: 'ecran-instance',
        historique: 'ecran-historique',
        connexions: 'ecran-connexions',
        mcp: 'assistant-mcp',
      },
    },
    canActivate: [parametresOngletsDeplaces],
    loadComponent: () => import('./pages/parametres/parametres-page').then((m) => m.ParametresPage),
  },
  // The journal became the « Historique » tab of Paramètres, its own
  // « Connexions » tab kept under `onglet=connexions`.
  {
    path: 'historique',
    redirectTo: (route) =>
      redirectToOnglet(
        'parametres',
        route.queryParams['onglet'] === 'connexions' ? 'connexions' : 'historique',
      )(route),
  },
  {
    // What the running version brought, read from the repository's history at
    // build time (`scripts/generate-news.js`): no endpoint, no stored page.
    path: 'nouveautes',
    title: () => $localize`:@@route.nouveautes:Nouveautés`,
    loadComponent: () => import('./pages/nouveautes/news-page').then((m) => m.NewsPage),
  },
  {
    path: 'aide',
    title: () => $localize`:@@route.aide:Aide`,
    loadComponent: () => import('./pages/aide/aide-page').then((m) => m.AidePage),
  },
  // The finished solves and the snapshots of the edition, the comparator
  // beside them (issue #702), became the « Versions du plan » tab of the
  // Solveur, and with it a tab of the Planning page (4.0).
  { path: 'versions', redirectTo: redirectToOnglet('journee', 'versions') },
  // The Autopsie, the Instantanés and the Comparateur became that one page.
  // Their params named the replay (`edition`, `rang`) and a dosage filter,
  // neither of which survived: the address alone is kept — but for the
  // Autopsie's every-edition view, which the page keeps as a view of its own.
  { path: 'kpi', redirectTo: redirectKpiToVersions },
  { path: 'instantanes', redirectTo: '/journee?onglet=versions' },
  { path: 'comparateur', redirectTo: '/journee?onglet=versions' },
  {
    path: 'editions',
    title: () => $localize`:@@route.editions:Éditions`,
    data: { aide: 'ecran-editions' },
    loadComponent: () => import('./pages/editions/editions-page').then((m) => m.EditionsPage),
  },
  {
    // « Comparer deux versions »: two plan versions (`?vue=versions&comparer=a,b`,
    // the default) or two editions' reference data (`?vue=editions&a=&b=`).
    // Served without a menu entry: Versions and Éditions open it.
    path: 'comparer',
    title: () => $localize`:@@route.comparer:Comparer deux versions`,
    data: { aide: 'ecran-comparer' },
    loadComponent: () =>
      import('./pages/comparer-editions/comparer-page').then((m) => m.ComparerPage),
  },
  // The editions' comparison was a page of its own until 4.0: it is now the
  // « Éditions » view of that screen, its pair `?a=&b=` kept.
  { path: 'editions/comparer', redirectTo: redirectEditionComparison },
  // The solver was the home page until #485, under `/exports` and `/solver`.
  // `/exports` became the export screen, now a tab of Fichiers; only
  // `/solver` still lands on the solver, the Planning's « Calculer » tab.
  { path: 'solver', redirectTo: redirectSolveurToPlanning },
  // Pre-Paramètres URLs (bookmarks, aide links): the pages were merged there.
  { path: 'data-transfer', redirectTo: 'parametres' },
  { path: 'data-setup', redirectTo: 'parametres' },
  // The découpage had a page of its own, then a card on Paramètres, then
  // nothing: a grid is made of vacations, so the address lands on the grid.
  { path: 'decoupage', redirectTo: 'calendrier' },
  // The card it became, not the page's default one: the address named the
  // validator, and a redirection that drops it lands on the typologies.
  { path: 'validateur-yaml', redirectTo: redirectToFichiers('importer', 'verifier') },
  {
    path: 'stands',
    title: () => $localize`:@@route.stands:Stands`,
    data: {
      aide: 'ecran-stands',
      aideOnglets: { lieux: 'ecran-lieux', typologies: 'ecran-typologies' },
    },
    loadComponent: () => import('./pages/stands/stands-page').then((m) => m.StandsPage),
    canActivate: [standEditToFiche],
    // A « Voir la fiche » link names `?edit=` while the table is on screen: a
    // query-only change, on which the guard must run again to open the fiche.
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
  },
  {
    path: 'stands/:id',
    title: () => $localize`:@@route.standFiche:Fiche stand`,
    data: { aide: 'horaires-des-stands' },
    loadComponent: () =>
      import('./pages/stand-fiche/stand-fiche-page').then((m) => m.StandFichePage),
    // Unsaved cells of its grid would vanish with the page: it asks first.
    canDeactivate: [(page: StandFichePage) => page.canLeave()],
  },
  // The locations became the « Lieux » tab of the Stands page, map included.
  { path: 'emplacements', redirectTo: redirectToOnglet('stands', 'lieux') },
  {
    path: 'animateurs',
    title: () => $localize`:@@route.animateurs:Animateurs`,
    data: {
      aide: 'ecran-animateurs',
      aideOnglets: {
        competences: 'ecran-competences',
        disponibilites: 'ecran-disponibilites',
        covoiturage: 'ecran-covoiturage',
      },
    },
    loadComponent: () => import('./pages/animateurs/animateurs-page').then((m) => m.AnimateursPage),
    // Unsaved cells of the Compétences tab would silently survive, invisible, until the next reload.
    canDeactivate: [(page: AnimateursPage) => page.canLeave()],
  },
  {
    path: 'animateurs/:id',
    title: () => $localize`:@@route.animateurFiche:Fiche animateur`,
    data: { aide: 'sans-affectation-forcee' },
    loadComponent: () =>
      import('./pages/animateur-fiche/animateur-fiche-page').then((m) => m.AnimateurFichePage),
  },
  // The grid of competences became a tab of Animateurs.
  { path: 'competences', redirectTo: redirectToOnglet('animateurs', 'competences') },
  // The Calendrier's former address (P39): every query param travels along.
  { path: 'creneaux', redirectTo: redirectKeepingQuery('calendrier') },
  {
    // « Calendrier »: the timeslots. The stands' opening hours are read and
    // written on the fiche stand.
    path: 'calendrier',
    title: () => $localize`:@@route.calendrier:Calendrier`,
    data: { aide: 'ecran-calendrier' },
    // The stands' hours tab is gone: a bookmark on it lands on the fiche stand.
    canActivate: [retiredHorairesTab],
    loadComponent: () => import('./pages/creneaux/creneaux-page').then((m) => m.CreneauxPage),
  },
  {
    // Imports, Export and the end-of-event archive: the two halves of one
    // gesture and what closes an edition, on one page of three tabs.
    path: 'fichiers',
    title: () => $localize`:@@route.fichiers:Fichiers`,
    data: {
      aide: 'ecran-importer',
      aideOnglets: { exporter: 'ecran-exporter', archive: 'ecran-archive' },
    },
    loadComponent: () => import('./pages/fichiers/fichiers-page').then((m) => m.FichiersPage),
  },
  // The two screens Fichiers gathers, kept for the bookmarks: the Imports
  // page's `onglet` names a card of the Importer tab.
  { path: 'imports', redirectTo: redirectToFichiers('importer') },
  {
    // The planning leaves through here, the data through /fichiers (issue #320).
    path: 'publication',
    title: () => $localize`:@@route.publication:Publication`,
    data: { aide: 'ecran-envoyer', aideOnglets: { documents: 'ecran-documents' } },
    loadComponent: () =>
      import('./pages/publication/publication-page').then((m) => m.PublicationPage),
  },
  { path: 'exports', redirectTo: redirectToFichiers('exporter') },
  // The CSV archive was the whole screen until the scenario export joined it.
  { path: 'export-csv', redirectTo: redirectToFichiers('exporter') },
  // The game categories became the « Typologies » tab of the Stands page.
  { path: 'typologies', redirectTo: redirectToOnglet('stands', 'typologies') },
  // What the next solve must respect, in three tabs (issue #719) — the
  // adjustments, the locks and the consignes — became the first three tabs
  // of Règles du planning, under the same `onglet` values.
  { path: 'consignes-solveur', redirectTo: redirectKeepingQuery('regles') },
  // The network of pairs (`?vue=reseau`, `?paires=`) is gone: its `?personne=`
  // narrows the list of adjustments instead.
  {
    path: 'ad-hoc-constraints',
    redirectTo: redirectToOnglet('regles', 'ajustements', ['vue', 'paires']),
  },
  { path: 'verrouillages', redirectTo: redirectToOnglet('regles', 'verrouillages') },
  { path: 'consignes', redirectTo: redirectToOnglet('regles', 'consignes') },
  {
    // « Planning » (issue #712): the Journée became the page every reading of
    // the plan starts from; the address stayed, for the links already out.
    path: 'journee',
    title: () => $localize`:@@route.journee:Planning`,
    data: {
      aide: 'ecran-planning',
      aideOnglets: { calculer: 'ecran-calculer', versions: 'ecran-versions' },
    },
    canActivate: [planningFormerViews],
    // An old synthesis address followed from inside the page changes the query alone.
    runGuardsAndResolvers: 'paramsOrQueryParamsChange',
    loadComponent: () => import('./pages/journee/journee-page').then((m) => m.JourneePage),
  },
  // The month calendar is the Planning page's day selector now: its day, its
  // stand and its animateur land there; the month it showed is the day's own.
  { path: 'calendar', redirectTo: redirectToPlanning({}, { month: '' }) },
  // The intendance of the meals and the breaks have no view of the Planning
  // page any more: the Diagnostic's « Repas et pauses » tab reads them. The
  // graph's descent emplacement → stand → timeslot → animateur is the map's.
  { path: 'intendance', redirectTo: ({ queryParams }) => repasPausesUrl(queryParams) },
  { path: 'graphe', redirectTo: redirectToJournee('carte') },
  // The six screens the two grids and the table of the Planning page gathered
  // (issue #713), their view state carried along — the treemap's day under a
  // key of its own, `date` being the page's day.
  { path: 'heatmap', redirectTo: heatmapToPlanning },
  { path: 'repos', redirectTo: redirectToPlanning({ axe: 'personne' }) },
  { path: 'hours', redirectTo: ({ queryParams }) => chargeUrl(queryParams, HOURS_SORT) },
  { path: 'equite', redirectTo: equiteToCharge },
  {
    path: 'repartition-heures',
    redirectTo: redirectToPlanning({ axe: 'stand', vue: 'treemap' }, { date: 'jourTreemap' }),
  },
  // The plan read by game category is a section of the Diagnostic's Besoin.
  { path: 'typologies-planning', redirectTo: () => '/diagnostic?onglet=besoin&section=typologie' },
  // The four screens the Journée page gathers, kept for the bookmarks. The
  // rail's `vue` (which lines) and the breaks' `vue` (only those without a
  // relay) are renamed to the keys the views own now.
  { path: 'day-calendar', redirectTo: redirectToJournee('jour', {}, 'tableau') },
  { path: 'rail-jour', redirectTo: redirectToJournee('jour', { vue: 'lignes' }, 'rail') },
  { path: 'carte-jour', redirectTo: redirectToJournee('carte') },
  { path: 'pauses', redirectTo: ({ queryParams }) => repasPausesUrl(queryParams) },
  {
    // What the next solve must respect (issue #720): the hard rules with the
    // thresholds they read, the quality rules with their importance. The solve
    // budget is Paramètres › Calcul.
    path: 'regles',
    title: () => $localize`:@@route.regles:Règles du planning`,
    data: {
      aide: 'ecran-ajustements',
      aideOnglets: {
        verrouillages: 'ecran-verrouillages',
        consignes: 'ecran-consignes',
        regles: 'ecran-regles',
      },
    },
    canActivate: [redirectCalculToParametres],
    loadComponent: () => import('./pages/regles/regles-page').then((m) => m.ReglesPage),
    // A row edited and not saved would silently survive, invisible, until the next reload.
    canDeactivate: [(page: ReglesPage) => page.canLeave()],
  },
  { path: 'constraints', redirectTo: redirectConstraintsToRegles },
  // The opening screen is gone: a stand's hours are its fiche's plages.
  { path: 'ouvertures', redirectTo: ({ queryParams }) => openingsToStandsUrl(queryParams) },
  // The timeline became the « Planning » section of the fiche animateur.
  { path: 'timeline', redirectTo: ({ queryParams }) => timelineToFiche(queryParams) },
  { path: '**', redirectTo: '' },
];

export const routes: Routes = [
  {
    path: 'login',
    title: () => $localize`:@@route.login:Connexion`,
    loadComponent: () => import('./pages/login/login-page').then((m) => m.LoginPage),
  },
  {
    // Outside both shells, like /login: whoever follows the mailed link has no
    // session yet. The single-use token rides in the URL fragment.
    path: 'mot-de-passe',
    title: () => $localize`:@@route.motDePasse:Choisir mon mot de passe`,
    loadComponent: () =>
      import('./pages/mot-de-passe/mot-de-passe-page').then((m) => m.ChoosePasswordPage),
  },
  {
    // Outside both shells on purpose: a legal notice must stay readable
    // without a session and without a valid access token — the reader who
    // needs it most is often the one who has neither.
    path: 'mentions-legales',
    title: () => $localize`:@@route.mentionsLegales:Mentions légales`,
    loadComponent: () =>
      import('./pages/mentions-legales/mentions-legales-page').then((m) => m.MentionsLegalesPage),
  },
  {
    // Publique pour les mêmes raisons que les mentions légales : la personne
    // qui lit cette page est celle dont on traite les données, et elle n'a pas
    // toujours de session ni de lien valide.
    path: 'politique-confidentialite',
    title: () => $localize`:@@route.politiqueConfidentialite:Politique de confidentialité`,
    loadComponent: () =>
      import('./pages/mentions-legales/politique-confidentialite-page').then(
        (m) => m.PolitiqueConfidentialitePage,
      ),
  },
  {
    path: 'conditions-utilisation',
    title: () => $localize`:@@route.conditionsUtilisation:Conditions d'utilisation`,
    loadComponent: () =>
      import('./pages/mentions-legales/conditions-utilisation-page').then(
        (m) => m.ConditionsUtilisationPage,
      ),
  },
  {
    path: 'declaration-accessibilite',
    title: () => $localize`:@@route.declarationAccessibilite:Déclaration d'accessibilité`,
    loadComponent: () =>
      import('./pages/mentions-legales/declaration-accessibilite-page').then(
        (m) => m.DeclarationAccessibilitePage,
      ),
  },
  {
    path: 'animateur/:jeton',
    loadComponent: () =>
      import('./pages/espace-animateur/espace-animateur-shell').then((m) => m.EspaceAnimateurShell),
    children: [
      {
        path: '',
        title: () => $localize`:@@route.espace.planning:Mon planning`,
        loadComponent: () =>
          import('./pages/espace-animateur/espace-planning-page').then((m) => m.EspacePlanningPage),
      },
      {
        path: 'echanges',
        title: () => $localize`:@@route.espace.echanges:Mes échanges`,
        loadComponent: () =>
          import('./pages/espace-animateur/espace-echanges-page').then((m) => m.EspaceEchangesPage),
      },
      {
        path: 'contacts',
        title: () => $localize`:@@route.espace.contacts:Mes contacts`,
        loadComponent: () =>
          import('./pages/espace-animateur/espace-contacts-page').then((m) => m.EspaceContactsPage),
      },
      {
        path: 'disponibilites',
        title: () => $localize`:@@route.espace.disponibilites:Mes disponibilités`,
        loadComponent: () =>
          import('./pages/espace-animateur/espace-disponibilites-page').then(
            (m) => m.EspaceDisponibilitesPage,
          ),
      },
      {
        path: 'covoiturage',
        title: () => $localize`:@@route.espace.covoiturage:Mon covoiturage`,
        loadComponent: () =>
          import('./pages/espace-animateur/espace-covoiturage-page').then(
            (m) => m.EspaceCovoituragePage,
          ),
      },
      {
        path: 'aide',
        title: () => $localize`:@@route.espace.aide:Aide`,
        loadComponent: () =>
          import('./pages/espace-animateur/espace-aide-page').then((m) => m.EspaceAidePage),
      },
    ],
  },
  {
    // « Mon stand »: the published shifts of the stands a responsable de stand's
    // right covers, on the active edition. Outside the admin shell — whose every
    // call a responsable would be refused — behind an account with that right.
    path: 'responsable',
    title: () => $localize`:@@route.responsable:Mon stand`,
    loadComponent: () =>
      import('./pages/responsable/responsable-page').then((m) => m.ResponsablePage),
  },
  {
    // « Conformité »: the compliance report of an edition, for an account whose
    // only right is an RH one — outside the admin shell, whose every call it
    // would be refused. Administrators read the same report in the Diagnostic.
    path: 'rh',
    title: () => $localize`:@@route.rh:Conformité RH`,
    loadComponent: () => import('./pages/rh/rh-page').then((m) => m.RhPage),
  },
  {
    // The control room's television (ADR 0053): outside both shells, no
    // session — the token in the URL opens this one read and nothing else.
    path: 'mural/:jeton',
    title: () => $localize`:@@route.mural:Affichage mural`,
    loadComponent: () => import('./pages/mural/mural-page').then((m) => m.MuralPage),
  },
  {
    // « Imprimer cette journée » of the Planning page: the wall display's
    // print layout, outside the admin chrome, read under the admin session
    // (`GET /api/affichage-mural/apercu`) — never through a token.
    path: 'impression/:date',
    title: () => $localize`:@@route.impression:Impression de la journée`,
    data: { apercu: true },
    loadComponent: () => import('./pages/mural/mural-page').then((m) => m.MuralPage),
  },
  {
    path: '',
    // The server never picks an edition for a request that names none (ADR
    // 0072): a browser that never chose one does so here, before any screen
    // of the shell fires a request.
    canActivate: [responsableGuard, editionChosenGuard],
    loadComponent: () => import('./shell/admin-shell').then((m) => m.AdminShell),
    children: adminRoutes,
  },
];
