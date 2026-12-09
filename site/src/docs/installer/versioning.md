# Comprendre ce que promet un numéro de version

> **En bref**
>
> - Vous apprenez ce que promet chaque numéro de version avant de monter, et ce qui demande un geste de votre part.
> - Il vous faut les notes de release : l'entrée « ⚠️ Attention » signale ce qui demande un geste.
> - À retenir : seule la ligne courante est corrigée ; aucune version antérieure ne reçoit de correctif, même de sécurité : la réponse est « montez de version ».

Un numéro de version répond à deux questions : « je suis sur quelle version ? » et « le correctif y est-il ? ». Vous apprenez ici ce que chaque numéro promet avant de monter, et ce qui demande un geste de votre part. La procédure de montée est dans [Mettre à jour vers une nouvelle version](mettre-a-jour.md) ; la fabrication d'une release et le patch d'une ancienne ligne, pour qui publie, dans [Publier une version et patcher la précédente](publier-une-version.md). On a démarré à `1.0.0`, à l'ouverture publique : pas de `0.x`, qui dirait « je ne m'engage sur rien » alors que le produit tourne sur un vrai événement.

## Ce qui compte comme « l'API »

La surface publique n'est pas le code Java, c'est ce que vous ou un client manipulez. La changer incompatiblement est une montée MAJOR :

- le format du scénario YAML (clés `festival:` et `festival.dateDebut`, forme des stands et des créneaux) ;
- les variables d'environnement (`BRANDING_*`, `LEGAL_*`, `PLANNING_MCP_*`, `FLYWAY_REPAIR_AT_START`…) : en retirer une, ou changer un défaut d'une façon qui change le comportement ;
- les URL stables, au premier chef les liens d'espace animateur imprimés sur des PDF distribués : les casser invalide du papier en circulation ;
- l'API REST consommée par autre chose que le frontend du produit, serveur MCP compris ;
- une migration Flyway irréversible au sens exploitation (suppression ou renommage de colonne, contrainte qui rejette des données existantes). Le schéma est *forward-only* : revenir à l'image précédente ne suffit pas, il faut restaurer un dump ([sauvegarder et restaurer](sauvegarde-et-restauration.md)).

Une image plus ancienne **refuse de démarrer** sur une base plus récente ; les deux issues sont dans [Une base en avance sur l'image](mettre-a-jour.md#une-base-en-avance-sur-limage).

## Ce que promettent les deux autres numéros

MINOR : fonctionnalité ajoutée, nouvelle variable d'environnement avec un défaut qui préserve le comportement, migration additive (nouvelle table, colonne nullable), nouvelle contrainte du solveur *désactivable*. PATCH : correction de bug, sécurité, dépendances, documentation ; aucune migration destructive, aucune variable retirée.

## Les montées qui demandent un geste de votre part

Une contrainte légale nouvelle ou durcie peut rendre insatisfiable un planning qui passait : techniquement additive, elle est pratiquement une rupture d'exploitation. Verdict : MINOR, avec une entrée « ⚠️ Attention » obligatoire aux notes de release (MAJOR ferait changer de majeure chaque fois que le Code du travail bouge). Son marqueur est le scope réservé `contraintes-legales` (`feat(contraintes-legales): …`), pas le `!`, qui reste le signe d'une rupture MAJOR et ce que `git cliff --bumped-version` lit pour calculer la montée ; les deux mènent à la même section « ⚠️ Attention » (`cliff.toml`).

Les autres ruptures d'exploitation non majeures (un réglage dont l'échelle change, une valeur à convertir à la main, une variable d'environnement ou un dump d'avant la mise à jour) suivent la même règle : MINOR, avec une entrée « ⚠️ Attention », marquée par le scope réservé `attention` (`feat(attention): …`), le corps du commit disant ce que vous devez faire. Lisez donc cette entrée avant chaque montée ; des exemples réels sont dans [les montées qui demandent un geste](mettre-a-jour.md#4-les-montées-qui-demandent-un-geste).

## Combien de temps une ligne est corrigée

Seule la ligne courante est corrigée : aujourd'hui la `6.x`, sur `main`. **Aucune version antérieure ne reçoit de correctif, même de sécurité** : la réponse est « montez de version ». Le projet est tenu par une seule personne, sans engagement de maintenance pour l'instant ; [le mécanisme d'une branche de maintenance](publier-une-version.md#3-patcher-une-version-antérieure) existe, il n'est promis à personne.

## Ce que la release attend pour une majeure

Entre deux tags, `release.yml` lit les sujets des commits : un `!` après le type (`feat(scenario)!: …`) demande une montée MAJOR, un `feat` au moins une MINOR. Le contrôle échoue si le numéro posé est **inférieur** à ce que les sujets demandent (une `4.0.1` sur des commits à `!`, une `3.5.1` qui contiendrait un `feat`). Il ne refuse pas l'inverse, mais c'est le `!` qui range le changement sous « ⚠️ Attention » dans les notes et dans l'écran *Nouveautés*, et qui permet de proposer 4.0.0 : toute PR de rupture porte donc un `!` dans son sujet, et son paragraphe dans le guide de passage de sa majeure ([4.0](passer-a-la-4-0.md), [5.0](passer-a-la-5-0.md), [6.0](passer-a-la-6-0.md), [7.0](passer-a-la-7-0.md)).

## Les préversions (release candidates)

Avant une majeure, une préversion `vX.Y.Z-rc.N` (par exemple `v4.0.0-rc.1`) laisse un exploitant essayer la version sur une copie de ses données. Elle suit les règles d'une release, avec son suffixe :

- `release.yml` la compare au dernier tag **stable** (une `v4.0.0-rc.2` à la `v3.5.0`, pas à la `rc.1`), refuse un numéro inférieur à ce que les sujets demandent, une préversion posée après sa version finale, ou dont le `N` ne dépasse pas celui d'une préversion de même numéro ;
- ses notes listent tout ce qui est entré depuis ce dernier tag stable, et celles de la version finale reprennent la même plage, préversions comprises ;
- son image est publiée sous `:X.Y.Z-rc.N` **et rien d'autre** : ni `:X.Y` ni `:latest`, si bien que qui tire `latest` ou suit une ligne `X.Y` ne reçoit jamais une préversion. Aucune étiquette mobile `:X.Y-rc` : une préversion se tire par son numéro entier ;
- sa release GitHub est marquée *pre-release* par `release.yml`, case cochée ou non : elle n'est jamais la release « Latest », celle que l'interface d'une instance annonce comme mise à jour.

Une préversion ne promet rien de plus qu'un essai : elle peut migrer le schéma, et le schéma ne redescend pas ([sauvegardez avant](sauvegarde-et-restauration.md)).

## Lire la version d'une instance

La version s'affiche dans le pied de page, sur la page *Débogage*, dans la ligne de démarrage et dans `GET /api/config` (champ `version`, public : le code de l'interface la porte déjà) : `X.Y.Z` (ou `X.Y.Z-rc.N`) sur une image de release, le SHA court sur une image de recette, `999-SNAPSHOT` en build local, qui ne ressemble volontairement à aucune version publiée. Le tag git d'où elle vient : [Publier une version](publier-une-version.md#1-la-source-de-vérité--un-tag-git).
