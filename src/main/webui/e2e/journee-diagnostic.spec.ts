// The two pages that gathered eight screens: the day under its four
// renderings, and the diagnostic under its tabs. What a unit test cannot
// see is pinned here — that switching the rendering fetches nothing again,
// that the addresses of the former screens are gone (5.0), and that Leaflet
// only travels with the map.

import { APIRequestContext, expect, test, type Page } from '@playwright/test';
import { contexteAdmin, pageAdmin, SEED, seedPlanning } from './support';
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

/** Every `/api/…` request the page sends from now on, by path. */
function espionnerLApi(page: Page): string[] {
  const chemins: string[] = [];
  page.on('request', (requete) => {
    const url = new URL(requete.url());
    if (url.pathname.startsWith('/api/')) {
      chemins.push(url.pathname);
    }
  });
  return chemins;
}

test('la journée change de rendu sans relire le planning, et garde le jour choisi', async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/journee');
  await expect(page.locator('#contenu')).toContainText('Planning');
  // The rail is the default mode of the view « Jour », the table its other mode.
  await expect(page.locator('.rail-table')).toBeVisible();

  const appels = espionnerLApi(page);
  const rendus = page.getByRole('radiogroup', { name: 'Vue du planning' });
  const modes = page.getByRole('radiogroup', { name: 'Mode de la vue Jour' });
  await modes.getByText('Tableau').click();
  await expect(page.locator('.jour-table')).toBeVisible();
  await expect(page).toHaveURL(/vue=jour&mode=tableau/);
  await modes.getByText('Rail').click();
  await expect(page.locator('.rail-table')).toBeVisible();
  await expect(page).not.toHaveURL(/vue=/);

  await rendus.getByText('Carte').click();
  await expect(page.locator('.leaflet-container')).toBeVisible();
  await expect(page).toHaveURL(/vue=carte/);

  await rendus.getByText('Jour').click();
  await expect(page.locator('.rail-table')).toBeVisible();
  await expect(page).not.toHaveURL(/vue=/);

  // Several switches, and the plan, the breaks and the referentials were read
  // once, before the spy: nothing was fetched again — the table no longer
  // re-reads a count of persisted assignments either (issue #712).
  expect(appels.filter((chemin) => chemin.startsWith('/api/planning'))).toEqual([]);
  expect(appels.filter((chemin) => chemin === '/api/pauses')).toEqual([]);

  // Stand and Personne read their own reports: outside the no-refetch count above.
  await rendus.getByText('Stand').click();
  await expect(page.locator('.planning-grille').first()).toBeVisible();
  await expect(page).toHaveURL(/vue=stand/);

  await rendus.getByText('Personne').click();
  await expect(page.locator('.planning-grille').first()).toBeVisible();
  await expect(page).toHaveURL(/vue=personne/);

  await page.context().close();
});

test('a former screen address is an unknown one since 5.0, the mailed one apart', async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  const pathname = () => new URL(page.url()).pathname;

  // The former screens' addresses are no route any more: the wildcard sends them home.
  for (const former of ['/rail-jour?vue=libres', '/day-calendar', '/pauses', '/marge', '/hours']) {
    await page.goto(former);
    await expect.poll(pathname, { message: former }).toBe('/');
  }

  // A former value of a query param is read like any unknown one: the default view.
  await page.goto('/journee?vue=calendrier');
  await expect(page.locator('.rail-table')).toBeVisible();
  await page.goto('/journee?axe=stand&vue=treemap');
  await expect(page.locator('.rail-table')).toBeVisible();
  await page.goto('/diagnostic?onglet=fragilite');
  await expect.poll(pathname).toBe('/diagnostic');
  await expect(page).not.toHaveURL(/onglet=risques/);

  // A date in `jour` opens that day, where it used to be ignored in silence.
  // Read as `date`, and written back under it: the day is always in the address.
  await page.goto(`/journee?jour=${SEED.jour}`);
  await expect(page).toHaveURL(new RegExp(`/journee\\?date=${SEED.jour}$`));

  // The end-of-solve mails already sent name `/problemes`: it still lands.
  await page.goto('/problemes');
  await expect(page).toHaveURL(/\/diagnostic/);
  await expect(page.locator('#contenu')).toContainText('Diagnostic');

  // Fragilité, « À former » and Tension are the three sections of Risques.
  await page.goto('/diagnostic?onglet=risques&section=former');
  await expect(page.locator('#risques-former')).toBeFocused();
  // A landing, not a view: once obeyed, `section` leaves the address.
  await expect(page).not.toHaveURL(/section=/);

  // The volumetry and the plan by typologie are sections of Besoin.
  await page.goto('/diagnostic?onglet=besoin');
  await expect(page.locator('#besoin-volumetrie')).toContainText('Volumétrie du problème');
  await expect(page.locator('#besoin-par-typologie')).toContainText('typologie par typologie');
  await page.context().close();
});

