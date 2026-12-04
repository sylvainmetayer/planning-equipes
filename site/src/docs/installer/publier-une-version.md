# Publier une version et patcher la précédente

> **En bref**
>
> - Vous fabriquez une release par un formulaire GitHub, sans commande, et vous corrigez une ligne antérieure le jour où un exploitant ne peut pas monter de version.
> - Il vous faut des messages de commit conventionnels (`feat:`, `fix:`…), dont sont générées les notes de la release, et un numéro `vX.Y.Z` à choisir.
> - À retenir : la version est le tag git `vX.Y.Z`, et tout le reste en dérive ; le `pom.xml` ne porte aucun numéro en dur.

Vous fabriquez une release (un formulaire GitHub, aucune commande) et, le jour où un exploitant réel ne peut pas monter de version, vous corrigez une ligne antérieure sans rien perdre. `main` reste la seule branche de développement, une PR par sujet, pas de `develop`. Ce guide s'adresse à qui publie l'image ; pour déployer une version, voir [Mettre à jour vers une nouvelle version](mettre-a-jour.md), et pour ce que promet un numéro, [les numéros de version](versioning.md).

## 1. La source de vérité : un tag git

La version d'un déploiement est le **tag git** `vX.Y.Z` posé sur `main`, créé et poussé par le formulaire de release de GitHub (§ 2). Annoté ou léger, c'est sans conséquence : `git describe --tags --exact-match`, la seule lecture qui compte, les traite identiquement. Tout le reste **dérive** du tag :

| Où | Comment |
| --- | --- |
| Frontend (`APP_VERSION`, pied de page des deux coquilles, page *Débogage*) | `generate-version.js` : le tag exact (`v1.2.0`), sinon le SHA court. Le lien mène à la release GitHub pour un tag, au commit pour un SHA (`core/version-link.ts`) |
| Écran *Nouveautés* (`/nouveautes`) | `generate-news.js` : l'historique git lu au build, découpé par tag `vX.Y.Z` ou `vX.Y.Z-rc.N` (une préversion s'affiche comme telle) ; ce qui suit le dernier tag est sous « À venir » |
| Backend (`quarkus.application.version`) | Le `Dockerfile` passe `-Drevision=1.2.0` dérivé du même `git describe`, le `v` retiré ; hors release, le SHA court ; en build local, `999-SNAPSHOT` |
| Sentry, **côté frontend seulement** | `release: APP_VERSION` : les erreurs du navigateur se regroupent par version. Les événements du backend ne portent pas encore de `release` |
| Image Docker | `docker-ghcr.yml` publie `ghcr.io/…:1.2.0` et `ghcr.io/…:1.2` sur le push du tag |
| Release GitHub | Une par tag, corps écrit par `release.yml` (§ 2) |

Le `pom.xml` ne porte **aucun numéro en dur** (`${revision}`), et un workflow de release échoue avant de construire si le tag n'est pas visible du build.

## 2. Fabriquer une release

Une release, c'est **un formulaire** : *Releases* → *Draft a new release* sur GitHub. Choisissez le numéro `vX.Y.Z` ([ce que chaque numéro promet](versioning.md)), visez `main`, publiez. Le corps peut rester vide. Pour une **préversion**, nommez le tag `vX.Y.Z-rc.N` (`N` à partir de 1, sans zéro de tête) et cochez *Set as a pre-release* (`release.yml` le fait pour vous en cas d'oubli) : l'image n'est publiée que sous `X.Y.Z-rc.N` (ni `X.Y` ni `:latest`) et les notes couvrent la plage depuis le dernier tag stable. Un autre suffixe (`-beta`, `-alpha`) est refusé par les deux workflows.

![Fabrication d'une release et patch d'une version antérieure](repo:docs/diagrammes/release.svg)

<sub>Source : [`diagrammes/release.puml`](repo:docs/diagrammes/release.puml).</sub>

| Ce qui part | Sur quoi | Ce qu'il fait |
| --- | --- | --- |
| `docker-ghcr.yml` | le push du tag | build `linux/amd64` poussé sous `sha-…` seulement, smoke test de l'image publiée, SBOM, signature cosign, puis tags `1.2.0` et `1.2`, et `:latest` si le tag est le plus récent ; pour une préversion, `1.2.0-rc.1` seulement |
| `release.yml` | la publication de la release | écrit le corps de la release : la section rendue par `git cliff --current` |

Les deux sont indépendants et ne posent ni ne déplacent aucun tag : le numéro reste une décision humaine. Le smoke test démarre l'image publiée, par son digest, contre un PostgreSQL 19 et un Mailpit, avec l'environnement minimal de production, et vérifie la disponibilité, la version exposée, l'uid 1000, la présence d'un `pg_dump` de la même majeure que le `postgres:` de `docker-compose.prod.yml` et un `/backup` inscriptible ; en échec, les journaux du conteneur sont affichés. Ce n'est qu'ensuite que l'image est signée et que les tags lisibles sont posés, par digest, sans reconstruction : une image qui ne démarre pas reste sous `sha-…` pour diagnostic, jamais `1.2.0`, `:main` ni `:latest`. Si ce contrôle échoue sur un tag de release, supprimez la release et son tag, corrigez, recommencez au même numéro.

