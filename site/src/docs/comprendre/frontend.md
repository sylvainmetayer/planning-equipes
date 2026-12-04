# Le frontend Angular

> **En bref**
>
> - Comment l'interface Angular est construite, servie par le même Quarkus et amorcée par `main.ts`, quelles règles de structure ses écrans suivent et quels pièges coûtent cher : le poll qui double le flux d'événements, le clavier, le thème, Leaflet.
> - À lire avant d'ajouter un écran, un raccourci ou une couleur : une question un écran, un seul écouteur clavier global, toutes les couleurs dans `styles/tokens.css`.
> - Piège : après un redéploiement, un chunk disparu répond `200` avec l'`index.html` courant et non `404`, cherchez *failed to fetch dynamically imported module* dans la console.

L'interface est une application Angular servie par le même Quarkus que l'API. Vous saurez comment elle est construite et amorcée, quelles règles de structure les écrans suivent, et quelques pièges qui coûtent cher quand on les redécouvre : le poll qui double le flux d'événements, le clavier, le thème, Leaflet.

## Un seul déploiement

L'extension Quinoa lance `npm ci && npm run build` pendant `mvn package` et copie le bundle dans les ressources statiques ([`application.properties`](repo:src/main/resources/application.properties), `quarkus.quinoa.*`). En production il n'y a pas de serveur Node. En `quarkus:dev`, Quinoa démarre `ng serve` et proxifie le port 4200 pour le rechargement à chaud.

Règle de structure : une question, un écran, ses variantes en onglets (`?onglet=`) ou en vues (`?vue=`) dans l'URL, chargés à la demande. On n'ajoute pas une section à une page existante. Le menu ([`shell/nav-groups.ts`](repo:src/main/webui/src/app/shell/nav-groups.ts)) est le même pour tout le monde et tient en neuf entrées dans l'ordre du cycle d'une édition, un nouvel écran devenant une page ou un onglet de l'une d'elles ; une route peut être servie sans entrée de menu (Comparer deux versions, Aide), la palette Ctrl+K la trouve. Les services de `core/` portent l'état partagé et les appels HTTP ; les composants ne font pas de `fetch`.

L'état circule dans un seul sens : l'onglet Calculer de la page Planning pousse le planning résolu, les calendriers le relisent en lecture seule et ne lancent jamais de résolution.

## Redéployer sans casser les navigateurs ouverts

Chaque page du frontend est chargée à la demande, sous un nom qui change avec son contenu (`chunk-*.js`) : un redéploiement remplace tout le lot. Un navigateur qui garde l'ancien shell en cache demanderait alors des fichiers qui n'existent plus, et chaque lien du menu échouerait en silence, sur mobile comme sur bureau.

Deux mécanismes évitent d'avoir à demander aux utilisateurs de « vider leur cache » :

- le serveur sert en `Cache-Control: no-cache` tout ce qui porte un nom stable : `index.html`, les catalogues `/i18n/*.json`, mais aussi le favicon, le `robots.txt`, les logos et les polices, que le build Angular recopie tels quels depuis `public/`. *Revalider avant réutilisation* : une requête conditionnelle répondue `304` tant que rien n'a changé. Les fichiers hashés, eux, restent cachés longtemps sans risque (`SpaCacheControlFilter`) ;
- si un shell périmé tourne malgré tout (onglet resté ouvert pendant le redéploiement), le premier clic dont le chunk a disparu déclenche **un rechargement complet vers la page demandée** au lieu d'échouer en silence (`core/stale-chunk-reload.ts` côté frontend).

Aucun réglage : redéployer suffit, les navigateurs se remettent d'aplomb à la visite suivante ou au premier clic.

Pour diagnostiquer, retenez ce détail. Le routage SPA étant actif (`quarkus.quinoa.enable-spa-routing`), un chunk disparu ne donne pas un `404` mais un `200` avec l'`index.html` courant. C'est le mauvais type MIME qui fait échouer l'import dynamique. Dans la console du navigateur, cherchez *failed to fetch dynamically imported module* (ou son équivalent Firefox et WebKit), pas un code d'erreur HTTP.

## Trois lectures avant `bootstrapApplication()`

