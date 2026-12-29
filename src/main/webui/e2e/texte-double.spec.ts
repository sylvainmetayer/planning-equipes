// The text doubled on a phone (WCAG 1.4.4, RGAA 10.4): on every page, nothing
// leaves the screen and no word is cut. A table that scrolls in its own frame
// is fine, and so is an ellipsis that says it cuts.

import { APIRequestContext, expect, Page, test } from '@playwright/test';
import {
  SEED,
  contexteAdmin,
  jetonDe,
  ouvrirSessionEspace,
  pageAdmin,
  publierPlanning,
  seedPlanning,
} from './support';
import { repartirDeLaReference } from './reference';

let admin: APIRequestContext;
let jeton: string;

test.beforeAll(async ({ playwright }, testInfo) => {
  admin = await contexteAdmin(playwright, testInfo.project.use.baseURL as string);
  await repartirDeLaReference(admin);
  await seedPlanning(admin);
  await publierPlanning(admin);
  jeton = await jetonDe(admin, SEED.demandeur);
});

test.afterAll(async () => {
  await admin.dispose();
});

const ADMINISTRATION = [
  '/',
  '/stands',
  '/calendrier',
  '/animateurs',
  '/fichiers',
  '/journee',
  '/diagnostic',
  '/regles',
  '/publication',
  '/echanges',
  '/aujourdhui',
  '/parametres',
  '/editions',
  '/aide',
];

const ESPACE = ['', '/echanges', '/contacts', '/disponibilites', '/covoiturage', '/aide'];

/** What a reader cannot reach once the text is doubled, one line per element. */
async function defauts(page: Page, chemin: string): Promise<string[]> {
  await page.goto(chemin);
  await expect(page.locator('#contenu')).not.toBeEmpty();
  // The data, not only the title; and the espace itself, not its sign-in card.
  await page.waitForLoadState('networkidle');
  await expect(page.locator('.espace-code')).toHaveCount(0);
  await page.evaluate(() => {
    document.documentElement.style.fontSize = '200%';
  });
  await page.evaluate(() => new Promise((done) => requestAnimationFrame(() => done(null))));
  const vus = await page.evaluate(() => {
    const largeur = document.documentElement.clientWidth;
    const nom = (e: Element) =>
      `${e.tagName.toLowerCase()}${[...e.classList]
        .filter((classe) => !classe.startsWith('ng-'))
        .slice(0, 3)
        .map((classe) => `.${classe}`)
        .join('')} « ${(e.textContent ?? '').trim().replace(/\s+/g, ' ').slice(0, 30)} »`;
    const defile = (e: Element | null): boolean =>
      !!e &&
      e !== document.body &&
      (/auto|scroll/.test(getComputedStyle(e).overflowX) || defile(e.parentElement));
    // Cut with an ellipsis that is really drawn, by a box that is itself on screen.
    const abrege = (e: Element | null): boolean => {
      if (!e || e === document.body) return false;
      const style = getComputedStyle(e);
      const cadre = e.getBoundingClientRect();
      return (
        (style.textOverflow === 'ellipsis' &&
          /hidden|clip/.test(style.overflowX) &&
          cadre.left >= -1 &&
          cadre.right <= largeur + 1) ||
        abrege(e.parentElement)
      );
    };
    const lignes: string[] = [];
    const trop = document.documentElement.scrollWidth - largeur;
    if (trop > 0) lignes.push(`la page déborde de ${trop} px`);
    for (const e of document.querySelectorAll('body *')) {
      const texte = [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent?.trim());
      if (!texte || !e.checkVisibility({ visibilityProperty: true, opacityProperty: true })) {
        continue;
      }
      const style = getComputedStyle(e);
      const cadre = e.getBoundingClientRect();
      // Text kept for screen readers alone, and what is parked off screen (closed drawer).
      if (cadre.width < 2 || cadre.height < 2 || cadre.right <= 0) {
        continue;
      }
      if (!defile(e) && !abrege(e) && (cadre.right > largeur + 1 || cadre.left < -1)) {
        lignes.push(`hors de l'écran : ${nom(e)}`);
      } else if (
        (style.textOverflow !== 'ellipsis' &&
          /hidden|clip/.test(style.overflowX) &&
          e.scrollWidth > e.clientWidth + 1) ||
        (/hidden|clip/.test(style.overflowY) && e.scrollHeight > e.clientHeight + 2)
      ) {
        lignes.push(`coupé : ${nom(e)}`);
      }
    }
    return [...new Set(lignes)].slice(0, 12);
  });
  return vus.map((ligne) => `${chemin.replace(/\/animateur\/[^/]+/, '/animateur/…')} : ${ligne}`);
}

test("texte doublé, rien ne sort de l'écran dans l'espace animateur", async ({ browser }) => {
  const contexte = await browser.newContext({ viewport: { width: 390, height: 800 } });
  const page = await contexte.newPage();
  await ouvrirSessionEspace(page.request, jeton, `${SEED.demandeur}@example.org`);
  const trouves: string[] = [];
  for (const onglet of ESPACE)
    trouves.push(...(await defauts(page, `/animateur/${jeton}${onglet}`)));
  expect(trouves).toEqual([]);
  await contexte.close();
});

test("texte doublé, rien ne sort de l'écran dans l'administration", async ({ browser }) => {
  const page = await pageAdmin(browser, admin);
  await page.setViewportSize({ width: 390, height: 800 });
  const trouves: string[] = [];
  for (const chemin of ADMINISTRATION) trouves.push(...(await defauts(page, chemin)));
  expect(trouves).toEqual([]);
  await page.context().close();
});
