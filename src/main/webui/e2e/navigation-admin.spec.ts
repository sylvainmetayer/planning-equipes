// Smoke sweep of the whole admin frontend: every route of the drawer renders
// behind the session, plus the runtime language toggle. Catches a page whose
// lazy chunk, store preload or template breaks — the class of regression a
// unit test on one service never sees.

import { APIRequestContext, expect, test } from '@playwright/test';
import { contexteAdmin, pageAdmin, seedPlanning } from './support';
import { repartirDeLaReference } from './reference';

let admin: APIRequestContext;

test.beforeAll(async ({ playwright }, testInfo) => {
  admin = await contexteAdmin(playwright, testInfo.project.use.baseURL as string);
  await repartirDeLaReference(admin);
  await seedPlanning(admin);
});

test.afterAll(async () => {
  await admin.dispose();
});

/**
 * One entry per admin route (`app.routes.ts`). `marker` is a stable French
 * label of the page; routes without one just have to render *something* in
 * the shell's main region. `sheet` is a class the route's own stylesheet
 * defines: since #468 a page's CSS travels with its lazy chunk, and nothing
 * but a browser can tell that the chunk brought it — the unit tests render
 * without CSS, and a `styleUrl` pointing at the wrong file, or a missing
 * `ViewEncapsulation.None`, left the whole CI green.
 */