[`main.ts`](repo:src/main/webui/src/main.ts) charge en parallèle le catalogue de traductions anglaises (seulement quand l'anglais est le choix retenu), `/api/config` et `/api/branding`, avant d'amorcer l'application. Le titre de l'onglet et le logo décident de la première image : aucun écran ne doit attendre un aller-retour pour savoir comment il s'appelle. Si le catalogue anglais ne se charge pas, l'application retombe sur le français plutôt que de rester blanche.

**Traduction à l'exécution.** Le français s'écrit en dur dans les modèles, `loadTranslations()` charge `messages.en.json`. Il n'y a qu'un build, sans bundle par langue, donc aucune configuration Quinoa supplémentaire. Les règles d'écriture (les deux moitiés d'une chaîne, `$localize` jamais au niveau d'un module) sont dans [les conventions du dépôt](conventions-du-depot.md).

**Marque.** Un `logoUrl` vide veut dire « n'affiche rien », jamais « affiche le logo par défaut » : une instance sert un client, et aucun n'hérite de la marque d'un autre. Une limite à connaître : `mat.theme()` compile toute la palette tonale dans le bundle, et la couleur d'accent configurable (clé `accent` de `BRANDING_COLORS`) n'alimente que `--app-accent`. Recolorer les composants Material demande une recompilation, pas une variable d'environnement.

## Thème clair ou sombre

**Toutes les couleurs sont dans un seul fichier**, [`styles/tokens.css`](repo:src/main/webui/src/styles/tokens.css) : chacune y est une paire `light-dark(clair, sombre)`, et `material-theme.scss` y ramène chaque couleur système `--mat-sys-*`. L'habillage garde le bleu azur et la disposition d'origine : la page est une feuille blanche aux coins arrondis posée sur le fond très légèrement bleuté de la coquille, sous le bandeau bleu ; la police est Inter, auto-hébergée sous licence SIL OFL ; les titres sont en graisse 600, les boutons en pilule et les cartes aux coins arrondis. `npm run colour-tokens-check` refuse une couleur écrite dans une autre feuille de style et mesure à 4,5:1 au moins, dans les deux schémas, les paires texte/fond que le fichier déclare.

`mat.theme()` compile les deux palettes d'un coup : chaque couleur `--mat-sys-*` est une paire `light-dark(clair, sombre)`, et la propriété CSS `color-scheme` de l'élément racine décide laquelle est peinte. Il n'y a ni second thème ni feuille parallèle, rien à recompiler. L'application écrit `light dark` (« suivre la machine », le défaut), `light` ou `dark` sur `<html>`, et retient la préférence dans `localStorage` avec les autres préférences d'interface. `main.ts` la pose avant tout appel réseau, pour ne pas peindre une image dans le mauvais thème.

Deux couleurs échappent à `mat.theme()` et portent leurs propres paires `light-dark()` :

- la palette catégorielle des typologies, lue par `styles/typologie-colors.css` dans le fichier de jetons : huit teintes qu'aucun `--mat-sys-*` ne fournit ;
- `--app-accent`, quand la clé `accent` de `BRANDING_COLORS` la renseigne (sinon elle vaut `--mat-sys-primary`, déjà une paire). Elle sert de couleur de texte sur `--mat-sys-surface` et d'anneau de focus ; [`core/branding.ts`](repo:src/main/webui/src/app/core/branding.ts) la pose donc en paire, chaque moitié bornée en OKLCH à teinte constante : clarté plafonnée en clair, bornée par le bas en sombre (avec un plafond de chroma).

Trois surfaces restent volontairement hors du thème :

- la barre d'outils de marque (administration, espace animateur) garde sa couleur d'enseigne : une identité qui change selon l'heure n'en est plus une. Par défaut, c'est le bandeau `#007eb2` sous un texte blanc (4,54:1), les jetons `--color-band` / `--color-band-ink`, identiques dans les deux schémas. Elle porte du texte, donc la paire `--app-toolbar-foreground` / `--app-toolbar-background` qu'un déploiement substitue (`styles/branding.css`) se mesure comme toute couleur écrite par le dépôt ;
- les cartes affichent des tuiles OpenStreetMap, du contenu et non du chrome ; les assombrir demanderait un autre fournisseur de tuiles.
- les PDF sont composés côté serveur pour être imprimés : ils suivent la marque, jamais le thème du navigateur.

Le bouton de bascule ne vit que dans la barre d'administration. La page de connexion et l'espace animateur suivent la préférence enregistrée par ce navigateur, à défaut celle du système.

## Le poll n'est pas un vestige

L'état « un solveur tourne » n'est jamais stocké dans le navigateur : il est lu sur le serveur, si bien qu'une résolution lancée depuis une autre fenêtre verrouille aussi les boutons ici.

Il est lu de deux façons, à dessein. Le flux SSE `/api/jobs/stream` donne la latence : une résolution lancée ailleurs verrouille en une seconde au lieu de trente. La boucle de polling en dessous est le filet, car SSE échoue en silence et l'interface resterait figée sur un état périmé sans rien signaler, ce qui est pire qu'un poll, lequel se répare au tick suivant.

Les deux moitiés sont deux fichiers. [`core/solver-stream.ts`](repo:src/main/webui/src/app/core/solver-stream.ts) tient la connexion `EventSource`, son chien de garde et son backoff, sans aucun état métier. [`core/solver-job.service.ts`](repo:src/main/webui/src/app/core/solver-job.service.ts) tient le poll et l'état des jobs, et fait passer ce que le flux pousse par le même corps qu'un tick de poll : c'est ce qui rend le repli honnête.

## Un seul écouteur clavier global

[`core/keyboard-shortcuts.service.ts`](repo:src/main/webui/src/app/core/keyboard-shortcuts.service.ts) porte l'unique `keydown` posé sur le document pour les raccourcis (Ctrl+K, `g` puis une lettre, `/`, `?`, Ctrl+Entrée). Il est armé et désarmé avec le shell d'administration : `/login` et l'espace animateur n'ont ni palette ni ces destinations. N'en ajoutez pas un second : deux écouteurs globaux se disputent la même frappe sans que rien le signale. La seule exception volontaire est le code Konami du shell, une séquence avec son propre état.

Les flèches des calendriers, de la grille du Planning et des tables de données ne sont pas des écouteurs globaux : elles sont posées sur l'élément du composant, ne consomment que les touches qu'elles utilisent et laissent le reste remonter jusqu'à l'écouteur global, qui s'arrête sur un événement déjà consommé. C'est ainsi qu'on ajoute un comportement clavier. Échap n'est écrit nulle part : aucun dialogue n'utilise `disableClose`, `MatDialog` ferme déjà le dialogue du dessus et rend le focus.

La table des `g`+lettre et les libellés de la palette vivent dans `core/keyboard-shortcuts.ts`, et les destinations sont dérivées de `app.routes.ts` : une page ajoutée demain est atteignable au clavier sans qu'on ait pensé à l'y inscrire.

### Les tables de données

Le `tabindex` mobile des cinq tables de référence, et des tables des ajustements manuels et des verrouillages (une seule ligne atteignable par Tab, flèches, Début/Fin, Entrée pour ouvrir, Espace pour cocher), est mutualisé dans [`core/table-navigation.ts`](repo:src/main/webui/src/app/core/table-navigation.ts), à côté de `core/table-selection.ts` qu'il pilote.

- On entre dans le tableau par le filtre. La ligne qui porte `tabindex="0"` se trouve derrière la case « tout sélectionner » et derrière un arrêt par en-tête triable : le nombre de Tab à taper changerait chaque fois qu'une colonne devient triable, et un geste qu'il faut deviner n'existe pas. Le geste documenté est donc : « / » saisit le filtre de la page, Flèche bas y entre. La page des créneaux, sans filtre rapide, garde la seule entrée par Tab.
- Entrée et Espace ne sont consommés que si quelque chose s'ouvre ou se coche. Une table sans sélection rend l'Espace à la page ; les créneaux refusent d'ouvrir pendant qu'une résolution verrouille l'édition, et la touche poursuit sa route, le bandeau de verrouillage disant déjà pourquoi.

La grille à deux axes du Planning (par stand, par personne) garde sa navigation propre : sa géométrie n'est pas celle d'une liste.

## Leaflet reste hors du bundle initial

Deux endroits affichent une carte : l'onglet « Lieux » de `/stands` (tous les lieux, un marqueur déplacé à la souris qui enregistre sa position, la saisie d'un point dans le formulaire d'un lieu) et la vue « Carte » de `/journee`. Le premier est dans un bloc `@defer`, le formulaire d'un lieu est chargé par un `import()` quand un stand propose « Nouveau lieu… », la seconde dans un `@defer` de la page. Leaflet pèse à lui seul un morceau de 150 ko : rien de chargé au démarrage ne doit l'importer, sinon ce poids passe dans le bundle de tout le monde, page de connexion comprise.

## Le seul endroit où le frontend réimplémente du domaine

`app/core/horaire-stand.ts` résout les règles d'horaire d'un stand en fenêtres jour par jour, pour prévisualiser une règle sans aller-retour. Le serveur ne stocke plus de règle depuis la 4.0 ([décision 0104](repo:docs/decisions/0104-les-horaires-d-un-stand-sont-une-liste-de-plages-datees.md)) : les règles que cet éditeur enregistre (le modèle récurrent de la fiche stand) sont gardées comme modèle et converties en plages par le serveur, sur les jours de l'événement ; la liste de plages de la même fiche écrit les plages saisies à la main par leurs routes. Son pendant Java est `HorairesRecurrents`, pour la migration et les anciens fichiers ([horaires et fenêtres des stands](horaires-et-fenetres-des-stands.md)).

## CSS

[`src/styles.css`](repo:src/main/webui/src/styles.css) n'est qu'un agrégateur d'`@import`, avec un fichier partiel par écran sous `src/styles/`. `branding.css` est importé en premier : tous les autres lisent `--app-accent`.
