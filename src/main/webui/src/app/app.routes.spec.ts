import { Component, provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import {
  ActivatedRouteSnapshot,
  RedirectFunction,
  ResolveFn,
  Router,
  Routes,
  TitleStrategy,
  provideRouter,
} from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { describe, expect, it } from 'vitest';

import { standEditToFicheUrl, routes } from './app.routes';
import { BRANDING } from './core/branding';
import { MesuresPage } from './pages/mesures/mesures-page';
import { buildHelpSections } from './pages/aide/aide-content';
import { buildNavGroups } from './shell/nav-groups';
import { ResponsablePage } from './pages/responsable/responsable-page';
import { BrandingTitleStrategy } from './core/branding-title.strategy';

@Component({ template: '' })
class PageVide {}

/**
 * Every route of the tree, children included.
 *
 * <p>Does not descend into `loadChildren`: there is none today, and resolving
 * one would mean loading the modules. The day one arrives, the "whole tree"
 * guarantee stops holding without anything saying so.</p>
 */
function allRoutes(list: Routes): Routes {
  return list.flatMap((route) => [route, ...allRoutes(route.children ?? [])]);
}

/** Where the legacy route `path` redirects, given these query params. */
function redirectTarget(
  path: string,
  queryParams: Record<string, string>,
  fragment: string | null = null,
): string {
  const route = allRoutes(routes).find(
    (candidate) => candidate.path === path && candidate.redirectTo,
  );
  const redirectTo = route?.redirectTo as RedirectFunction | string;
  return typeof redirectTo === 'string'
    ? redirectTo
    : (redirectTo(snapshotOf(queryParams, fragment)) as string);
}

/**
 * The snapshot a guard or a redirect receives, holding these query params and
 * this fragment — what the functions under test read of it.
 */
function snapshotOf(
  queryParams: Record<string, string>,
  fragment: string | null = null,
): ActivatedRouteSnapshot {
  return Object.assign(new ActivatedRouteSnapshot(), { queryParams, fragment });
}

function harness(paths: string[]): Promise<RouterTestingHarness> {
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      provideRouter(
        routes
          .flatMap((route) => route.children ?? [])
          .filter((route) => paths.includes(route.path ?? ''))
          .map((route) => ({
            ...route,
            loadComponent: undefined,
            canDeactivate: undefined,
            // A redirect keeps its target and takes no component.
            component: route.redirectTo ? undefined : PageVide,
          })),
      ),
    ],
  });
  return RouterTestingHarness.create();
}

/**
 * Les titres de route étaient des chaînes en dur, moitié françaises moitié
 * anglaises, qu'aucun contrôle ne voyait : `check-i18n` ne lit que ce qui passe
 * par `$localize`. Ce n'est pas cosmétique — `admin-shell` annonce
 * `title.getTitle()` au lecteur d'écran à chaque navigation, donc la moitié des
 * écrans s'annonçait dans une langue que l'utilisateur ne lit pas.
 *
 * Deux choses sont vérifiées ici, et la seconde est celle qui manquait : que le
 * routeur résout bien un titre **fonction** et que la stratégie de marque le
 * reçoit. La spec de `BrandingTitleStrategy` simule `buildTitle`, donc rien ne
 * couvrait ce passage-là — un titre fonction qui ne serait jamais appelé
 * viderait chaque onglet sans faire échouer un seul test.
 */