const ROUTES: { path: string; marker?: string; sheet?: string }[] = [
  { path: '/etat-edition', marker: "État de l'édition", sheet: 'accueil-ligne' },
  // The thread of the edition: the day book, and the reports of the whole edition in three groups.
  { path: '/relire', marker: 'Relire : les journées', sheet: 'relire-table' },
  { path: '/relire/edition', marker: "Toute l'édition", sheet: 'relire-groupes' },
  {
    path: '/journee?onglet=calculer',
    marker: 'Ce calcul tiendra compte de',
    sheet: 'solver-modes',
  },
  { path: '/publication', marker: 'Qui a reçu quelle version', sheet: 'diffuser-onglets' },
  {
    path: '/publication?onglet=documents',
    marker: "Le classeur de l'organisateur",
    sheet: 'diffuser-documents',
  },
  // The former Notifications page lands on « À traiter aujourd'hui ».
  { path: '/notifications', marker: "À traiter aujourd'hui", sheet: 'notification-jour' },
  // One page over four tabs, each visited: a tab's stylesheet travels with the
  // page's chunk, and only a browser can tell that it arrived.
  { path: '/diagnostic', marker: 'Diagnostic', sheet: 'diagnostic-onglets' },
  { path: '/diagnostic?onglet=problemes', sheet: 'probleme-counts' },
  { path: '/regles', marker: 'Règles du planning', sheet: 'regles-table' },
  { path: '/regles?onglet=regles', sheet: 'regles-importance' },
  { path: '/regles?onglet=regles&avance=1', marker: 'Avancé' },
  { path: '/parametres?onglet=calcul', marker: 'Budget de calcul', sheet: 'parametres-save-bar' },
  { path: '/echanges', marker: 'Échanges de créneaux', sheet: 'espace-demande-horsgroupe' },
  { path: '/journee?onglet=versions', marker: 'Plan en place', sheet: 'versions-toolbar' },
  { path: '/aide', marker: "Aide à l'utilisation", sheet: 'aide-search' },
  { path: '/nouveautes', marker: 'Nouveautés', sheet: 'news-release' },
  { path: '/editions', marker: 'Nouvelle édition', sheet: 'edition-nom-input' },
  { path: '/comparer', marker: 'Comparer deux versions', sheet: 'comparer-choix' },
  { path: '/comparer?vue=editions', marker: 'Comparer deux éditions', sheet: 'delta-choix' },
  // The former address of the editions' comparison lands on its view.
  { path: '/editions/comparer', marker: 'Comparer deux éditions', sheet: 'delta-choix' },
  { path: '/stands', marker: 'Stands (' },
  { path: '/stands?onglet=lieux', marker: 'Lieux (', sheet: 'lieux-map-host' },
  { path: '/stands/E2E-S1', marker: 'Plages datées', sheet: 'stand-plages' },
  { path: '/animateurs', marker: 'Animateurs (', sheet: 'competence-row' },
  { path: '/animateurs/E2E-A', marker: 'Identité et contact', sheet: 'fiche-section' },
  { path: '/animateurs?onglet=competences', marker: 'Compétences', sheet: 'competences-legende' },
  { path: '/calendrier', marker: 'Créneaux (', sheet: 'creneau-probleme' },
  { path: '/stands?onglet=typologies', marker: 'Typologies (' },
  // Fichiers: three tabs, and under Importer one card per file (the scenario,
  // the animateurs, the examples and the validator).
  { path: '/fichiers', marker: 'Fichiers', sheet: 'fichiers-onglets' },
  // A card withdrawn in 4.0 lands on the scenario card.
  { path: '/fichiers?cible=stands', marker: 'Un fichier scénario', sheet: 'imports-onglets' },
  {
    // Le titre de l'écran est celui des onglets : le marqueur vise ce que
    // seule cette carte-ci dit.
    path: '/fichiers?cible=animateurs',
    marker: 'date de naissance est obligatoire',
    sheet: 'import-compteurs',
  },
  { path: '/fichiers?cible=scenario', marker: 'Un fichier scénario' },
  { path: '/fichiers?cible=exemples', marker: 'Charger cet exemple', sheet: 'exemples-select' },
  {
    path: '/fichiers?cible=verifier',
    marker: "Vérifier un fichier sans l'importer",
    sheet: 'yaml-validator-result',
  },
  { path: '/fichiers?onglet=exporter', marker: 'Export CSV', sheet: 'export-csv-liste' },
  { path: '/fichiers?onglet=archive', marker: "Archive de fin d'événement" },
  // The former addresses land on their tab.
  { path: '/imports?onglet=animateurs', marker: 'date de naissance est obligatoire' },
  { path: '/exports', marker: 'Export CSV' },
  // Same for the Planning page and its renderings of the day.
  { path: '/journee', marker: 'Planning', sheet: 'planning-barre' },
  { path: '/journee?vue=jour&mode=tableau', sheet: 'jour-table' },
  // Its two grids, where six former screens went: each brings its own
  // stylesheet, the shared grid's included.
  { path: '/journee?vue=stand', marker: 'Couverture', sheet: 'planning-grille' },
  { path: '/journee?vue=stand', sheet: 'planning-stand-pourvu' },
  { path: '/journee?vue=stand&rendu=treemap', sheet: 'repartition-toolbar' },
  {
    path: '/journee?vue=personne',
    marker: 'Jour de repos',
    sheet: 'planning-personne-travaille',
  },
  { path: '/journee?vue=personne&rendu=frise', sheet: 'personne-frise-ligne' },
  { path: '/diagnostic?onglet=charge', marker: 'Écart méd.', sheet: 'planning-grille' },
  // The former synthesis of « Par personne » lands on Charge.
  { path: '/journee?vue=personne&rendu=synthese', marker: 'Écart méd.' },
  { path: '/diagnostic?onglet=besoin', marker: 'Minimum retenu', sheet: 'staffing-summary' },
  { path: '/diagnostic?onglet=repas-pauses', marker: 'Enchaînements serrés' },
  // The former breaks and meals screens land on Repas et pauses.
  { path: '/pauses', marker: 'Enchaînements serrés' },
  // Fragilité, « À former » and Tension are the three sections of Risques: the old tabs land there.
  { path: '/diagnostic?onglet=risques', marker: 'Fragilité', sheet: 'fragilite-message' },
  { path: '/diagnostic?onglet=former', marker: 'À former', sheet: 'risques-titre' },
  {
    path: '/diagnostic?onglet=tension',
    marker: 'Tension, tranche par tranche',
    sheet: 'marge-synthese',
  },
  { path: '/diagnostic?onglet=fragilite', marker: 'Fragilité', sheet: 'fragilite-message' },
  { path: '/aujourdhui', marker: "Aujourd'hui", sheet: 'jour-j-entete' },
  { path: '/mesures', marker: "Mesures d'édition", sheet: 'realise-toolbar' },
  // The former Marge disponible lands on the Tension section of the Diagnostic's Risques tab.
  { path: '/marge?mode=tension', marker: 'Tension, tranche par tranche' },
  // The former timeline lands on a fiche's planning section; its own sheet is gone.
  { path: '/animateurs/E2E-A?section=timeline', marker: 'Planning', sheet: 'timeline-day' },
  { path: '/journee?vue=jour&mode=rail', marker: 'Mobilisables', sheet: 'rail-toolbar' },
  {
    path: '/journee?vue=carte',
    marker: 'Emplacements à cette heure-là',
    sheet: 'carte-jour-curseur',
  },
  { path: '/parametres?onglet=historique', sheet: 'historique-controles' },
  { path: '/animateurs?onglet=disponibilites', sheet: 'espace-dispo-intro' },
  // The three tabs of the former « Consignes au solveur » lead « Règles du
  // planning »: the default tab, and the other two by their `?onglet=`.
  {
    path: '/regles',
    marker: 'Ajustements',
    sheet: 'regles-onglets',
  },
  {
    path: '/regles?onglet=verrouillages',
    marker: 'Verrouiller une partie du planning',
  },
  {
    path: '/regles?onglet=consignes',
    marker: 'Poser une consigne',
    sheet: 'consigne-prereglage',
  },
  // Paramètres and Débogage are tab pages: the default tab
  // carries the marker and the route's own stylesheet, and one other tab of
  // each is visited to prove the `?onglet=` addresses land where they say.
  { path: '/parametres', marker: 'Guichets', sheet: 'parametres-onglets' },
  { path: '/parametres?onglet=mural', marker: 'Affichage mural' },
  {
    path: '/parametres?onglet=instance',
    marker: 'Sauvegarde automatique',
    sheet: 'parametres-faits',
  },
  // Its former name is still read.
  { path: '/parametres?onglet=globaux', marker: 'Sauvegarde automatique' },
  { path: '/parametres?onglet=mcp', marker: 'Se connecter au serveur MCP', sheet: 'mcp-pre' },
  { path: '/debug', marker: 'Dernière analyse', sheet: 'debug-onglets' },
  { path: '/debug?onglet=verifications', marker: 'Envoyer un mail de test' },
  // The two tabs Débogage gave up land on their Fichiers cards.
  { path: '/debug?onglet=donnees', marker: 'Charger cet exemple' },
  { path: '/debug?onglet=yaml', marker: "Vérifier un fichier sans l'importer" },
];

