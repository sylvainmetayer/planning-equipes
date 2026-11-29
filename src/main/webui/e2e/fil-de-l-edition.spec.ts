// The thread of the edition through a browser: the application opens on the
// step in progress, the six steps carry their status, « Relire » is a day book
// (the list of days, one page per day, the reports of the whole edition under
// one entry) and the status line sits at the foot of every page.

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

test("l'application s'ouvre sur l'étape en cours, et chaque étape dit son état", async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/');

  // No separate home: the address leads to the landing of one step.
  await expect(page).not.toHaveURL(/\/(\?.*)?$/);
  const navigation = page.getByRole('navigation', { name: 'Navigation principale' });
  await expect(navigation.locator('a[aria-current="page"]')).toHaveCount(1);
  for (const etape of ['Préparer', 'Calculer', 'Relire', 'Diffuser', 'Jour J', 'Bilan']) {
    await expect(navigation.getByRole('link', { name: new RegExp(etape) })).toBeVisible();
  }
  // Every step says its status; a step not open still opens, with its reason.
  await expect(navigation.locator('a[data-statut]')).toHaveCount(6);
  await expect(navigation.locator('a[data-etape="bilan"]')).toContainText('pas encore ouverte');
  await navigation.locator('a[data-etape="bilan"]').click();
  await expect(page).toHaveURL(/\/mesures$/);
  await expect(page.locator('#contenu')).toContainText(/\S/);

  // The counter of the band leads to the step in progress, and the status line is always there.
  await expect(page.locator('a[data-testid="a-traiter"]')).toBeVisible();
  await expect(page.locator('app-ligne-etat')).toContainText(/Dernier calcul|Aucun calcul/);
  await page.context().close();
});

test("Relire : le carnet des journées, une page par journée, et « Toute l'édition »", async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/relire');

  await expect(
    page.getByRole('heading', { level: 1, name: 'Relire : les journées' }),
  ).toBeVisible();
  const lignes = page.locator('.relire-table tbody tr');
  await expect(lignes.first()).toBeVisible();
  await expect(lignes.first()).toContainText(/À relire|Relue|Figée/);
  // The landing of the step carries « À traiter » on the left.
  await expect(page.locator('app-colonne-gauche')).toContainText('À traiter');

  // One day, one page: its head, its state, its actions and its planning.
  await lignes.first().getByRole('link').click();
  await expect(page).toHaveURL(/\/relire\/\d{4}-\d{2}-\d{2}$/);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Marquer relue' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Imprimer' })).toBeVisible();
  await expect(page.locator('.relire-chiffres')).toContainText('Postes pourvus');
  // Inside the day book the left column lists the days.
  await expect(page.locator('app-colonne-gauche')).toContainText('Les journées');
  // The three renderings of the day's planning.
  await page.getByRole('button', { name: 'Stand', exact: true }).click();
  await expect(page).toHaveURL(/vue=stand/);
  await page.getByRole('button', { name: 'Carte', exact: true }).click();
  await expect(page).toHaveURL(/vue=carte/);

  // The reports of the whole edition are one entry, in three groups.
  await page.getByRole('link', { name: "Toute l'édition" }).first().click();
  await expect(page).toHaveURL(/\/relire\/edition$/);
  for (const groupe of ['À corriger', 'À anticiper', 'Équité et confort']) {
    await expect(page.getByRole('heading', { name: groupe })).toBeVisible();
  }
  await page.getByRole('link', { name: 'Repas et pauses' }).click();
  await expect(page).toHaveURL(/\/diagnostic\?onglet=repas-pauses$/);
  await page.context().close();
});

test("l'étape Relire garde ses adresses : le Planning et le Diagnostic y restent rangés", async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  const navigation = page.getByRole('navigation', { name: 'Navigation principale' });
  for (const adresse of ['/journee?vue=stand', '/diagnostic?onglet=charge', '/relire/edition']) {
    await page.goto(adresse);
    await expect(navigation.locator('a[aria-current="page"]'), adresse).toContainText('Relire');
  }
  // « Calculer » and « Versions du plan » are the tabs of the next step.
  await page.goto('/journee?onglet=versions');
  await expect(navigation.locator('a[aria-current="page"]')).toContainText('Calculer');
  await page.context().close();
});