describe('app.routes', () => {
  /**
   * Une route qui affiche un écran terminal doit porter un titre : sans lui
   * l'onglet ne montre que le nom du produit, et `admin-shell` n'annonce rien à
   * l'arrivée sur la page (son `annoncerNavigation` sort sur `if (titre)`).
   *
   * <p>Les coquilles de mise en page — le shell admin et celui de l'espace
   * animateur — en sont exemptes : elles portent des enfants, et ce sont eux qui
   * nomment l'écran.</p>
   */
  it('donne un titre à toute route qui affiche un écran terminal', () => {
    const untitled = allRoutes(routes)
      .filter((route) => route.component !== undefined || route.loadComponent !== undefined)
      .filter((route) => route.children === undefined || route.children.length === 0)
      .filter((route) => route.title === undefined)
      .map((route) => route.path ?? '(vide)');

    expect(untitled).toEqual([]);
  });

  it('gives a translatable, non-empty title to every route that carries one', () => {
    const titrees = allRoutes(routes).filter((route) => route.title !== undefined);

    // Le compte exact plutôt qu'un plancher : un plancher laisse supprimer six
    // titres sans rien dire, et c'est ce chiffre-là que les descriptions de PR
    // annonçaient de travers.
    // `/marge` lost its title when it became two tabs of the Diagnostic;
    // `/mesures` (Mesures d'édition, the realised and the indicators) brought one, `/comparer` another;
    // the nine screens that became tabs of another page gave theirs up;
    // `/mot-de-passe`, the page of a mailed link, and `/responsable` (« Mon stand »)
    // brought one each, and `/rh` (« Conformité RH ») and `/animateur/:jeton/contacts` one more each;
    // `/solveur` gave its own up when it became the Planning's « Calculer » tab;
    // `/compte` (« Mon compte », the second factor) brought one, and `/mon-compte` (the same, outside the shell) another;
    // `/demande-personne` (« Demande d'une personne », the administrator's GDPR requests) brought one.
    expect(titrees).toHaveLength(39);
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideRouter([])],
    });
    const state = TestBed.inject(Router).routerState.snapshot;
    for (const route of titrees) {
      // Une fonction, et non une chaîne : c'est ce qui permet au titre de
      // passer par $localize sans être évalué au chargement du module, avant
      // que les traductions ne soient chargées.
      expect(typeof route.title, `route ${route.path}`).toBe('function');
      const resolu = (route.title as ResolveFn<string>)(state.root, state);
      expect(resolu, `route ${route.path}`).toBeTruthy();
    }
  });

  it('lazy-loads « Mon stand » from the responsable route', async () => {
    const route = routes.find((r) => r.path === 'responsable');
    const component = await (route?.loadComponent as () => Promise<unknown>)();
    expect(component).toBe(ResponsablePage);
  });

  // Q48: a page of the nine entries is a screen, never a redirect — a bookmark
  // taken from the menu opens what it showed —, and the toolbar's « ? » opens
  // a section of the guide that exists.
  it('serves every page of the menu as a screen with its section of the guide', () => {
    const shell = routes.find((route) => route.path === '' && route.children);
    const sections = new Set(buildHelpSections().map((section) => section.id));
    for (const link of buildNavGroups().flatMap((group) => group.links)) {
      const route = shell?.children?.find(
        (child) => `/${child.path}` === link.path || (child.path === '' && link.path === '/'),
      );
      expect(route?.loadComponent, link.path).toBeDefined();
      expect(route?.redirectTo, link.path).toBeUndefined();
      expect(sections.has(route?.data?.['aide'] as string), link.path).toBe(true);
    }
  });

  it("lazy-loads « Mesures d'édition » from the mesures route", async () => {
    const route = allRoutes(routes).find((r) => r.path === 'mesures');
    const component = await (route?.loadComponent as () => Promise<unknown>)();
    expect(component).toBe(MesuresPage);
  });

  it("résout un titre fonction jusqu'au titre du document", async () => {
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([{ path: 'essai', title: () => 'Titre résolu', component: PageVide }]),
        {
          provide: BRANDING,
          useValue: { productName: 'Produit', organisation: '', logoUrl: '', accentColor: '' },
        },
        { provide: TitleStrategy, useClass: BrandingTitleStrategy },
      ],
    });

    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/essai');

    expect(TestBed.inject(Title).getTitle()).toBe('Titre résolu — Produit');
  });
  /** The two addresses a mail already sent can carry keep answering; they are the only ones. */
  it('sends the two mailed former addresses to their screen, query params kept', () => {
    expect(redirectTarget('jour-j', {})).toBe('/aujourdhui');
    expect(redirectTarget('jour-j', { date: '2026-08-02' })).toBe('/aujourdhui?date=2026-08-02');
    expect(redirectTarget('problemes', {})).toBe('/diagnostic?onglet=problemes');
    expect(redirectTarget('problemes', { onglet: 'besoin', regle: 'r1' })).toBe(
      '/diagnostic?onglet=problemes&regle=r1',
    );
  });

  /**
   * 5.0 withdrew the former screens' addresses: none of them is a route any
   * more, so each falls through to the wildcard like any unknown address.
   */
  it('redirects nothing but the two mailed addresses and the wildcard', () => {
    const redirects = allRoutes(routes)
      .filter((route) => route.redirectTo !== undefined)
      .map((route) => route.path);
    expect(redirects).toEqual(['jour-j', 'problemes', '**']);
  });

  it.each(['solveur', 'versions', 'hours', 'creneaux', 'notifications', 'constraints'])(
    'lands the withdrawn address /%s on the home, like any unknown one',
    async (former) => {
      TestBed.configureTestingModule({
        providers: [
          provideZonelessChangeDetection(),
          provideRouter(
            routes
              .flatMap((route) => route.children ?? [])
              .filter((route) => route.path === '' || route.path === '**')
              .map((route) =>
                route.redirectTo === undefined
                  ? { ...route, loadComponent: undefined, component: PageVide }
                  : route,
              ),
          ),
        ],
      });
      const router = await RouterTestingHarness.create();
      await router.navigateByUrl(`/${former}`);
      expect(TestBed.inject(Router).url).toBe('/');
    },
  );

  /** No guard translates a former query param any more: the stands' `?edit=` is the one left, and it is a live link. */
  it('keeps one query guard, on the stands', () => {
    const guarded = allRoutes(routes)
      .filter((route) => route.path !== '' && route.canActivate !== undefined)
      .map((route) => route.path);
    expect(guarded).toEqual(['stands']);
  });

  // `?edit=` on the stands: the stand has a page, which opens with its identity form.
  it('sends a stand named by `?edit=` to its fiche, form open, and leaves the Lieux tab its own', () => {
    expect(standEditToFicheUrl({ edit: 'S 1' })).toBe('/stands/S%201?modifier=1');
    expect(standEditToFicheUrl({})).toBeNull();
    expect(standEditToFicheUrl({ edit: ' ' })).toBeNull();
    expect(standEditToFicheUrl({ onglet: 'lieux', edit: 'L1' })).toBeNull();
  });

  // The snack bar's « Voir la fiche » names `/stands?edit=` while the table is on screen.
  it('opens the fiche of a stand named by `?edit=` from the Stands page itself', async () => {
    const router = await harness(['stands', 'stands/:id']);
    await router.navigateByUrl('/stands?sort=nom');
    await router.navigateByUrl('/stands?edit=S1');
    expect(TestBed.inject(Router).url).toBe('/stands/S1?modifier=1');
  });
});

interface Leavable {
  canLeave(): Promise<boolean>;
}

describe('the pages that ask before they are left', () => {
  // A hosted tab's unsaved cells must not leave silently with the route.
  it.each([
    ['animateurs', true],
    ['animateurs', false],
  ])('asks the %s page whether it can be left (%s)', async (path, answer) => {
    const guard = allRoutes(routes).find((route) => route.path === path)?.canDeactivate?.[0];
    const page: Leavable = { canLeave: () => Promise.resolve(answer) };
    const result = TestBed.runInInjectionContext(() =>
      (guard as (page: Leavable) => Promise<boolean>)(page),
    );
    expect(await result).toBe(answer);
  });
});