/** True when a loaded stylesheet has a rule naming `.${classe}` — the route's chunk brought its CSS. */
function feuilleChargee(page: import('@playwright/test').Page, classe: string): Promise<boolean> {
  return page.evaluate((selecteur) => {
    return Array.from(document.styleSheets).some((feuille) => {
      try {
        return Array.from(feuille.cssRules).some(
          (regle) => regle instanceof CSSStyleRule && regle.selectorText.includes(selecteur),
        );
      } catch {
        return false;
      }
    });
  }, `.${classe}`);
}

test('chaque page du menu admin se charge et affiche son contenu', async ({ browser }) => {
  test.slow();
  const page = await pageAdmin(browser, admin);
  await page.goto('/');
  await expect(page.getByRole('navigation', { name: 'Navigation principale' })).toBeVisible();

  for (const route of ROUTES) {
    await page.goto(route.path, { waitUntil: 'domcontentloaded' });
    const contenu = page.locator('#contenu');
    if (route.marker) {
      await expect(contenu, `page ${route.path}`).toContainText(route.marker);
    } else {
      await expect(contenu, `page ${route.path}`).toContainText(/\S/);
    }
    if (route.sheet) {
      // Polled: a tab drawn under `@defer` (Stands › Lieux) shows its label
      // before its chunk — and the sheet it carries — has arrived.
      const sheet = route.sheet;
      await expect
        .poll(() => feuilleChargee(page, sheet), { message: `feuille de ${route.path}` })
        .toBe(true);
    }
  }
  await page.context().close();
});

