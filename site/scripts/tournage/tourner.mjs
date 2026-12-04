// Tournage des captures et des vidéos de la vitrine (site/README.md, « Le tournage »).
//
// Joue le scénario `vitrine-fete-du-jeu-de-pierrefeuille.yaml` sur une pile déjà
// montée (application, PostgreSQL, Mailpit : voir tourner.sh) et dépose du brut :
//   <OUT>/<langue>/<nom>.png            les neuf écrans, en PNG
//   <OUT>/<langue>/film-<nom>.webm      les trois parcours, tels que Playwright les filme
//   <OUT>/exemples/planning-global.pdf, planning-animateur.pdf, planning-animateur-feuille.pdf   les PDF d'exemple, une fois (ONLY=pdf pour eux seuls)
//   <OUT>/<langue>/film-<nom>.marks     « début fin durée-cible » par ligne : les passages que le montage ramène à cette durée
// tourner.sh encode ensuite le tout (WebP, MP4, vignettes, affiches).
//
// Variables : BASE_URL (http://localhost:8080), MAILPIT_URL (http://localhost:8025),
// ADMIN_PASSWORD, SCENARIO (chemin du YAML), OUT (dossier du brut), LANGS (« fr,en »),
// ONLY (« ecrans », « calcul », « jourj », « espace », « pdf », « docs » : un seul morceau, pour le réglage ;
// « docs » tourne les écrans de la documentation, en français seul : <OUT>/fr/docs-<nom>.png),
// CHROMIUM (exécutable Chromium, si Playwright n'a pas le sien).
import { chromium, request } from 'playwright';
import { mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { randomBytes } from 'node:crypto';

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const MAILPIT = process.env.MAILPIT_URL ?? 'http://localhost:8025';
const MOT_DE_PASSE = process.env.ADMIN_PASSWORD;
if (!MOT_DE_PASSE) throw new Error('ADMIN_PASSWORD manque (tourner.sh le fournit)');
const SCENARIO = process.env.SCENARIO ?? '/repo/src/main/resources/scenarios/vitrine-fete-du-jeu-de-pierrefeuille.yaml';
const OUT = process.env.OUT ?? '/out';
const LANGS = (process.env.LANGS ?? 'fr,en').split(',');
const ONLY = process.env.ONLY;
const JOUR = '2027-08-10';
const HEURE = '15:00';
const BUREAU = { width: 1440, height: 900 };
const TV = { width: 1600, height: 900 };
const FILM = { width: 1280, height: 800 };
const TELEPHONE = { width: 412, height: 800 };

const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/* ----------------------------- préparation ----------------------------- */

/**
 * Remet l'application dans l'état de départ : le scénario importé dans une
 * édition active, seule de son espèce, résolue, publiée, l'horloge arrêtée au
 * 10 août 2027 à 15 h, un lien d'affichage TV. Rejouée avant chaque langue, car
 * les parcours modifient le plan (une absence, une présence confirmée, un calcul).
 */
async function preparer() {
  const api = await request.newContext({ baseURL: BASE });
  const connexion = await api.post('/j_security_check', {
    form: { j_username: 'admin', j_password: MOT_DE_PASSE },
    maxRedirects: 0,
  });
  if (connexion.status() !== 302) throw new Error(`Connexion refusée (${connexion.status()})`);

  const ok = async (reponse, quoi) => {
    if (!reponse.ok()) throw new Error(`${quoi} : ${reponse.status()} ${(await reponse.text()).slice(0, 300)}`);
    return reponse;
  };
  // Une édition de passage porte l'en-tête de l'import ; l'édition du scénario, elle, naît du fichier. Les
  // éditions d'une passe précédente (avec leurs accusés de lecture) disparaissent toutes à la fin.
  const avant = await (await ok(await api.get('/api/editions'), 'Éditions')).json();
  const passage = await (await ok(await api.post('/api/editions', { data: { nom: 'Passage' } }), 'Édition de passage')).json();
  // L'import d'un scénario dans une édition de même nom la réutilise, publications et accusés compris : on la supprime d'abord
  await ok(await api.put(`/api/editions/${passage.id}/active`, { headers: { 'X-Edition-Id': passage.id } }), 'Activation du passage');
  for (const ancienne of avant) {
    await ok(await api.delete(`/api/editions/${ancienne.id}`, { headers: { 'X-Edition-Id': passage.id } }), `Suppression de ${ancienne.id}`);
  }
  const importe = await (
    await ok(
      await api.post('/api/reference-data/import-scenario-fichier', {
        headers: { 'Content-Type': 'text/plain', 'X-Edition-Id': passage.id },
        data: readFileSync(SCENARIO, 'utf8'),
      }),
      'Import du scénario',
    )
  ).json();
  const edition = importe.editionId;
  const h = { 'X-Edition-Id': edition };

  await ok(await api.put(`/api/editions/${edition}/active`, { headers: h }), 'Activation');
  await ok(await api.delete(`/api/editions/${passage.id}`, { headers: h }), 'Suppression du passage');

  // Une horloge déjà arrêtée par une passe précédente gèlerait le passé : les deux premiers jours resteraient vides
  await ok(await api.put('/api/horloge', { headers: h, data: { dateDuJour: '' } }), 'Horloge rendue');
  const job = await (await ok(await api.post('/api/solve/async/reference-data?seconds=40', { headers: h }), 'Calcul')).json();
  for (let essai = 0; essai < 120; essai++) {
    const etat = await (await api.get(`/api/jobs/${job.id}`, { headers: h })).json();
    if (etat.status === 'COMPLETED') break;
    if (['FAILED', 'CANCELLED', 'INTERRUPTED'].includes(etat.status)) throw new Error(`Calcul : ${etat.status} ${etat.error ?? ''}`);
    await pause(2000);
  }
  await ok(await api.post('/api/planning/publication', { headers: h, data: {} }), 'Publication');
  await ok(await api.put('/api/horloge', { headers: h, data: { dateDuJour: JOUR, heureDuJour: HEURE } }), 'Horloge');
  const mural = await (
    await ok(
      await api.post('/api/affichage-mural', { headers: h, data: { libelle: 'Salle de contrôle', fullNames: false, emplacements: [] } }),
      'Lien TV',
    )
  ).json();
  const animateurs = await (await ok(await api.get('/api/animateurs', { headers: h }), 'Animateurs')).json();
  return { api, edition, h, muralToken: mural.token, animateurs };
}

/* ------------------------------- navigateur ------------------------------ */

async function contexte(browser, etat, lang, viewport, options = {}) {
  const ctx = await browser.newContext({
    viewport,
    locale: lang === 'en' ? 'en-GB' : 'fr-FR',
    colorScheme: 'light',
    storageState: await etat.api.storageState(),
    ...options,
  });
  await ctx.addInitScript(
    ([edition, langue]) => {
      localStorage.setItem('planning-equipes.editionId', edition);
      localStorage.setItem('planning-equipes.locale', langue);
      localStorage.setItem('planning-equipes.theme', 'light');
    },
    [etat.edition, lang],
  );
  return ctx;
}

/** Referme le menu latéral, comme sur les captures : le contenu prend la largeur. */
async function fermerLeMenu(page) {
  const bouton = page.locator('mat-toolbar button').first();
  await bouton.click();
  await pause(700);
}

async function ouvrir(page, chemin, { menu = true } = {}) {
  await page.goto(`${BASE}${chemin}`);
  await page.locator('mat-toolbar').first().waitFor();
  await pause(1500);
  if (menu) await fermerLeMenu(page);
  await pause(600);
}

/* --------------------------------- écrans -------------------------------- */

async function ecrans(browser, etat, lang) {
  const dossier = join(OUT, lang);
  mkdirSync(dossier, { recursive: true });
  const ctx = await contexte(browser, etat, lang, BUREAU);
  const page = await ctx.newPage();
  // Une fiche stand : modèle de la semaine et plages datées, un stand qui porte un modèle d'horaires
  const stands = await (await etat.api.get('/api/stands', { headers: etat.h })).json();
  const pages = [
    ['accueil', '/'],
    ['planning', '/journee?vue=jour&mode=tableau'],
    ['rail', '/journee?vue=jour&mode=rail'],
    ['personne', '/journee?vue=personne'],
    ['stand', `/stands/${(stands.find((s) => /ateliers/.test(s.nom)) ?? stands[0]).id}`],
    ['regles', '/regles?onglet=regles'],
    ['diagnostic', '/diagnostic'],
    ['diffuser', '/publication'],
  ];
  for (const [nom, chemin] of pages) {
    await ouvrir(page, chemin);
    await page.screenshot({ path: join(dossier, `${nom}.png`) });
  }
  await ctx.close();

  // L'affichage TV est public : un jeton, aucune session
  const tv = await browser.newContext({ viewport: TV, locale: lang === 'en' ? 'en-GB' : 'fr-FR', colorScheme: 'light' });
  await tv.addInitScript((langue) => localStorage.setItem('planning-equipes.locale', langue), lang);
  const ecran = await tv.newPage();
  await ecran.goto(`${BASE}/mural/${etat.muralToken}`);
  await pause(4000);
  await ecran.screenshot({ path: join(dossier, 'mural.png') });
  await tv.close();
}

/* ------------------------- écrans de la documentation ------------------------- */

/** Les écrans que les guides de /docs montrent et que la vitrine n'a pas : [nom, chemin (ou de quoi le calculer), comportement]. */
const ECRANS_DOCS = [
  ['comptes', '/parametres?onglet=comptes'],
  ['historique-auteur', '/parametres?onglet=historique', async (page) => {
    await page.locator('mat-button-toggle').filter({ hasText: 'Administration' }).locator('button').click();
    await pause(1500);
  }],
  ['conformite', '/diagnostic?onglet=conformite'],
  ['debug', '/debug'],
  ['disponibilites', '/animateurs?onglet=disponibilites'],
  ['echanges', '/echanges'],
  ['consignes', '/regles?onglet=consignes'],
  ['solveur', '/journee?onglet=calculer'],
  ['webhooks', '/parametres?onglet=instance'],
  ['fichiers', '/fichiers'],
  ['aujourdhui', '/aujourdhui'],
  ['editions', '/editions'],
  ['vue-stand', '/journee?vue=stand'],
  ['versions', '/journee?onglet=versions'],
  // Le panneau Siège s'ouvre par l'adresse, sur un poste tenu de l'après-midi du jour figé
  ['siege', async (etat) => {
    const plan = await planEnregistre(etat);
    const poste = plan.postes.find((p) => p.animateur && p.creneau.date === JOUR && p.creneau.heureDebut.startsWith('14:00'));
    return `/journee?vue=jour&mode=tableau&siege=${poste.id}`;
  }],
  ['problemes', '/diagnostic'],
  ['besoin', '/diagnostic?onglet=besoin'],
  ['desistements', '/diagnostic?onglet=risques', async (page) => {
    const taux = page.locator('input[name="taux"]');
    await taux.fill('5');
    await taux.press('Enter');
    await pause(6000);
    await page.getByRole('heading', { name: /Simuler des désistements|Simulate withdrawals/ }).evaluate((titre) => titre.scrollIntoView({ block: 'start' }));
    await pause(500);
  }],
  ['parametres-edition', '/parametres?onglet=edition'],
  ['parametres-legal', '/parametres?onglet=legal'],
  ['calendrier', '/calendrier'],
  ['competences', '/animateurs?onglet=competences'],
  ['documents', '/publication?onglet=documents'],
];

/** Un compte local avec un droit : créé et invité par l'API, mot de passe choisi par le lien lu dans Mailpit, session ouverte. */
async function compteAvecDroit(etat, email, nom, habilitation) {
  const ok = async (reponse, quoi) => {
    if (!reponse.ok()) throw new Error(`${quoi} : ${reponse.status()} ${(await reponse.text()).slice(0, 300)}`);
    return reponse;
  };
  const avant = await nombreDeMails(etat, email);
  const compte = await (await ok(await etat.api.post('/api/comptes', { headers: etat.h, data: { email, nom, invite: true } }), 'Compte')).json();
  await ok(await etat.api.post(`/api/comptes/${compte.id}/habilitations`, { headers: etat.h, data: habilitation }), 'Habilitation');
  const q = encodeURIComponent(`to:"${email}"`);
  let jeton;
  for (let essai = 0; essai < 60 && !jeton; essai++) {
    const recherche = await (await etat.api.get(`${MAILPIT}/api/v1/search?query=${q}`)).json();
    for (const m of (recherche.messages ?? []).slice(0, Math.max(0, recherche.messages_count - avant))) {
      const texte = (await (await etat.api.get(`${MAILPIT}/api/v1/message/${m.ID}`)).json()).Text;
      jeton = /mot-de-passe#([\w-]+)/.exec(texte)?.[1];
      if (jeton) break;
    }
    if (!jeton) await pause(500);
  }
  if (!jeton) throw new Error(`Aucun lien de mot de passe pour ${email}`);
  const motDePasse = `Demo-${randomBytes(9).toString('hex')}-Aa1`;
  const anonyme = await request.newContext({ baseURL: BASE });
  await ok(await anonyme.post('/api/auth/mot-de-passe', { data: { token: jeton, password: motDePasse } }), 'Mot de passe');
  const defi = await (await ok(await anonyme.post('/api/auth/connexion', { data: { email, password: motDePasse } }), 'Connexion')).json();
  const session = await anonyme.post('/api/auth/connexion/j_security_check', { form: { j_username: email, j_password: defi.challenge }, maxRedirects: 0 });
  if (session.status() !== 302) throw new Error(`Session de ${email} refusée (${session.status()})`);
  return anonyme;
}

async function ecransDocs(browser, etat, lang) {
  const dossier = join(OUT, lang);
  mkdirSync(dossier, { recursive: true });
  // Les comptes d'abord : l'écran Comptes les liste. Le responsable tient les deux premiers stands du scénario
  const stands = await (await etat.api.get('/api/stands', { headers: etat.h })).json();
  // Un compte ne se supprime pas : la seconde langue crée les siens
  const suffixe = lang === LANGS[0] ? '' : `.${lang}`;
  const responsable = await compteAvecDroit(etat, `responsable${suffixe}@example.org`, 'Camille Responsable', {
    role: 'RESPONSABLE_STAND', editionId: etat.edition, standIds: stands.slice(0, 2).map((s) => s.id),
  });
  const rh = await compteAvecDroit(etat, `rh${suffixe}@example.org`, 'Dominique RH', { role: 'RH', editionId: etat.edition });

  const ctx = await contexte(browser, etat, lang, BUREAU);
  const page = await ctx.newPage();
  for (const [nom, chemin, avant] of ECRANS_DOCS) {
    // Un compte ne se supprime pas : la seconde langue d'un même tournage listerait ceux de la première.
    // L'écran Comptes d'une langue se tourne donc seul, sur une pile neuve : LANGS=en ONLY=docs
    if (nom === 'comptes' && lang !== LANGS[0]) continue;
    // Un écran qui échoue est dit et sauté : le tournage coûte plus cher que la reprise d'un seul plan
    try {
      await ouvrir(page, typeof chemin === 'function' ? await chemin(etat) : chemin);
      if (avant) await avant(page);
      await page.screenshot({ path: join(dossier, `docs-${nom}.png`) });
    } catch (e) {
      console.error(`ECHEC ${nom} : ${String(e.message).split('\n')[0]}`);
    }
  }
  await ctx.close();

  // L'espace d'une animateur, sur son téléphone : sa journée, une fois le code saisi
  try {
    const tel = await browser.newContext({ viewport: TELEPHONE, locale: lang === 'en' ? 'en-GB' : 'fr-FR', colorScheme: 'light', isMobile: true, hasTouch: true });
    await tel.addInitScript((langue) => localStorage.setItem('planning-equipes.locale', langue), lang);
    const espace = await tel.newPage();
    await entrerDansLEspace(espace, etat);
    await espace.screenshot({ path: join(dossier, 'docs-espace.png') });
    await tel.close();
  } catch (e) {
    console.error(`ECHEC espace : ${String(e.message).split('\n')[0]}`);
  }

  // Ces deux écrans sont hors du menu : ils s'ouvrent avec la session de leur propre compte
  for (const [nom, chemin, api] of [['responsable', '/responsable', responsable], ['rh', '/rh', rh]]) {
    const c = await contexte(browser, { ...etat, api }, lang, BUREAU);
    const p = await c.newPage();
    await p.goto(`${BASE}${chemin}`);
    await pause(4000);
    await p.screenshot({ path: join(dossier, `docs-${nom}.png`) });
    await c.close();
    await api.dispose();
  }
}

/* --------------------------------- films --------------------------------- */

/**
 * Un film : un contexte qui enregistre, un chrono pour dater les passages à
 * accélérer. Playwright écrit un .webm au `close()` du contexte, sous un nom
 * tiré au hasard ; on le renomme.
 */
async function filmer(browser, etat, lang, nom, viewport, scenario) {
  const dossier = join(OUT, lang);
  mkdirSync(dossier, { recursive: true });
  const ctx = await contexte(browser, etat, lang, viewport, { recordVideo: { dir: dossier, size: viewport } });
  const page = await ctx.newPage();
  const debut = Date.now();
  const marques = [];
  const accelerer = async (cible, attente) => {
    const de = (Date.now() - debut) / 1000;
    await attente();
    marques.push(`${de.toFixed(2)} ${((Date.now() - debut) / 1000).toFixed(2)} ${cible}`);
  };
  try {
    await scenario(page, { ctx, accelerer, pause });
  } finally {
    const video = page.video();
    await ctx.close();
    renameSync(await video.path(), join(dossier, `film-${nom}.webm`));
    // Sans passage à accélérer, pas de fichier : tourner.sh n'a rien à lire
    if (marques.length) writeFileSync(join(dossier, `film-${nom}.marks`), `${marques.join('\n')}\n`);
  }
}

/** Le texte d'un bouton ou d'un champ, dans les deux langues de l'interface. */
const L = {
  chercher: /Chercher une personne|Search for a person/,
  absent: /Marquer absent|Mark absent/,
  confirmer: /Confirmer l.absence|Confirm the absence/,
  remplacer: /Remplacer sur le reste du créneau|Replace for the rest of the time ?slot/,
  affecter: /Affecter|Assign/,
  malade: { fr: 'Malade', en: 'Sick' },
  recevoirCode: /Recevoir mon code|Send me my code/,
  ouvrirEspace: /Ouvrir mon espace|Open my space/,
  jaiLu: /J'ai lu mon planning et je serai là|I have read my schedule and I will be there/,
  apercu: /Aperçu|Overview/,
  coequipiers: /Coéquipiers|Teammates/,
  recommencer: /Recommencer de zéro|Start over from scratch/,
  calculerLePlanning: /Calculer le planning|Calculate the schedule/,
  calculerQuestion: /Calculer le planning \?|Calculate the schedule\?/,
  calculer: /^(Calculer|Calculate)$/,
  faisable: /Plan faisable|Feasible plan/,
  voirPlanning: /Voir le planning|View the schedule|Show the schedule/,
};

/** Saisie à vitesse humaine, pour que le film se lise. */
const taper = (champ, texte) => champ.pressSequentially(texte, { delay: 90 });

/**
 * Le plan enregistré, déplié comme le fait l'interface : la route le sert compact, chaque poste
 * y nomme son stand, son créneau et son animateur par leur identifiant.
 */
async function planEnregistre(etat) {
  const compact = await (await etat.api.get('/api/planning/persisted', { headers: etat.h })).json();
  const parId = (liste) => new Map(liste.map((x) => [x.id, x]));
  const [stands, creneaux, animateurs] = [parId(compact.stands), parId(compact.creneaux), parId(compact.animateurs)];
  const postes = compact.postes.map(({ standId, creneauId, animateurId, ...poste }) => ({
    ...poste,
    stand: stands.get(standId) ?? null,
    creneau: creneaux.get(creneauId) ?? null,
    animateur: animateurs.get(animateurId) ?? null,
  }));
  return { ...compact, postes };
}

/** Qui est de service le 10 août de 14 h à 18 h, d'après le plan enregistré : l'absent du parcours. */
async function absentDuParcours(etat) {
  const plan = await planEnregistre(etat);
  const poste = plan.postes.find((p) => p.creneau.date === JOUR && p.creneau.heureDebut.startsWith('14:00') && p.animateur);
  return `${poste.animateur.prenom} ${poste.animateur.nom}`;
}

/** Une animateur avec une adresse et assez de postes à venir pour que son espace soit plein. */
async function animateurDeLEspace(etat) {
  const plan = await planEnregistre(etat);
  const postes = {};
  for (const p of plan.postes) if (p.animateur && p.creneau.date > JOUR) postes[p.animateur.id] = (postes[p.animateur.id] ?? 0) + 1;
  return etat.animateurs.find((a) => a.email && postes[a.id] >= 6);
}

/** Combien de messages Mailpit tient pour cette adresse. */
async function nombreDeMails(etat, email) {
  const q = encodeURIComponent(`to:"${email}"`);
  return (await (await etat.api.get(`${MAILPIT}/api/v1/search?query=${q}`)).json()).messages_count ?? 0;
}

/** Le code d'accès du message arrivé après `avant` : une publication a écrit à la même adresse, et ses codes sont périmés. */
async function codeMailpit(etat, email, avant) {
  const q = encodeURIComponent(`to:"${email}"`);
  for (let essai = 0; essai < 60; essai++) {
    const recherche = await (await etat.api.get(`${MAILPIT}/api/v1/search?query=${q}`)).json();
    const nouveaux = (recherche.messages ?? []).slice(0, Math.max(0, recherche.messages_count - avant));
    for (const m of nouveaux) {
      const texte = (await (await etat.api.get(`${MAILPIT}/api/v1/message/${m.ID}`)).json()).Text;
      const code = /\b(\d{6})\b/.exec(texte)?.[1];
      if (code) return code;
    }
    await pause(500);
  }
  throw new Error(`Aucun code dans Mailpit pour ${email}`);
}

/** Un calcul de zéro : Planning › Calculer, la case « Recommencer de zéro », les deux confirmations, l'attente (accélérée), le résultat, le planning. */
async function filmCalcul(page, { accelerer, lang, etat }) {
  await ouvrir(page, '/journee?onglet=calculer');
  await pause(3500);
  await page.getByRole('button', { name: L.calculerLePlanning }).click();
  await pause(1800);
  const question = page.getByRole('dialog', { name: L.calculerQuestion });
  await question.getByRole('checkbox', { name: L.recommencer }).check();
  await pause(1200);
  await question.getByRole('button', { name: L.calculer }).click();
  await pause(1800);
  await page.getByRole('dialog', { name: L.recommencer }).getByRole('button', { name: L.recommencer }).click();
  await page.getByText(L.faisable).first().waitFor({ timeout: 120000 });
  await pause(3000);
  // Le reste du calcul se passe sans rien à montrer : sa durée varie, le montage la ramène à 8 s
  await accelerer(8, async () => {
    for (let essai = 0; essai < 240; essai++) {
      const actif = await etat.api.get('/api/jobs/active', { headers: etat.h });
      if (!actif.ok() || (await actif.text()).trim() === '' || actif.status() === 204) break;
      await pause(1000);
    }
  });
  await pause(3500);
  await ouvrir(page, '/journee');
  await pause(3500);
}

/** Une absence le jour J : recherche, absence, place vide, remplaçant, prévenir. */
async function filmJourJ(page, { lang, etat }) {
  const absent = await absentDuParcours(etat);
  await ouvrir(page, '/aujourdhui');
  await pause(2200);
  const recherche = page.getByLabel(L.chercher).first();
  await recherche.click();
  await taper(recherche, absent);
  await pause(1800);
  await page.getByRole('button', { name: L.absent }).first().click();
  await pause(1200);
  await taper(page.locator('input[name="raison"]'), L.malade[lang]);
  await pause(1200);
  await page.getByRole('button', { name: L.confirmer }).click();
  await pause(3200);
  await page.getByRole('button', { name: L.remplacer }).click();
  await pause(2500);
  await page.getByRole('button', { name: L.affecter }).first().click();
  await pause(4500);
}

/** L'espace d'une animateur, ouvert comme elle le fait : son lien, puis le code reçu par e-mail. */
async function entrerDansLEspace(page, etat) {
  const animateur = await animateurDeLEspace(etat);
  await page.goto(`${BASE}/animateur/${animateur.accessToken}`);
  await pause(2000);
  const avant = await nombreDeMails(etat, animateur.email);
  await page.getByRole('button', { name: L.recevoirCode }).click();
  const code = await codeMailpit(etat, animateur.email, avant);
  const champ = page.locator('input:visible').first();
  await champ.click();
  await pause(800);
  await taper(champ, code);
  await pause(900);
  await page.getByRole('button', { name: L.ouvrirEspace }).click();
  await pause(3000);
}

/** Le téléphone d'une animateur : le code reçu par e-mail, son planning, ses coéquipiers, ses échanges. */
async function filmEspace(page, { etat }) {
  await entrerDansLEspace(page, etat);
  await page.getByRole('button', { name: L.jaiLu }).click();
  await pause(2500);
  await page.locator('mat-button-toggle').filter({ hasText: L.apercu }).locator('button').click();
  await pause(3000);
  await page.locator('mat-button-toggle').filter({ hasText: L.coequipiers }).locator('button').click();
  await pause(3000);
  await page.locator('a[href$="/echanges"]:visible').first().click();
  await pause(4000);
}

/* ---------------------------------- PDF ---------------------------------- */

/** Une animateur mineure du scénario fictif, avec le plus de postes : sa feuille montre les règles des mineurs. */
async function animatriceDesPdf(etat, plan) {
  const postes = {};
  for (const p of plan.postes) if (p.animateur) postes[p.animateur.id] = (postes[p.animateur.id] ?? 0) + 1;
  const mineure = (a) => a.dateNaissance > '2009-08-10'; // moins de 18 ans au 10 août 2027
  return etat.animateurs.filter((a) => postes[a.id] && mineure(a)).sort((a, b) => postes[b.id] - postes[a.id])[0];
}

/** Les PDF que produit l'application, pour la vitrine : le planning global et la feuille d'une personne (livret et feuille). */
async function pdf(etat) {
  const dossier = join(OUT, 'exemples');
  mkdirSync(dossier, { recursive: true });
  const telecharger = async (reponse, nom) => {
    if (!reponse.ok()) throw new Error(`${nom} : ${reponse.status()} ${(await reponse.text()).slice(0, 300)}`);
    writeFileSync(join(dossier, nom), await reponse.body());
  };
  await telecharger(await etat.api.get('/api/planning/export/pdf/global', { headers: etat.h }), 'planning-global.pdf');
  // Le plan enregistré est le corps de la requête, comme le fait l'interface
  const plan = await planEnregistre(etat);
  const animatrice = await animatriceDesPdf(etat, plan);
  const individuel = (format) => {
    const query = format ? `?format=${format}` : '';
    return `/api/planning/export/pdf/animateur/${animatrice.id}${query}`;
  };
  await telecharger(await etat.api.post(individuel(), { headers: etat.h, data: plan }), 'planning-animateur.pdf');
  await telecharger(await etat.api.post(individuel('feuille'), { headers: etat.h, data: plan }), 'planning-animateur-feuille.pdf');
}

/* ---------------------------------- main --------------------------------- */

async function main() {
  // Les PDF n'ont pas besoin de navigateur
  const browser =
    ONLY === 'pdf' || ONLY === 'docs'
      ? null
      : await chromium.launch({
          ...(process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {}),
        });
  try {
    if (!ONLY || ONLY === 'pdf') {
      const etat = await preparer();
      await pdf(etat);
      await etat.api.dispose();
    }
    for (const lang of ONLY === 'docs' ? LANGS : []) {
      // Les champs de date et d'heure suivent la langue du navigateur, pas celle du contexte : un navigateur par langue
      const [langue, region] = lang === 'en' ? ['en-GB', 'en_GB'] : ['fr-FR', 'fr_FR'];
      const navigateur = await chromium.launch({
        ...(process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {}),
        args: [`--lang=${langue}`],
        env: { ...process.env, LANGUAGE: region, LANG: `${region}.UTF-8` },
      });
      const etat = await preparer();
      await ecransDocs(navigateur, etat, lang);
      await etat.api.dispose();
      await navigateur.close();
    }
    for (const lang of LANGS) {
      if (ONLY === 'pdf' || ONLY === 'docs') break;
      console.log(`== ${lang}`);
      // Chaque morceau repart d'un état neuf : une absence, une présence confirmée ou un calcul
      // ne doivent pas se voir dans le film suivant
      const morceaux = {
        ecrans: (etat) => ecrans(browser, etat, lang),
        calcul: (etat) => filmer(browser, etat, lang, 'calcul', FILM, (page, outils) => filmCalcul(page, { ...outils, lang, etat })),
        jourj: (etat) => filmer(browser, etat, lang, 'jourj', FILM, (page, outils) => filmJourJ(page, { ...outils, lang, etat })),
        espace: (etat) => filmer(browser, etat, lang, 'espace', TELEPHONE, (page, outils) => filmEspace(page, { ...outils, lang, etat })),
      };
      for (const [nom, jouer] of Object.entries(morceaux)) {
        if (ONLY && ONLY !== nom) continue;
        const etat = await preparer();
        await jouer(etat);
        await etat.api.dispose();
      }
    }
  } finally {
    await browser?.close();
  }
}

await main();
