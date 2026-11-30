#!/usr/bin/env node
'use strict';

/*
 * A lecteur never meets a refusal by clicking (ADR 0135).
 *
 * The server is the authority: `LecteurFilter` answers 403 to every write of
 * a lecteur, and to the raw exports. The screen only reflects it, with one
 * convention: a command the server would refuse is *marked*, and the marked
 * commands are hidden from a lecteur by the global rule of `styles/pages.css`
 * — in the page, in the menus and in the dialogs alike — while the banner of
 * the shell says why.
 *
 * The markers:
 *   - `class="… write-action …"` — the marker proper;
 *   - `matButton="filled"` — the primary action, hidden by the same rule;
 *   - `data-lecteur="ouvert"` — a write a lecteur keeps because another right
 *     opens it through another door (the RH right writes its contacts), only
 *     in the files `OUVERTS` lists with their reason.
 *
 * What the check calls a write: a command (a button, a menu item) whose label
 * starts with one of `VERBES` — the label is the text of the button, else its
 * static `aria-label`, else the last segment of its `i18n-aria-label` id —
 * or whose `(click)` handler downloads raw data through one of `BRUTS`.
 * A word list is a heuristic: a write whose label starts with another verb
 * goes unseen, so a new verb that writes belongs in `VERBES`.
 *
 *   node scripts/check-lecture-seule.js
 */
const { readFileSync, existsSync } = require('node:fs');
const { join, relative } = require('node:path');
const { sourceFiles } = require('./source-files');

const SOURCES = join(__dirname, '..', 'src', 'app');

/** The screens behind another door than the organiser's, which LecteurFilter does not judge. */
const AUTRES_PORTES = [
  'pages/espace-animateur/', // the animateur's own espace, opened by its token
  'pages/login/',
  'pages/mot-de-passe/', // the session's own routes
  'pages/responsable/', // the responsable de stand's prefix
  'pages/rh/', // the RH prefix, see OUVERTS
  'pages/mural/', // the wall display, opened by its token
  'pages/debug/', // the administrator's alone: a lecteur never reaches it
];

/** Files allowed to carry `data-lecteur="ouvert"`, each with its reason. */
const OUVERTS = {
  'pages/rh/conformite-rapport.html':
    'the compliance report is exported through /api/rh, a door LecteurFilter leaves to the RH right (Diagnostic › Conformité)',
};

/**
 * Commands whose label starts with a write verb but write nothing on the server, keyed
 * `<file> « <label> »`, each with its reason. An entry no command matches any more fails the check.
 */
const EXCEPTIONS_ASSUMEES = {
  "pages/accueil/fil-accueil.html « Effacer l'historique »":
    "this browser's notification log, in localStorage",
  'pages/accueil/fil-accueil.html « Marquer comme lu »':
    "this browser's notification log, in localStorage",
  'pages/aide/aide-page.html « Effacer la recherche »': 'empties the search field of the help',
  'pages/historique/connexions-admin.ts « Charger plus »': 'reads the next page of the journal',
  'pages/historique/historique-page.html « Charger plus »': 'reads the next page of the journal',
  'shared/siege-panel/siege-panel.html « Remplacer Pourvoir »':
    'opens the simulation, a GET open to a lecteur; « Affecter » in it is the write, and is marked',
};

/** The first word of a command that writes or computes on the server. */
const VERBES = new Set([
  'accepter',
  'accorder',
  'activer',
  'affecter',
  'ajouter',
  'aligner',
  'appliquer',
  'archiver',
  'arrêter',
  'calculer',
  'charger',
  'coller',
  'confirmer',
  'corriger',
  'créer',
  'débloquer',
  'décliner',
  'défaire',
  'delete',
  'déplacer',
  'désactiver',
  'déverrouiller',
  'dupliquer',
  'edit',
  'effacer',
  'écarter',
  'enregistrer',
  'envoyer',
  'figer',
  'générer',
  'importer',
  'lancer',
  'lever',
  'libérer',
  'marquer',
  'modifier',
  'placer',
  'planifier',
  'poser',
  'prévenir',
  'prolonger',
  'publier',
  'réactiver',
  'recalculer',
  'recommencer',
  'reconnaître',
  'refiger',
  'refuser',
  'régénérer',
  'relancer',
  'remplacer',
  'renvoyer',
  'restaurer',
  'restore',
  'retirer',
  'révoquer',
  'save',
  'supprimer',
  'tester',
  'unlock',
  'valider',
  'verrouiller',
  'vider',
]);