/**
 * The public legal pages render outside the admin shell, on their own route
 * sheet; no other spec visits them.
 */
test('les pages légales publiques se chargent avec leur feuille', async ({ page }) => {
  for (const path of ['/conditions-utilisation', '/politique-confidentialite']) {
    await page.goto(path, { waitUntil: 'domcontentloaded' });
    await expect(page.locator('main, .mentions-page').first(), `page ${path}`).toContainText(/\S/);
    expect(await feuilleChargee(page, 'mentions-page-toolbar'), `feuille de ${path}`).toBe(true);
  }
});

/**
 * The reference screens whose rows carry a delete button, and which the seeded
 * dataset actually fills.
 */
const ROUTES_AVEC_ACTIONS = ['/stands', '/animateurs', '/calendrier'];

test("la colonne d'actions reste visible sur un écran étroit", async ({ browser }) => {
  // These tables are wider than a laptop screen — /animateurs alone overflows
  // by ~260 px at 1000 px wide — and the actions column is the last one, so the
  // delete button used to sit off-screen until you scrolled the table
  // sideways. It is pinned to the right edge (`stickyEnd`); what this checks is
  // that it is reachable without that scroll, which is the whole point.
  const page = await pageAdmin(browser, admin);
  await page.setViewportSize({ width: 900, height: 900 });

  for (const route of ROUTES_AVEC_ACTIONS) {
    await page.goto(route);
    const cellule = page.locator('td.row-actions').first();
    await expect(cellule, `page ${route}`).toBeVisible();

    const dernierBouton = cellule.locator('button').last();
    const boite = await dernierBouton.boundingBox();
    expect(boite, `dernier bouton de ${route}`).not.toBeNull();
    expect(boite!.x + boite!.width, `dernier bouton hors écran sur ${route}`).toBeLessThanOrEqual(
      900,
    );
    expect(boite!.x, `dernier bouton hors écran à gauche sur ${route}`).toBeGreaterThanOrEqual(0);
  }
  await page.context().close();
});

test('le pied de page admin indique la version en cours', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/');
  const pied = page.locator('.app-version-footer');
  await expect(pied).toContainText('Version');
  // The link points at the exact revision the build was cut from: the release
  // page when it sits on a tag, the commit otherwise. It comes first, before the
  // link to the project's website.
  await expect(pied.locator('a[target="_blank"]').first()).toHaveAttribute(
    'href',
    /\/(commit|releases\/tag)\/\S/,
  );
  await page.context().close();
});

test('the rules catalogue documents the animateur + timeslot lock', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  // The rule's panel, opened by its address: the long text lives there.
  await page.goto('/regles?regle=animateurVerrouilleCreneauFige');
  await expect(page.locator('#contenu')).toContainText(
    'Un animateur verrouillé sur un créneau (par exemple après un échange validé)',
  );
  await page.context().close();
});

test("la bascule de langue passe l'interface en anglais", async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/stands');
  await page.getByRole('button', { name: 'Changer de langue' }).click();
  // The switch reloads the app with the English catalog: the tabs of Préparer.
  const onglets = page.locator('nav.etape-onglets');
  await expect(onglets.getByRole('link', { name: 'Staff', exact: true })).toBeVisible();
  await page.goto('/echanges');
  await expect(onglets.getByRole('link', { name: 'Swaps', exact: true })).toBeVisible();
  await page.context().close();
});

