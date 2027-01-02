// The top bar on a phone: at 360 and 390 px no admin page scrolls sideways,
// and logout and language stay two taps away, through the account menu.

import { APIRequestContext, expect, test } from '@playwright/test';
import { contexteAdmin, pageAdmin } from './support';
import { repartirDeLaReference } from './reference';

let admin: APIRequestContext;

test.beforeAll(async ({ playwright }, testInfo) => {
  admin = await contexteAdmin(playwright, testInfo.project.use.baseURL as string);
  await repartirDeLaReference(admin);
});

test.afterAll(async () => {
  await admin.dispose();
});

/** Every page of the menu, and the off-menu pages the bar is drawn on. */
const PAGES = [
  '/',
  '/stands',
  '/calendrier',
  '/animateurs',
  '/fichiers',
  '/journee',
  '/journee?onglet=calculer',
  '/diagnostic',
  '/regles',
  '/publication',
  '/echanges',
  '/aujourdhui',
  '/parametres',
  '/editions',
  '/mesures',
  '/debug',
  '/aide',
  '/nouveautes',
  '/rh',
  '/responsable',
];

for (const largeur of [360, 390]) {
  test(`à ${largeur} px, aucune page de l'administration ne défile en largeur`, async ({
    browser,
  }) => {
    const page = await pageAdmin(browser, admin);
    await page.setViewportSize({ width: largeur, height: 800 });
    const debordements: string[] = [];
    for (const chemin of PAGES) {
      await page.goto(chemin);
      await expect(page.locator('#contenu, main').first()).not.toBeEmpty();
      const mesure = await page.evaluate(() => {
        const barre = document.querySelector<HTMLElement>('mat-toolbar');
        return {
          document: document.documentElement.scrollWidth - document.documentElement.clientWidth,
          barre: barre ? barre.scrollWidth - barre.clientWidth : 0,
        };
      });
      if (mesure.document > 0 || mesure.barre > 0) {
        debordements.push(`${chemin} : document +${mesure.document} px, barre +${mesure.barre} px`);
      }
    }
    expect(debordements).toEqual([]);
    await page.context().close();
  });
}

test('au téléphone, la langue et la déconnexion sont à deux touchers', async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.setViewportSize({ width: 390, height: 800 });
  await page.goto('/');
  await page.getByRole('button', { name: /^Compte/ }).click();
  await expect(page.getByRole('menuitem', { name: /Changer de langue/ })).toBeVisible();
  await expect(page.getByRole('menuitem', { name: 'Se déconnecter' })).toBeVisible();
  await page.getByRole('menuitem', { name: /Changer de langue/ }).click();
  // The switch reloads the app in English. The menu's entries are no proof at
  // this width: the drawer is closed, so they are out of the accessibility
  // tree. The bar's own account button is on screen, and says it in English.
  await expect(page.locator('html')).toHaveAttribute('lang', 'en');
  await expect(page.getByRole('button', { name: /^Account/ })).toBeVisible();
  await page.context().close();
});
