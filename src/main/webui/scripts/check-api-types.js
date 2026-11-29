#!/usr/bin/env node
'use strict';

/*
 * Fails when `models.ts` et le contrat OpenAPI ne décrivent plus les mêmes
 * charges utiles.
 *
 * `models.ts` est écrit à la main et personne ne le confronte au serveur. Six
 * types avaient dérivé sans que rien ne le signale — le serveur envoyait des
 * champs que le front ne déclarait pas (`Animateur.polyvalent`,
 * `PlanningEvenement.parametresLegaux`, `JobView.message`…). Rien ne casse à
 * l'exécution : JSON.parse ignore ce qu'on ne lui demande pas. Le front est
 * simplement aveugle à une partie de ce qu'il reçoit, et le reste devient
 * faux au premier renommage côté serveur.
 *
 * La référence est `docs/schema/openapi.json`, déposé par le build Maven
 * (`quarkus.smallrye-openapi.store-schema-directory`) : c'est l'OpenAPI publié
 * par l'application, donc ce qu'elle sert réellement, et non une description
 * tenue à jour à la main.
 *
 * CE QU'IL NE VÉRIFIE PAS NON PLUS : que `docs/schema/openapi.json` soit à jour.
 * Ce contrôle-là vit dans le job `test` de la CI, seul endroit où le build vient
 * de produire le schéma. Le tenter ici ne marchait pas : le job `frontend` n'a
 * pas de `target/`, donc la comparaison ne se déclenchait jamais — et en local
 * elle se déclenchait à tort, un `target/` survivant aux changements de branche
 * et faisant passer pour périmé un contrat parfaitement à jour.
 *
 * CE QU'IL NE VOIT PAS ENCORE : les énumérations. Les 28 schémas sans
 * `properties` et les 30 `export type` du front sortent des deux inventaires,
 * donc une constante ajoutée côté serveur passe inaperçue. À traiter avec la
 * génération, quand le schéma portera de quoi la produire.
 *
 * LA PRÉSENCE ET LE `null`. Le contrat les porte depuis la 5.0 : toute propriété
 * d'un schéma de réponse est `required` (filtre `PresentUnlessDeclared`), un
 * champ qui peut valoir `null` le dit (`"type": ["string", "null"]`, ou `anyOf`
 * avec `{"type": "null"}`), un champ omis plutôt qu'écrit à `null` porte
 * `x-absent-when-null`. Deux écarts sont donc refusés, sur les schémas qu'une
 * réponse atteint, ceux où le front promet plus que le serveur :
 *   - un champ que le contrat dit nullable et que le front type sans `null` —
 *     le cas qui plante à l'exécution, et celui que `strict` ne peut pas voir ;
 *   - un champ que le serveur omet et que le front ne déclare pas facultatif.
 * Un champ nullable que le front type sans `null` en connaissance de cause est
 * nommé, avec sa raison, dans « nullAssume » de `api-types-mapping.json`.
 *
 * CE QU'IL NE VÉRIFIE PAS, et pourquoi : l'inverse. Un champ que le front
 * déclare `| null` ou facultatif alors que le contrat le dit toujours présent
 * et renseigné n'est pas un écart. Côté requête, c'est légitime : `required`
 * y dit ce que le serveur exige, et un type lu et écrit sous un même schéma
 * (`Animateur`, `Stand`) déclare moins que ce qu'une réponse porte. Côté
 * réponse, c'est de la prudence, et la retirer d'office ôterait une défense là
 * où le contrat ne tient que par les réponses que les tests reçoivent. C'est
 * aussi pourquoi on vérifie ici au lieu de générer : la génération reste
 * possible, le contrat porte maintenant de quoi la produire.
 */
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { byCodeUnit } = require('./code-unit-order');

const RACINE = join(__dirname, '..');
const SCHEMA = join(RACINE, '../../../docs/schema/openapi.json');
const MODELS = join(RACINE, 'src/app/core/models.ts');
const MAPPING = join(__dirname, 'api-types-mapping.json');

const ts = require(join(RACINE, 'node_modules/typescript/lib/typescript.js'));

/** Whether a type node admits `null`: the literal itself, or a union holding it. */
function admitsNull(type) {
  if (!type) {
    return false;
  }
  if (ts.isParenthesizedTypeNode(type)) {
    return admitsNull(type.type);
  }
  if (ts.isUnionTypeNode(type)) {
    return type.types.some(admitsNull);
  }
  return ts.isLiteralTypeNode(type) && type.literal.kind === ts.SyntaxKind.NullKeyword;
}

/**
 * Les interfaces de `models.ts` : pour chacune, ses propriétés, et pour chaque
 * propriété si elle est facultative (`?`) et si son type admet `null`.
 */