test('le diagnostic ne mène à aucune timeline et ne se dit plus à l’essai', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  for (const onglet of ['problemes', 'besoin', 'risques', 'charge']) {
    await page.goto(`/diagnostic?onglet=${onglet}`);
    await expect(page.locator('#contenu h1')).toHaveCount(1);
    await expect(page.locator('#contenu a[href^="/timeline"]')).toHaveCount(0);
    await expect(page.locator('#contenu')).not.toContainText('livré à l’essai');
    await expect(page.locator('#contenu')).not.toContainText("livré à l'essai");
  }
  await page.context().close();
});

/**
 * Issue #712: on a 1440 × 900 screen the first line of the plan shows without
 * scrolling, whatever the rendering — the day, the filters, the relecture and
 * the consigne fit above it.
 */
test('the planning reads without scrolling, in every view', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.setViewportSize({ width: 1440, height: 900 });
  // The address of each rendering, and the first thing it shows.
  const renderings: Record<string, string> = {
    'vue=jour&mode=tableau': '.jour-table tbody th',
    'vue=jour&mode=rail': '.rail-table tbody th',
    'vue=carte': '.leaflet-container',
    'vue=stand': '.planning-grille tbody th',
    'vue=personne': '.planning-grille tbody th',
  };
  for (const [query, selector] of Object.entries(renderings)) {
    await page.goto(`/journee?${query}&date=${SEED.jour}`);
    const first = page.locator(selector).first();
    await expect(first, `rendu ${query}`).toBeVisible();
    const box = await first.boundingBox();
    expect(box, `rendu ${query}`).not.toBeNull();
    expect(box!.y, `premier nom du rendu ${query} sous la ligne de flottaison`).toBeLessThan(900);
  }
  await page.context().close();
});

test("Leaflet ne voyage qu'avec le rendu carte", async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  const scripts: string[] = [];
  page.on('response', (reponse) => {
    if (reponse.request().resourceType() === 'script') {
      scripts.push(reponse.url());
    }
  });
  await page.goto('/journee?vue=jour&mode=rail');
  await expect(page.locator('.rail-table')).toBeVisible();
  const avantLaCarte = scripts.length;

  await page.getByRole('radiogroup', { name: 'Vue du planning' }).getByText('Carte').click();
  await expect(page.locator('.leaflet-container')).toBeVisible();

  // The map's chunk arrives with the map, not with the page.
  expect(scripts.length).toBeGreaterThan(avantLaCarte);
  await page.context().close();
});

test('le diagnostic ouvre ses onglets sans changer de page, chacun avec son état', async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/diagnostic');
  await expect(page.locator('#contenu')).toContainText('Diagnostic');
  await expect(page.locator('.probleme-counts, .calendar-meta').first()).toBeVisible();
  // One heading only: the tab's own title stays out.
  await expect(page.locator('#contenu h1')).toHaveCount(1);

  const onglets = page.getByRole('radiogroup', { name: 'Onglet du diagnostic' });
  await onglets.getByText('Risques').click();
  await expect(page).toHaveURL(/onglet=risques/);
  const champ = page.getByLabel('Filtrer', { exact: true });
  await champ.fill('Alice');
  // The tab's own state sits next to the page's key, neither erasing the other.
  await expect(page).toHaveURL(/onglet=risques/);
  await expect(page).toHaveURL(/[?&]q=Alice/);

  await onglets.getByText('Besoin en animateurs').click();
  await expect(page).toHaveURL(/onglet=besoin/);
  await expect(page.locator('#contenu')).toContainText('Minimum retenu');

  await onglets.getByText('Risques').click();
  await expect(page).toHaveURL(/onglet=risques/);
  await expect(page.locator('#contenu')).toContainText('Tension, tranche par tranche');

  await onglets.getByText('Charge').click();
  await expect(page).toHaveURL(/onglet=charge/);
  await expect(page.locator('#contenu')).toContainText('Heures pour la paie (CSV)');
  await expect(page.locator('#contenu h1')).toHaveCount(1);
  // Charge reads its own name filter, not the one typed on Risques (`q`).
  await expect(page.getByLabel('Filtrer par nom')).toHaveValue('');
  await page.getByLabel('Filtrer par nom').fill('Bruno');
  await expect(page).toHaveURL(/[?&]nom=Bruno/);
  await onglets.getByText('Risques').click();
  await expect(page.getByLabel('Filtrer', { exact: true })).toHaveValue('Alice');

  await onglets.getByText('Repas et pauses').click();
  await expect(page).toHaveURL(/onglet=repas-pauses/);
  await expect(page.locator('#contenu')).toContainText('Enchaînements serrés entre deux stands');
  await expect(page.locator('#contenu')).toContainText('Combien de personnes mangent');
  await expect(
    page.locator('#contenu').getByRole('link', { name: 'Règles du planning' }),
  ).toBeVisible();
  await expect(page.locator('#contenu h1')).toHaveCount(1);
  await page.context().close();
});