Ce que vous écrivez dans le corps à la création (le résumé que portait un tag annoté) est conservé : `release.yml` le laisse en tête et n'écrit la section générée qu'après un trait de séparation et le marqueur `<!-- git-cliff -->`. Tout ce qui suit ce marqueur est réécrit à chaque exécution ; relancer le workflow à la main (*Actions* → *Notes de release* → *Run workflow*, avec le tag) est sans risque et rattrape une release plus ancienne.

Deux contrôles tournent ensuite et échouent **après** avoir écrit les notes (la release est déjà publiée, un job rouge est le seul canal qui prévienne) : un numéro qui ment (un `!` fusionné sous une montée PATCH, un `feat` sous un PATCH), ou un tag qui n'est ni sur `main` ni sur une branche `release/X.Y` (§ 3). Une préversion se compare à la dernière version finale ; le contrôle refuse une préversion d'une version déjà publiée ou dont le `N` ne dépasse pas celui d'une préversion de même numéro. Dans tous les cas, supprimez la release et son tag, recommencez au bon numéro. Relancer le workflow à la main rejoue ces contrôles avec les scripts de `main`, pas ceux du tag.

### `:latest` ne bouge jamais implicitement

`docker/metadata-action` en défaut déplacerait `:latest` à **chaque** push de tag : un correctif `1.2.4` publié après la `1.3.0` ramènerait `:latest` sur l'ancienne ligne. Le workflow force `latest=false`, et une étape séparée ne pose `:latest` que si le tag poussé est le plus grand `vX.Y.Z` du dépôt ; elle est sautée pour une préversion.

### Les notes sont générées, pas écrites

Il n'y a pas de `CHANGELOG.md` : `cliff.toml` transforme les messages conventionnels (`feat:`, `fix:`…, la convention est dans [`AGENTS.md`](repo:AGENTS.md)) en sections datées, qui forment le **corps des releases** et rien d'autre. Un fichier régénéré au moment du tag aurait son commit *après* le tag, et l'arbre taggué ne contiendrait jamais sa propre entrée ; la page de release est datée du tag qu'elle documente. On ne retouche donc pas la section générée : une entrée mal libellée se corrige en reformulant le commit *avant* fusion. Les mêmes sujets alimentent l'écran **Nouveautés** (mêmes filtres et intertitres que `cliff.toml`, mais seulement les points marquants), si bien qu'un sujet mal libellé se lit deux fois.

## 3. Patcher une version antérieure

Les branches de maintenance se créent à la demande, jamais à l'avance : tant que tous les déploiements sont sur la dernière version, il n'y en a aucune. Procédure, le jour où un exploitant réel ne peut pas monter (exemple : faille à corriger, une prod en `1.2.0`, `main` déjà en `1.3.x`) :

```bash
# 1. Le correctif va d'abord sur main. Toujours. Sans exception.
#    Un correctif qui n'existe que sur une branche de maintenance est une
#    régression programmée pour la version suivante.
git switch main && … && git commit     # PR normale, CI verte, fusion

# 2. La branche de maintenance, créée depuis le TAG, pas depuis main
git switch -c release/1.2 v1.2.0

# 3. Rapatrier le correctif déjà fusionné sur main
git cherry-pick -x <sha>               # -x note l'origine dans le message

# 4. Publier la branche ; le tag, lui, naît de la release (§ 2) : viser
#    `release/1.2` dans le formulaire, pas `main`
git push origin release/1.2
```

`release.yml` remonte au tag précédent de **cette ligne-là** pour composer les notes et vérifier la montée : sur `release/1.2`, un `v1.2.1` se lit après `v1.2.0`, jamais après le `v1.3.0` de `main`. Les règles qui rendent ça sûr :

- `main` d'abord, toujours, et rien sur une branche de maintenance qui ne soit déjà sur `main` ;
- `cherry-pick -x`, pour que le commit dise de quel commit de `main` il vient. Si le correctif ne s'applique pas tel quel, écrivez une adaptation et relisez-la comme du code neuf ;
- aucune migration Flyway dans un patch, sauf strictement additive : le schéma est *forward-only*, une base déjà en `1.3.0` ne redescendra pas. Un patch qui touche au schéma est une montée de version ;
- `release/1.2` ne fusionne jamais dans `main` ;
- `:latest` ne bouge pas : `v1.2.1` n'est pas le tag le plus récent du dépôt.

Le nom de la branche est `release/X.Y`, exactement : `release.yml` n'accepte pas `release/4.x`. Aucune ligne antérieure n'est maintenue aujourd'hui ([les numéros de version](versioning.md#combien-de-temps-une-ligne-est-corrigée)) : cette procédure est le mécanisme, pas un engagement.