function interfacesDuFront() {
  const source = readFileSync(MODELS, 'utf8');
  const fichier = ts.createSourceFile('models.ts', source, ts.ScriptTarget.ES2022, true);
  const interfaces = new Map();
  fichier.forEachChild((noeud) => {
    if (!ts.isInterfaceDeclaration(noeud)) {
      return;
    }
    const proprietes = new Map();
    for (const membre of noeud.members.filter(ts.isPropertySignature)) {
      proprietes.set(membre.name.getText(), {
        facultative: membre.questionToken !== undefined,
        nullable: admitsNull(membre.type),
      });
    }
    interfaces.set(noeud.name.text, proprietes);
  });
  return interfaces;
}

/** `Xxx12` → `Xxx`; `null` when the name does not end with a digit. */
function withoutNumericSuffix(nom) {
  let fin = nom.length;
  while (fin > 0 && nom[fin - 1] >= '0' && nom[fin - 1] <= '9') {
    fin -= 1;
  }
  return fin < nom.length ? nom.slice(0, fin) : null;
}

/** Whether a property schema of the contract lets the key hold `null`. */
function contractAdmitsNull(propriete) {
  const type = propriete.type;
  if (type === 'null' || (Array.isArray(type) && type.includes('null'))) {
    return true;
  }
  return (propriete.anyOf ?? propriete.oneOf ?? []).some(contractAdmitsNull);
}

/** Whether the server leaves the key out instead of writing it `null`. */
function absentWhenNull(propriete) {
  return (
    propriete['x-absent-when-null'] === true ||
    (propriete.allOf ?? []).some((branche) => branche['x-absent-when-null'] === true)
  );
}

/** The component names a schema fragment references, directly. */
function referencedNames(fragment, noms) {
  if (Array.isArray(fragment)) {
    fragment.forEach((element) => referencedNames(element, noms));
  } else if (fragment !== null && typeof fragment === 'object') {
    for (const [cle, valeur] of Object.entries(fragment)) {
      if (cle === '$ref' && typeof valeur === 'string') {
        noms.add(valeur.split('/').pop());
      } else {
        referencedNames(valeur, noms);
      }
    }
  }
}

/**
 * Les schémas qu'une réponse atteint, à travers toutes les imbrications. Le
 * `null` du contrat n'engage le front que là : sur un schéma que seule une
 * requête porte, il dit ce que le serveur tolère, et le front n'a pas à
 * l'envoyer.
 */
function schemasDeReponse(contrat) {
  const schemas = contrat.components?.schemas ?? {};
  const atteints = new Set();
  const file = new Set();
  for (const chemin of Object.values(contrat.paths ?? {})) {
    for (const operation of Object.values(chemin)) {
      referencedNames(operation?.responses ?? {}, file);
    }
  }
  const aVisiter = [...file];
  while (aVisiter.length > 0) {
    const nom = aVisiter.pop();
    if (atteints.has(nom) || !schemas[nom]) {
      continue;
    }
    atteints.add(nom);
    const suivants = new Set();
    referencedNames(schemas[nom], suivants);
    aVisiter.push(...suivants);
  }
  return atteints;
}

/**
 * Les schémas objets du contrat : pour chacun, ses propriétés, et pour chaque
 * propriété si une réponse peut la porter à `null` et si le serveur l'omet
 * faute de valeur.
 */
function schemasDuContrat(chemin) {
  const contrat = JSON.parse(readFileSync(chemin, 'utf8'));
  const reponses = schemasDeReponse(contrat);
  const schemas = new Map();
  for (const [nom, definition] of Object.entries(contrat.components?.schemas ?? {})) {
    if (definition.properties) {
      const proprietes = new Map();
      for (const [cle, propriete] of Object.entries(definition.properties)) {
        proprietes.set(cle, {
          nullable: reponses.has(nom) && contractAdmitsNull(propriete),
          omise: reponses.has(nom) && absentWhenNull(propriete),
        });
      }
      schemas.set(nom, proprietes);
    }
  }
  return schemas;
}

const ecarts = [];
const front = interfacesDuFront();
const contrat = schemasDuContrat(SCHEMA);
const { renommes, horsContrat, nullAssume } = JSON.parse(readFileSync(MAPPING, 'utf8'));
const nullAssumeUtilises = new Set();

