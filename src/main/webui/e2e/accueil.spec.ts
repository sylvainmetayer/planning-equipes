// The home page (issue #485): « État de l'édition » lists the twelve steps of
// the cycle, each with a state and a link to the screen that moves it — the
// coherence of the referential leading to the feed of alerts and messages. The
// states are the server's; what a browser adds is that the lines render,
// that a seeded edition reads as filled and published, and that a link
// actually lands on the screen it names.

import { APIRequestContext, expect, test } from '@playwright/test';
import { contexteAdmin, pageAdmin, seedPlanning } from './support';
import { repartirDeLaReference } from './reference';

let admin: APIRequestContext;

test.beforeAll(async ({ playwright }, testInfo) => {
  admin = await contexteAdmin(playwright, testInfo.project.use.baseURL as string);
  await repartirDeLaReference(admin);
});

test.afterAll(async () => {
  await admin.dispose();
});

const LIGNES = [
  'referentiels',
  'phase',
  'coherence',
  'collecte',
  'ouvertures',
  'besoin',
  'resolution',
  'problemes',
  'relecture',
  'publication',
  'confirmations',
  'foire',
];

test('the home page lists the twelve steps of the cycle', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/');

  await expect(page.getByRole('heading', { name: "État de l'édition" })).toBeVisible();
  const lignes = page.locator('li.accueil-ligne');
  await expect(lignes).toHaveCount(LIGNES.length);
  for (const id of LIGNES) {
    await expect(page.locator(`li[data-ligne="${id}"]`), `ligne ${id}`).toBeVisible();
  }
  // Every line carries its state and a link: nothing is a dead end. The
  // coherence has none while it holds no anomaly, and the phase unfolds its
  // own control in place, so it has no link out either.
  expect(await page.locator('li.accueil-ligne a.accueil-lien').count()).toBeGreaterThanOrEqual(
    LIGNES.length - 2,
  );
  await expect(page.locator('li[data-ligne="phase"] app-phase-edition-control')).toBeVisible();
  // Never the raw score: the reading is in sentences.
  await expect(page.locator('#contenu')).not.toContainText(/\dhard\//);
  await expect(page.locator('.accueil-bilan')).toContainText('à faire');
  await page.context().close();
});

test("le pas à pas conduit d'une étape à l'autre, au clavier, et se quitte sans rien perdre", async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/');

  await page.getByRole('link', { name: /pas à pas/ }).click();
  const bloc = page.locator('[data-bloc="pas-a-pas"]');
  await expect(bloc).toBeVisible();
  // The focus follows to the step's title, which a screen reader then reads.
  await expect(bloc.getByRole('heading', { level: 2 })).toBeFocused();
  // One step at a time: the checklist itself gives way.
  await expect(page.locator('li.accueil-ligne')).toHaveCount(0);

  const rang = await bloc.locator('.pas-a-pas-rang').innerText();
  await bloc.getByRole('link', { name: 'Suivant' }).click();
  await expect(bloc.locator('.pas-a-pas-rang')).not.toHaveText(rang);
  await expect(bloc.getByRole('heading', { level: 2 })).toBeFocused();

  // Leaving loses nothing: the state is the data's, and the home reads it as before.
  await bloc.getByRole('link', { name: 'Quitter le pas à pas' }).click();
  await expect(page.locator('li.accueil-ligne')).toHaveCount(LIGNES.length);
  await expect(page.getByRole('link', { name: /pas à pas/ })).toBeVisible();
  await page.context().close();
});

test('une édition amorcée lit ses référentiels et sa publication, et chaque lien mène au bon écran', async ({
  browser,
}) => {
  await seedPlanning(admin);
  const page = await pageAdmin(browser, admin);
  await page.goto('/');

  const referentiels = page.locator('li[data-ligne="referentiels"]');
  // Filled, but not done: the seed's stands offer game categories nobody
  // among its two animateurs masters, and an orphan category is worth a look.
  await expect(referentiels).toContainText('À vérifier');
  await expect(referentiels).toContainText(/typologie\(s\) orpheline\(s\)/);
  // The reference database carries stands of its own; the seed adds its two animateurs.
  await expect(referentiels).toContainText(/\d{1,6} stands · 2 animateurs/);
  // seedPlanning publishes what it seeds: nobody is left to warn.
  const publication = page.locator('li[data-ligne="publication"]');
  await expect(publication).toContainText('À jour');
  // Nothing was ever solved on this fixture — the seats were written straight in.
  await expect(page.locator('li[data-ligne="resolution"]')).toContainText('Aucun calcul');

  // The links land where they say: the staffing tab of the Diagnostic, then « Calculer ».
  await page.locator('li[data-ligne="besoin"] a.accueil-lien').click();
  await expect(page).toHaveURL(/\/diagnostic\?onglet=besoin$/);
  await expect(page.locator('#contenu')).toContainText('Minimum retenu');

  await page.goto('/');
  await page.locator('li[data-ligne="resolution"] a.accueil-lien').click();
  await expect(page).toHaveURL(/\/journee\?onglet=calculer$/);
  await expect(page.getByRole('button', { name: 'Calculer le planning' })).toBeVisible();
  await page.context().close();
});

/**
 * The bell of the toolbar opens « À traiter aujourd'hui » on the home screen: the plan's alerts, the
 * anomalies of the referential and the history of the messages are one feed,
 * which the type kept in the address narrows.
 */
test("la cloche mène au fil d'alertes et de messages, que le type dans l'adresse restreint", async ({
  browser,
}) => {
  const page = await pageAdmin(browser, admin);
  await page.goto('/stands');
  await page.locator('a.notifications-toggle').click();
  await expect(page).toHaveURL(/\/#a-traiter$/);
  await expect(page.locator('#a-traiter')).toBeVisible();
  await expect(page.locator('#fil-accueil')).toBeVisible();

  // The feed on its messages, the filter in the URL.
  await page.goto('/?type=messages#a-traiter');
  await expect(page).toHaveURL(/\/\?type=messages#a-traiter$/);
  await expect(page.locator('#fil-accueil a[aria-current="true"]')).toContainText('Messages');
  // The messages are folded in the plain feed but always open under their filter.
  await expect(page.getByRole('button', { name: 'Tout marquer comme lu' })).toBeVisible();

  // A filter holding nothing is not offered, but the address can still select it,
  // and "Tout" drops the filter.
  await page.goto('/?type=alertes#a-traiter');
  await expect(page.locator('#fil-accueil nav a[aria-current="true"]')).toContainText(
    'Alertes du plan',
  );
  await page.locator('#fil-accueil nav a', { hasText: 'Tout' }).click();
  await expect(page).toHaveURL(/\/#a-traiter$/);
  await page.context().close();
});
