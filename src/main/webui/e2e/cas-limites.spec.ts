// Edge cases of the foire au planning perimeter (issue #165): token
// revocation seen from the browser, the prevalidation verdict travelling to
// both sides, and admin deep links without a session.

import { APIRequestContext, expect, test } from '@playwright/test';
import {
  SEED,
  contexteAdmin,
  jetonDe,
  ouvrirSessionEspace,
  pageAdmin,
  seedPlanning,
  ouvrirSelect,
} from './support';
import { repartirDeLaReference } from './reference';

const EMAIL_ALICE = `${SEED.demandeur}@example.org`;

let admin: APIRequestContext;

test.beforeAll(async ({ playwright }, testInfo) => {
  const baseURL = testInfo.project.use.baseURL as string;
  admin = await contexteAdmin(playwright, baseURL);
  await repartirDeLaReference(admin);
});

test.afterAll(async () => {
  await admin.dispose();
});

test.describe('cas limites', () => {
  test("régénérer le jeton tue l'ancien lien, le nouveau prend le relais", async ({ page }) => {
    await seedPlanning(admin);
    const ancienJeton = await jetonDe(admin, SEED.demandeur);
    await ouvrirSessionEspace(page.request, ancienJeton, EMAIL_ALICE);

    // The old link works…
    await page.goto(`/animateur/${ancienJeton}`);
    await expect(page.getByText('Alice E2E')).toBeVisible();

    // …until the admin rotates the token.
    const rotation = await admin.post(`/api/animateurs/${SEED.demandeur}/token`, {
      headers: { 'Content-Type': 'application/json' },
    });
    expect(rotation.ok(), await rotation.text()).toBe(true);
    const { token: nouveauJeton } = (await rotation.json()) as { token: string };
    expect(nouveauJeton).not.toBe(ancienJeton);

    // The already-open page dies on reload: clean dead end, no leak.
    await page.reload({ waitUntil: 'domcontentloaded' });
    await expect(
      page.getByText("Ce lien n'est pas (ou plus) valide", { exact: false }),
    ).toBeVisible();
    await expect(page.getByText('Alice E2E')).toHaveCount(0);

    // The API answers the same 404 as a never-issued token.
    const reponse = await page.request.get(`/api/espace-animateur/${ancienJeton}`);
    expect(reponse.status()).toBe(404);

    // The regenerated link opens the same espace.
    await page.goto(`/animateur/${nouveauJeton}`);
    await expect(page.getByText('Alice E2E')).toBeVisible();
  });

  test('une demande infaisable est signalée à l’animateur et à l’admin', async ({
    page,
    browser,
  }) => {
    test.slow();
    await seedPlanning(admin, { avecCollegueIndisponible: true });
    const jeton = await jetonDe(admin, SEED.demandeur);
    await ouvrirSessionEspace(page.request, jeton, EMAIL_ALICE);

    // Alice asks to swap with Chloé, who declared the day off.
    await page.goto(`/animateur/${jeton}/echanges`);
    await ouvrirSelect(page, 'Créneau concerné');
    await page.getByRole('option').first().click();
    await ouvrirSelect(page, 'Échanger avec');
    await page.getByRole('option', { name: 'Chloé E2E' }).click();
    await page.getByRole('button', { name: 'Envoyer ma demande' }).click();

    // Stored anyway, but flagged with the business description of the break.
    await expect(page.getByText('En attente').first()).toBeVisible();
    await expect(page.getByText('poserait un problème', { exact: false })).toBeVisible();
    await expect(page.getByText('indisponible', { exact: false }).first()).toBeVisible();

    // The admin sees the same warning on the demande.
    const pageEchanges = await pageAdmin(browser, admin);
    await pageEchanges.goto('/echanges');
    await expect(
      pageEchanges.getByText('Signalée infaisable à la soumission', { exact: false }),
    ).toBeVisible();
    await pageEchanges.context().close();
  });

  /**
   * « Qui peut me remplacer ? » : Alice ne veut pas de son créneau et n'a
   * personne en tête. Elle ne désigne que SON siège, et l'assistant lui rend
   * les trois façons d'en sortir — on la libère, elle échange sur le même
   * créneau, ou elle échange contre un créneau d'un autre jour. Il propose, il
   * ne soumet rien : le choix retenu retombe dans le formulaire ordinaire.
   */
  test('« qui peut me remplacer ? » propose les trois façons d’échanger', async ({ page }) => {
    await seedPlanning(admin, { avecCollegueIndisponible: true, avecCollegueLibre: true });
    const jeton = await jetonDe(admin, SEED.demandeur);
    await ouvrirSessionEspace(page.request, jeton, EMAIL_ALICE);

    await page.goto(`/animateur/${jeton}/echanges`);
    // Le créneau, et rien d'autre : aucun collègue n'est choisi avant la recherche.
    await ouvrirSelect(page, 'Créneau concerné');
    await page.getByRole('option').first().click();
    await page.getByRole('button', { name: 'Qui peut me remplacer ?' }).click();

    // Trois familles, trois sections : elles ne se valent pas pour qui lit.
    const libere = page.locator('.espace-suggestions-liste').nth(0);
    await expect(page.getByRole('heading', { name: 'On vous libère de ce créneau' })).toBeVisible();
    await expect(libere).toContainText('Denis E2E');
    await expect(libere).toContainText("vous n'êtes plus de service");

    // Denis tient aussi un siège le lendemain : c'est l'échange d'un jour
    // contre un autre, celui qui fait de ce bouton un assistant d'ÉCHANGE.
    const dirige = page.locator('.espace-suggestions-liste').nth(1);
    await expect(
      page.getByRole('heading', { name: 'Vous échangez contre un autre créneau' }),
    ).toBeVisible();
    await expect(dirige).toContainText('Denis E2E');
    await expect(dirige).toContainText('Stand E2E deux');

    // Bruno travaille déjà ce créneau : l'échange tient, mais Alice ne serait
    // pas libérée — elle changerait de stand.
    const croise = page.locator('.espace-suggestions-liste').nth(2);
    await expect(
      page.getByRole('heading', { name: 'Vous échangez sur ce même créneau' }),
    ).toBeVisible();
    await expect(croise).toContainText('Bruno E2E');

    // Chloé a posé la journée : l'échange casserait une règle, elle n'est jamais proposée.
    await expect(
      page.locator('.espace-suggestions-liste li').filter({ hasText: 'Chloé E2E' }),
    ).toHaveCount(0);

    // Retenir l'échange d'un jour contre un autre remplit le formulaire — le
    // collègue ET le créneau repris — sans rien soumettre de lui-même.
    await dirige.getByRole('button', { name: 'Choisir' }).first().click();
    // A search field: the colleague is its input's value, not its text.
    await expect(page.getByRole('combobox', { name: 'Échanger avec' })).toHaveValue('Denis E2E');
    await expect(
      page
        .locator('mat-form-field')
        .filter({ hasText: 'Son créneau que je veux en échange' })
        .first(),
    ).toContainText('Stand E2E deux');
    await expect(page.getByText('En attente du collègue')).toHaveCount(0);

    // Et la demande construite depuis une suggestion part comme une autre, en
    // gardant le créneau repris en échange.
    await page.getByRole('button', { name: 'Ajouter une autre demande' }).click();
    await expect(page.locator('.espace-brouillons li').first()).toContainText('contre');
    await page.getByRole('button', { name: 'Envoyer ma demande' }).click();
    await expect(page.getByText('En attente du collègue').first()).toBeVisible();
  });

  test("fermer la foire rend l'espace consultable seulement, téléchargements compris", async ({
    page,
    browser,
  }) => {
    test.slow();
    await seedPlanning(admin);
    const jeton = await jetonDe(admin, SEED.demandeur);
    await ouvrirSessionEspace(page.request, jeton, EMAIL_ALICE);

    // The admin closes the foire from the Échanges screen: its state line
    // carries « Fermer » while it is open (configured on Paramètres › Édition).
    const pageEchanges = await pageAdmin(browser, admin);
    await pageEchanges.goto('/echanges');
    const etat = pageEchanges.locator('.guichet-etat');
    await expect(etat).toBeVisible();
    const fermer = etat.getByRole('button', { name: 'Fermer' });
    if ((await fermer.count()) > 0) {
      await fermer.click();
    }
    // The status line, not the transient snack bar carrying the same words.
    await expect(etat).toContainText('Foire au planning fermée');

    // The animateur can still browse — but not submit: no form, a clear banner.
    await page.goto(`/animateur/${jeton}/echanges`);
    await expect(page.getByText('La foire au planning est fermée', { exact: false })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Ajouter une autre demande' })).toHaveCount(0);

    // The API refuses too: closing is enforced server-side.
    const refus = await page.request.post(`/api/espace-animateur/${jeton}/demandes`, {
      data: [
        {
          creneauId: SEED.creneauId,
          standId: SEED.standDemandeur,
          cibleId: SEED.cible,
          motif: null,
        },
      ],
    });
    expect(refus.status()).toBe(400);

    // The planning stays consultable and downloadable. The band is carried
    // under all three tabs since issue #615, so the day one answers here; the
    // ICS file is a fallback of the subscription's panel, one fold further.
    // The two PDF layouts sit in the « Emporter » menu of the tab row.
    await page.getByRole('link', { name: 'Planning', exact: true }).click();
    await page.getByRole('button', { name: 'Emporter mon planning' }).click();
    await expect(page.getByRole('menuitem', { name: 'Livret PDF' })).toBeVisible();
    await expect(page.getByRole('menuitem', { name: 'Feuille recto-verso' })).toBeVisible();
    await page.keyboard.press('Escape');
    await page.getByRole('button', { name: "Abonnement agenda : copier l'adresse" }).click();
    await expect(page.getByRole('link', { name: 'Fichier ICS' })).toBeVisible();
    const pdf = await page.request.get(`/api/espace-animateur/${jeton}/planning.pdf`);
    expect(pdf.status()).toBe(200);
    expect((await pdf.body()).subarray(0, 5).toString()).toBe('%PDF-');
    const ics = await page.request.get(`/api/espace-animateur/${jeton}/planning.ics`);
    expect(ics.status()).toBe(200);
    expect(await ics.text()).toContain('BEGIN:VCALENDAR');

    // Reopening is configured on Paramètres › Édition, where the three
    // guichets sit together; the Échanges state line then says so.
    await pageEchanges.goto('/parametres?onglet=edition');
    const guichetFoire = pageEchanges.locator('section[aria-labelledby="guichet-foire"]');
    await guichetFoire.getByRole('switch', { name: 'Foire au planning ouverte' }).click();
    await guichetFoire.getByRole('button', { name: 'Enregistrer' }).click();
    await pageEchanges.goto('/echanges');
    await expect(pageEchanges.locator('.guichet-etat')).toContainText('Foire au planning ouverte');
    await pageEchanges.context().close();
    await page.reload({ waitUntil: 'domcontentloaded' });
    await page.getByRole('link', { name: 'Échanges', exact: true }).click();
    await expect(page.getByRole('button', { name: 'Ajouter une autre demande' })).toBeVisible();
  });

  test('un lien profond admin sans session passe par la connexion', async ({ browser }) => {
    const contexteAnonyme = await browser.newContext();
    const page = await contexteAnonyme.newPage();
    await page.goto('/animateurs');
    // The address it asked for rides along, for the return after signing in.
    await expect(page).toHaveURL(/\/login\?retour=%2Fanimateurs$/);
    await expect(page.getByRole('button', { name: 'Se connecter' })).toBeVisible();
    await contexteAnonyme.close();
  });
});