// SmallRye nomme les schémas par nom simple : deux types homonymes lui font
// émettre « Xxx » et « Xxx1 », et lequel hérite du nom nu dépend de l'ordre de
// génération. Six paires d'homonymes subsistent dans le dépôt ; le jour où
// l'une est exposée, le contrat se met à bouger tout seul. Rien d'autre ne le
// verrait : `JsonContractTest` indexe sur les noms Java, et la comparaison
// ci-dessous ne réagit que si les deux formes diffèrent — deux records de même
// forme échangeraient le nom nu sans un bruit.
for (const nom of contrat.keys()) {
  const jumeau = withoutNumericSuffix(nom);
  if (jumeau !== null && contrat.has(jumeau)) {
    ecarts.push(
      `${nom} est un nom de collision : le contrat porte déjà « ${jumeau} », et SmallRye a suffixé ` +
        'le second de deux types homonymes. Renommez-en un côté serveur — le suffixe change de ' +
        "propriétaire d'une génération à l'autre.",
    );
  }
}

for (const [nom, proprietesFront] of front) {
  if (Object.hasOwn(horsContrat, nom)) {
    if (contrat.has(nom)) {
      ecarts.push(
        `${nom} est déclaré hors contrat, mais le schéma porte désormais ce nom. ` +
          'Retirez-le de « horsContrat » dans scripts/api-types-mapping.json.',
      );
    }
    continue;
  }

  const nomServeur = renommes[nom] ?? nom;
  if (!contrat.has(nomServeur)) {
    ecarts.push(
      renommes[nom]
        ? `${nom} pointe « ${nomServeur} », qui n'est plus dans le contrat.`
        : `${nom} n'a pas de schéma. Rattachez-le dans « renommes », ou dites pourquoi dans « horsContrat ».`,
    );
    continue;
  }

  const proprietesServeur = contrat.get(nomServeur);
  const clesServeur = [...proprietesServeur.keys()].sort(byCodeUnit);
  const clesFront = [...proprietesFront.keys()].sort(byCodeUnit);
  const manquantes = clesServeur.filter((p) => !proprietesFront.has(p));
  const enTrop = clesFront.filter((p) => !proprietesServeur.has(p));
  const sansNull = clesServeur.filter((p) => {
    if (!proprietesServeur.get(p).nullable || proprietesFront.get(p)?.nullable !== false) {
      return false;
    }
    if (Object.hasOwn(nullAssume, `${nom}.${p}`)) {
      nullAssumeUtilises.add(`${nom}.${p}`);
      return false;
    }
    return true;
  });
  const sansOption = clesServeur.filter(
    (p) => proprietesServeur.get(p).omise && proprietesFront.get(p)?.facultative === false,
  );
  if (manquantes.length + enTrop.length + sansNull.length + sansOption.length > 0) {
    const details = [];
    if (manquantes.length > 0) {
      details.push(`envoyé(s) par le serveur, absent(s) du front : ${manquantes.join(', ')}`);
    }
    if (enTrop.length > 0) {
      details.push(`déclaré(s) par le front, absent(s) du serveur : ${enTrop.join(', ')}`);
    }
    if (sansNull.length > 0) {
      details.push(`null possible côté serveur, typé(s) sans « | null » : ${sansNull.join(', ')}`);
    }
    if (sansOption.length > 0) {
      details.push(
        `omis par le serveur faute de valeur, à déclarer « ? » : ${sansOption.join(', ')}`,
      );
    }
    ecarts.push(`${nom} → ${nomServeur} — ${details.join(' ; ')}`);
  }
}

// Une exception qui ne couvre plus rien se lirait comme une dette encore due.
for (const cle of Object.keys(nullAssume)) {
  if (!nullAssumeUtilises.has(cle)) {
    ecarts.push(
      `${cle} figure dans « nullAssume » mais n'en a plus besoin : le contrat ne le dit plus ` +
        'nullable, ou le front admet désormais null. Retirez-le de scripts/api-types-mapping.json.',
    );
  }
}

// Une entrée de correspondance qui ne sert plus est un piège : elle se lit
// comme une décision alors que le type a disparu.
for (const nom of [...Object.keys(renommes), ...Object.keys(horsContrat)]) {
  if (!front.has(nom)) {
    ecarts.push(
      `${nom} figure dans scripts/api-types-mapping.json mais n'existe plus dans models.ts.`,
    );
  }
}

if (ecarts.length > 0) {
  console.error(
    `check-api-types : ${ecarts.length} écart(s) entre models.ts et le contrat OpenAPI.\n`,
  );
  ecarts.forEach((ecart) => console.error(`  - ${ecart}`));
  console.error(
    '\nLe contrat fait foi (audit #392, question 12). Un champ que le serveur envoie et\n' +
      "que le front ne déclare pas n'échoue nulle part : il est simplement invisible ; un null\n" +
      "qu'il ne prévoit pas échoue à l'exécution, là où le compilateur avait dit oui.\n",
  );
  process.exit(1);
}

const verifies = front.size - Object.keys(horsContrat).length;
console.log(
  `check-api-types : ${verifies} type(s) confrontés au contrat, ` +
    `${Object.keys(horsContrat).length} hors contrat avec leur raison, 0 écart.`,
);