/** The API methods that download raw data, refused to a lecteur (`@NotForLecteur`). */
const BRUTS = [
  'downloadCsvExample',
  'exportDeltaCsv',
  'exportEquity',
  'exportHours',
  'exportIntendance',
  'exportPublicationDiff',
  'exportScenario',
  'exportTrainingPlan',
  'telecharger',
];
const APPEL_BRUT = new RegExp(`\\.(?:${BRUTS.join('|')})\\(`);
/** `realiseApi.exportCsv()` names nothing raw by itself: the receiver says it. */
const APPEL_BRUT_QUALIFIE = /\b(?:api|realise\w*)\.exportCsv\(/;

/** A command: a button or a link drawn as a Material button or menu item, with its content. */
const COMMANDE = /<(button|a)\b((?:"[^"]*"|'[^']*'|[^>"'])*)>([\s\S]*?)<\/\1>/g;
const MATERIAL =
  /\bmat-menu-item\b|\bmatButton\b|\bmatIconButton\b|\bmat-icon-button\b|\bmat-button\b|\bmatFab\b|\bmatMiniFab\b/;

function libelle(attributs, contenu) {
  const texte = contenu
    .replace(/<mat-icon\b[\s\S]*?<\/mat-icon>/g, ' ')
    .replace(/<[^>]+>/g, ' ')
    .replace(/\{\{[\s\S]*?\}\}/g, ' ')
    .replace(/@(?:if|else|for|switch|case|default)\b[^{]*\{|\}/g, ' ')
    .trim();
  if (texte) return texte;
  const aria = /\saria-label="([^"]*)"/.exec(attributs);
  if (aria) return aria[1];
  const id = /\si18n-(?:aria-label|title)="[^"]*@@([^"]+)"/.exec(attributs);
  return id ? id[1].split('.').pop() : '';
}

function ecrit(texte) {
  const mot = texte.split(/[\s…:]+/)[0].toLowerCase();
  // A label read from an i18n id is one word (`supprimerMesure`): its prefix is the verb.
  return (
    VERBES.has(mot) || (!/\s/.test(texte) && [...VERBES].some((verbe) => mot.startsWith(verbe)))
  );
}

/** The body of a component method, prettier-formatted: from its declaration to the closing brace at two spaces. */
function corps(ts, nom) {
  const debut = new RegExp(`\\n  (?:protected |private |public )?(?:async )?${nom}\\(`).exec(ts);
  if (!debut) return '';
  const fin = ts.indexOf('\n  }\n', debut.index);
  return ts.slice(debut.index, fin < 0 ? undefined : fin);
}

function marquee(attributs) {
  return (
    /\sclass="[^"]*\bwrite-action\b/.test(attributs) ||
    /\smatButton="filled"/.test(attributs) ||
    /\sdata-lecteur="ouvert"/.test(attributs)
  );
}

const sansMarqueur = [];
const ouvertsHorsListe = [];
const exceptionsMortes = new Set(Object.keys(EXCEPTIONS_ASSUMEES));
let commandes = 0;
for (const file of sourceFiles(SOURCES, ['.html', '.ts'])) {
  const name = relative(SOURCES, file).replaceAll('\\', '/');
  if (AUTRES_PORTES.some((porte) => name.startsWith(porte)) && !(name in OUVERTS)) continue;
  const source = readFileSync(file, 'utf8');
  const tsVoisin = file.endsWith('.html') ? file.replace(/\.html$/, '.ts') : file;
  const ts = existsSync(tsVoisin) ? readFileSync(tsVoisin, 'utf8') : '';
  for (const match of source.matchAll(COMMANDE)) {
    const [, , attributs, contenu] = match;
    if (!MATERIAL.test(attributs)) continue;
    commandes++;
    const where = `${name}:${source.slice(0, match.index).split('\n').length}`;
    if (/\sdata-lecteur="ouvert"/.test(attributs) && !(name in OUVERTS)) {
      ouvertsHorsListe.push(where);
      continue;
    }
    if (marquee(attributs)) continue;
    const texte = libelle(attributs, contenu);
    const handler = /\(click\)="\s*(\w+)\(/.exec(attributs)?.[1];
    const body = handler ? corps(ts, handler) : '';
    const brut = APPEL_BRUT.test(body) || APPEL_BRUT_QUALIFIE.test(body);
    const cle = `${name} « ${texte.replace(/\s+/g, ' ')} »`;
    if (cle in EXCEPTIONS_ASSUMEES) {
      exceptionsMortes.delete(cle);
      continue;
    }
    if (brut || ecrit(texte)) {
      sansMarqueur.push(
        `${where} « ${texte.replace(/\s+/g, ' ').slice(0, 60)} »${brut ? ' (export brut)' : ''}`,
      );
    }
  }
}

if (ouvertsHorsListe.length > 0 || sansMarqueur.length > 0 || exceptionsMortes.size > 0) {
  if (exceptionsMortes.size > 0) {
    console.error(
      'Exception(s) de EXCEPTIONS_ASSUMEES qui ne correspondent plus à aucune commande :',
    );
    for (const cle of exceptionsMortes) console.error(`  ${cle}`);
  }
  if (sansMarqueur.length > 0) {
    console.error(
      `${sansMarqueur.length} commande(s) qu'un lecteur se verrait refuser par le serveur, sans marqueur.\n` +
        'Ajoutez class="write-action" au bouton (ou matButton="filled" si c\'est l\'action principale) :\n' +
        'la règle de styles/pages.css la masque alors à un lecteur, menus et fenêtres compris (ADR 0135).\n',
    );
    for (const ligne of sansMarqueur) console.error(`  ${ligne}`);
  }
  if (ouvertsHorsListe.length > 0) {
    console.error('\ndata-lecteur="ouvert" hors des fichiers que OUVERTS argumente :');
    for (const ligne of ouvertsHorsListe) console.error(`  ${ligne}`);
  }
  process.exit(1);
}
console.log(
  `Lecture seule : ${commandes} commandes lues, chaque écriture et chaque export brut porte son marqueur.`,
);