/**
 * The six steps of the edition's cycle (#709, then the thread of the edition):
 * each screen is a tab of its step, the quiet menu holds what is not a step,
 * Débogage is for an admin, and the legal pages sit at the foot (#706).
 */
test('six étapes, les écrans rangés sous la leur, un menu discret', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/stands');
  const navigation = page.getByRole('navigation', { name: 'Navigation principale' });
  for (const etape of ['Préparer', 'Calculer', 'Relire', 'Diffuser', 'Jour J', 'Bilan']) {
    await expect(navigation.getByRole('link', { name: new RegExp(etape) })).toBeVisible();
  }
  await expect(navigation.locator('a[aria-current="page"]')).toContainText('Préparer');
  // The tabs of the step on screen, in two groups: the place, the people.
  const onglets = page.locator('nav.etape-onglets');
  for (const onglet of [
    'Stands',
    'Lieux et typologies',
    'Calendrier',
    'Animateurs',
    'Compétences',
    'Disponibilités',
  ]) {
    await expect(onglets.getByRole('link', { name: onglet, exact: true })).toBeVisible();
  }
  // A variant of another screen's question is one of its tabs, not a step.
  await expect(navigation.getByRole('link', { name: 'Compétences' })).toHaveCount(0);
  await expect(page.getByRole('navigation', { name: 'Informations légales' })).toContainText(
    'Accessibilité',
  );

  // « À traiter » is on the landing of a step, and nowhere inside a screen of the menu.
  await page.goto('/publication');
  await expect(page.locator('app-colonne-gauche')).toContainText('À traiter');
  await page.goto('/parametres');
  await expect(page.locator('app-colonne-gauche')).toHaveCount(0);

  // The quiet menu: the settings, the editions and the files, Débogage for an admin.
  await page.getByRole('button', { name: 'Menu' }).click();
  for (const entree of ['Paramètres', 'Éditions', 'Fichiers', 'Débogage', 'Aide']) {
    await expect(page.getByRole('menuitem', { name: entree })).toBeVisible();
  }
  await page.keyboard.press('Escape');

  // Reached by its address anyway, and by the palette.
  await page.goto('/debug');
  await expect(page.locator('#contenu')).toContainText('Dernière analyse');

  await page.goto('/stands');
  // The palette listens once the shell is up: a key pressed before it is lost.
  await expect(page.getByRole('navigation', { name: 'Navigation principale' })).toBeVisible();
  await expect(page.locator('#contenu')).toContainText('Stands');
  await page.keyboard.press('Control+k');
  const palette = page.getByRole('dialog');
  await palette.getByRole('combobox').fill('swagger');
  await palette
    .getByRole('option', { name: /Débogage/ })
    .first()
    .click();
  await expect(page).toHaveURL(/\/debug/);

  // The bench left the Diagnostic for the Siège panel of the Planning page:
  // the word a reader remembers still leads there.
  await page.keyboard.press('Control+k');
  await page.getByRole('dialog').getByRole('combobox').fill('banc');
  await page
    .getByRole('dialog')
    .getByRole('option', { name: /^Planning/ })
    .first()
    .click();
  await expect(page).toHaveURL(/\/journee/);

  // A view of the page already on screen: the router reuses the page, which
  // must follow its address rather than keep the view it was built with.
  await page.goto('/regles');
  await expect(page.locator('#contenu')).toContainText('Ajustements manuels actifs');
  await expect(page.locator('#contenu app-verrouillages-page')).toHaveCount(0);
  await page.keyboard.press('Control+k');
  await page.getByRole('dialog').getByRole('combobox').fill('figer');
  await page
    .getByRole('dialog')
    .getByRole('option', { name: /Règles › Verrouillages/ })
    .click();
  await expect(page).toHaveURL(/\/regles\?onglet=verrouillages/);
  await expect(page.locator('#contenu app-verrouillages-page')).toHaveCount(1);
  await page.context().close();
});
