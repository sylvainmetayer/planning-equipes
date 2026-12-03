import { inject } from '@angular/core';
import { editionChosenGuard } from './core/edition.guard';
import { responsableGuard } from './core/responsable.guard';
import { CanActivateFn, Params, RedirectFunction, Router, Routes } from '@angular/router';
import type { AnimateursPage } from './pages/animateurs/animateurs-page';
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
/** A query param as `String()` would print it: a repeated param is joined by commas. */
function paramText(value: string | readonly string[]): string {
  return typeof value === 'string' ? value : value.join(',');
}

/** The query params of an address, as a query string; empty when it has none. */
function queryText(queryParams: Params): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(queryParams)) {
    if (value !== undefined && value !== null) {
      params.set(key, paramText(value as string | readonly string[]));
    }
  }
  return params.toString();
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

export const standEditToFiche: CanActivateFn = (route) => {
  const url = standEditToFicheUrl(route.queryParams);
  return url ? inject(Router).parseUrl(url) : true;
};

/**
 * The two addresses a mail already sent can still carry (`ApplicationLinks`
 * printed them until 5.0): the unmet hard rules of an end-of-solve mail
 * (`/problemes`) and the day hub of an absence mail (`/jour-j`). Every other
 * former address was withdrawn in 5.0 and falls through to the wildcard.
 */
export const mailedProblemes: RedirectFunction = ({ queryParams }) => {
  const query = queryText({ ...queryParams, onglet: 'problemes' });
  return `/diagnostic?${query}`;
};

export const mailedJourJ: RedirectFunction = ({ queryParams }) => {
  const query = queryText(queryParams);
  return query ? `/aujourdhui?${query}` : '/aujourdhui';
};

// `data.aide` names the section of the guide (`pages/aide/content/`) the toolbar's « ? » opens on that screen.
const adminRoutes: Routes = [
  {
    // The home: where the edition stands in its cycle, before any screen
    // that acts on it (issue #485). The solver is the Planning's « Calculer » tab.
    path: '',
    title: () => $localize`:@@route.accueil:État de l'édition`,
    data: { aide: 'ecran-accueil' },
    loadComponent: () => import('./pages/accueil/accueil-page').then((m) => m.AccueilPage),
  },
  {
    path: 'debug',
    title: () => $localize`:@@route.debug:Débogage`,
    data: { aide: 'ecran-debug' },
    loadComponent: () => import('./pages/debug/debug-page').then((m) => m.DebugPage),
  },
  {
    // The event day's hub (ADR 0066): what « Mode jour J » became.
    path: 'aujourdhui',
    title: () => $localize`:@@route.aujourdhui:Aujourd'hui`,
    data: { aide: 'ecran-aujourdhui' },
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
  // The hub's former address, in the absence mails already sent.
  { path: 'jour-j', redirectTo: mailedJourJ },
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
    loadComponent: () => import('./pages/diagnostic/diagnostic-page').then((m) => m.DiagnosticPage),
  },
  // The Problèmes screen's former address, in the end-of-solve mails already sent.
  { path: 'problemes', redirectTo: mailedProblemes },
  {
    path: 'echanges',
    title: () => $localize`:@@route.echanges:Échanges`,
    data: { aide: 'ecran-echanges', aideOnglets: { stats: 'ecran-echanges-stats' } },
    loadComponent: () => import('./pages/echanges/echanges-page').then((m) => m.EchangesPage),
  },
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
    loadComponent: () => import('./pages/parametres/parametres-page').then((m) => m.ParametresPage),
  },
  {
    // What the running version brought, read from the repository's history at
    // build time (`scripts/generate-news.js`): no endpoint, no stored page.
    path: 'nouveautes',
    title: () => $localize`:@@route.nouveautes:Nouveautés`,
    loadComponent: () => import('./pages/nouveautes/news-page').then((m) => m.NewsPage),
  },
  {
    // The signed-in local account's own security: the authenticator-app second factor.
    path: 'compte',
    title: () => $localize`:@@route.compte:Mon compte`,
    loadComponent: () => import('./pages/compte/compte-page').then((m) => m.ComptePage),
  },
  {
    path: 'aide',
    title: () => $localize`:@@route.aide:Aide`,
    loadComponent: () => import('./pages/aide/aide-page').then((m) => m.AidePage),
  },
  {
    // « Demande d'une personne »: access and erasure under GDPR (administrator only, the server refuses the rest).
    path: 'demande-personne',
    title: () => $localize`:@@route.demandePersonne:Demande d'une personne`,
    data: { aide: 'ecran-demande-personne' },
    loadComponent: () =>
      import('./pages/demande-personne/demande-personne-page').then((m) => m.DemandePersonnePage),
  },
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
  {
    // « Calendrier »: the timeslots. The stands' opening hours are read and
    // written on the fiche stand.
    path: 'calendrier',
    title: () => $localize`:@@route.calendrier:Calendrier`,
    data: { aide: 'ecran-calendrier' },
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
  {
    // The planning leaves through here, the data through /fichiers (issue #320).
    path: 'publication',
    title: () => $localize`:@@route.publication:Publication`,
    data: { aide: 'ecran-envoyer', aideOnglets: { documents: 'ecran-documents' } },
    loadComponent: () =>
      import('./pages/publication/publication-page').then((m) => m.PublicationPage),
  },
  {
    // « Planning » (issue #712): the Journée became the page every reading of
    // the plan starts from; the address stayed, for the links already out.
    path: 'journee',
    title: () => $localize`:@@route.journee:Planning`,
    data: {
      aide: 'ecran-planning',
      aideOnglets: { calculer: 'ecran-calculer', versions: 'ecran-versions' },
    },
    loadComponent: () => import('./pages/journee/journee-page').then((m) => m.JourneePage),
  },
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
    loadComponent: () => import('./pages/regles/regles-page').then((m) => m.ReglesPage),
    // A row edited and not saved would silently survive, invisible, until the next reload.
    canDeactivate: [(page: ReglesPage) => page.canLeave()],
  },
  // Every other address — the former screens' included, withdrawn in 5.0 — is the home.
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
    // « Mon compte » for an account the admin shell refuses (RH or responsable de stand only): the
    // same page as `/compte`, its one route `/api/mon-compte/totp` open to those rights.
    path: 'mon-compte',
    title: () => $localize`:@@route.compte:Mon compte`,
    loadComponent: () => import('./pages/compte/compte-seul').then((m) => m.CompteSeul),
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
