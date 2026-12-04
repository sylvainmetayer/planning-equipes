# Mettre à jour vers une nouvelle version

> **En bref**
>
> - Vous passez à une version plus récente sans casser les navigateurs ouverts ni la base, et vous savez débloquer une migration interrompue.
> - Il vous faut une sauvegarde faite avant, et la version nommée à déployer dans `APP_VERSION` (jamais `:main` ni `:latest`).
> - À retenir : le schéma ne va que vers l'avant ; revenir à l'image précédente ne suffit pas pour revenir en arrière.

Vous passez l'instance à une version plus récente sans casser les navigateurs ouverts ni la base, et vous savez revenir en arrière ou débloquer une migration interrompue. Avant de commencer, faites une [sauvegarde](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main) : le schéma ne va que vers l'avant, et revenir à l'image précédente ne suffit pas à revenir en arrière.

## Savoir qu'une version plus récente existe

Sur un build **posé sur un tag**, la barre d'outils de l'administration affiche, à côté de la cloche, une icône dont l'infobulle nomme la dernière release publiée quand elle est plus récente que celle qui tourne ; le clic ouvre ses notes de version. C'est le navigateur d'un administrateur **connecté** (session confirmée sur `/api/auth/me` avant tout appel sortant) qui interroge l'API publique de GitHub (`/releases/latest`, une fois par chargement de page), jamais le serveur, qui peut être déployé sans sortie réseau. Un build sur un SHA n'interroge rien. GitHub injoignable, quota épuisé ou réponse inattendue : l'icône reste absente, sans message. Si vous nommez des endpoints dans `CSP` ([les en-têtes du navigateur](securite-navigateur.md)), laissez-y `https://api.github.com` pour la conserver, ou omettez-le pour la désactiver. Ce que promet chaque numéro est dans [les numéros de version](versioning.md).

## 1. Choisir la version à déployer

Un déploiement de production référence une **version nommée** (`1.2.0`), jamais `:main` ni `:latest`, par la variable `APP_VERSION` de `.env.prod`. La version se lit aussi dans `GET /api/config` (champ `version` : `X.Y.Z` sur une image de release, le SHA court sur une image de recette, `999-SNAPSHOT` en local). Lisez les notes de la release avant de monter : l'entrée « ⚠️ Attention » signale ce qui demande une action de votre part, comme une nouvelle contrainte légale qui peut rendre insatisfiable un planning qui passait, ou une valeur à convertir à la main.

## 2. Déployer

1. Mettez `APP_VERSION` à la nouvelle version dans `.env.prod`.
2. Tirez l'image et recréez la pile :

   ```bash
   docker compose -f docker-compose.prod.yml --env-file .env.prod up -d
   ```

3. Vérifiez : `scripts/verifier-deploiement.sh https://<domaine>` compare la version exposée à `APP_VERSION`, avec la disponibilité et les mentions légales ([le script](installation.md#mettre-la-pile-en-route)).

Chaque démarrage réussi d'une **autre** version que la précédente est noté en base (`version_applicative` : version, premier démarrage, dernière migration à ce moment ; sous `ALLOW_SCHEMA_AHEAD`, la dernière migration que cette version connaît, pour qu'elle ne passe pas pour celle qui a migré la base).

## 3. Redéployer sans casser les navigateurs ouverts

Rien à vider ni à demander aux utilisateurs : après une mise à jour, l'application recharge d'elle-même ses fichiers, à la visite suivante ou au premier clic d'un onglet resté ouvert. Le mécanisme, utile seulement pour diagnostiquer un écran blanc, est dans [Le frontend Angular](../comprendre/frontend.md#redéployer-sans-casser-les-navigateurs-ouverts).

## 4. Les montées qui demandent un geste

- **`V126` et le fuseau** : la migration convertit cinq horodatages sans fuseau en `timestamptz`, en les lisant dans le fuseau de l'instance au moment de migrer. Il doit être celui sous lequel les lignes ont été écrites (le fuseau de la JVM, `TZ`) : sous un autre, ces dates se décalent. L'heure répétée du passage à l'heure d'hiver est ambiguë dans tous les cas. La migration refuse de démarrer, en nommant la table, si des lignes visent un créneau d'une autre édition : c'est un incident de données à examiner, jamais réparé automatiquement.
- **L'échelle des poids** : `V108` multiplie par cinq les poids de chaque édition, l'importance d'une règle se lisant faible 1, normale 5, forte 25 ([décision 0057](repo:docs/decisions/0057-importance-d-une-regle-en-trois-positions.md)). Elle ne réécrit que la base : ce qui porte un poids ailleurs garde l'ancienne échelle, et la règle pèserait cinq fois moins que les autres. Une surcharge `planning.constraint-weights.<règle>` se multiplie par cinq, ou se retire si elle répétait l'ancien défaut `1` ; un export SQL de l'application pris avant la mise à jour se corrige (poids de `ponderation_contrainte` × 5) avant d'être importé, ou les importances se reprennent sur l'écran Règles du planning ; un fichier scénario écrit avant a ses `contraintes.poids` × 5 ([format](../comprendre/scenario-yaml.md)). Un dump `pg_dump` restauré par `scripts/restaurer.sh` n'est pas concerné : l'application rejoue `V108` au démarrage.
- **Les mentions légales et l'édition active** : une instance publique (`PUBLIC_INSTANCE=true`) en service qui n'a jamais renseigné ses mentions légales ne redémarre pas, et toute autre l'avertit ([les renseigner](mentions-legales.md#monter-de-version-avec-une-instance-déjà-en-service)). Avec `V118`, l'édition active est choisie automatiquement ([les envois automatiques](envois-automatiques.md#2-activer-lédition-qui-doit-écrire)).
- **La 4.0.1 et l'origine des requêtes** : une requête du navigateur dont l'en-tête `Origin` n'est pas l'adresse de l'application est refusée en 403. Votre reverse proxy doit transmettre l'en-tête `Host` du visiteur et `X-Forwarded-Proto`, sinon les écrans s'affichent mais chaque enregistrement échoue en 403. Corrigez le proxy ([une seule origine](securite-navigateur.md#une-seule-origine)), ou posez `QUARKUS_HTTP_CORS_ENABLED=false` le temps de le faire.
- **`V186` et la collation des identifiants** : les colonnes d'identifiants (toutes les clés) passent en `COLLATE "C"`, comparées octet par octet plutôt que selon la locale de l'image `postgres:` ; les libellés (noms, prénoms) gardent celle de la base et leur ordre alphabétique. Aucune table n'est réécrite, mais tous les index qui portent une clé sont reconstruits, et l'application ne répond pas avant la fin : moins d'une seconde (0,6 à 0,8 s mesurées, 42 730 sièges) sur une base de la taille du scénario `extreme-09` (1 000 animateurs, 400 stands, 120 jours). Le temps grandit avec la base : montez hors événement, après une sauvegarde. Vous n'avez rien d'autre à faire : une future image bâtie sur une autre glibc ne touche plus l'ordre des clés. Seuls les index des libellés en dépendent encore ; après un changement de version majeure de la glibc de l'image `postgres:`, un `REINDEX DATABASE festival;` les remet d'aplomb. **Une installation neuve** crée sa base hors glibc (`POSTGRES_INITDB_ARGS: --locale-provider=builtin --builtin-locale=C.UTF-8` dans les fichiers Compose fournis) : rien à refaire après un changement d'image. La variable n'est lue qu'à la création du volume ; une base existante garde sa locale, et seuls ses index de libellés restent à reconstruire (`REINDEX DATABASE`) si la glibc de l'image change.

## La version de PostgreSQL

L'image `postgres:` de `docker-compose.prod.yml` et le client `pg_dump` de l'image applicative sont en **version 19** et montent toujours ensemble : un `pg_dump` plus ancien que le serveur refuse de tourner (« server version mismatch ») et la sauvegarde de nuit échouerait sans que l'application s'arrête. Au démarrage, Flyway écrit « Using PostgreSQL 19.0 which is newer than the version Flyway has been verified with (18) » : avertissement attendu et sans effet.

## Débloquer une migration interrompue

Un démarrage coupé au milieu d'une migration laisse une ligne en échec dans l'historique de Flyway, et toutes les migrations suivantes refusent de partir. `FLYWAY_REPAIR_AT_START=true` retire cette ligne au démarrage suivant. **Repassez-la à `false` une fois l'instance repartie** : à `true`, la réparation réaligne aussi les empreintes de l'historique sur les fichiers livrés, et une migration modifiée après coup passerait sans un mot. Elle ne touche **pas** aux migrations réussies que l'image ne connaît pas : une base en avance sur le binaire n'est pas une migration interrompue, et sur une telle base la réparation est même **refusée** (message de la section suivante), car elle effacerait la migration interrompue d'une version plus récente.

## Une base en avance sur l'image

**Une image plus ancienne refuse de démarrer sur une base plus récente.** Au démarrage, l'application compare l'historique Flyway de la base à ses migrations embarquées ; si la base en porte une que le binaire ne connaît pas, elle **s'arrête** avec un message qui nomme sa version, la dernière migration qu'elle connaît, la dernière appliquée et la version qui l'a appliquée (`docker compose -f docker-compose.prod.yml --env-file .env.prod logs app`). Deux issues, et aucune n'est de retoucher le schéma à la main :

| Issue | Quand |
| --- | --- |
| Redéployer la version qui a migré la base (`APP_VERSION`) | le cas ordinaire : le retour arrière était une erreur, ou le correctif attendu existe dans une version au moins aussi récente |
| Restaurer une sauvegarde antérieure à la montée, avec `scripts/restaurer.sh` ([la procédure](sauvegarde-et-restauration.md#3-restaurer)) | il faut vraiment l'ancienne version, au prix des écritures faites depuis la montée. Le script prévient quand le dump est plus récent que l'image |

`ALLOW_SCHEMA_AHEAD=true` force le démarrage, avec un `WARN` au journal et à Sentry, pour qui sait que la migration en avance est additive et que l'ancien code la supporte ; la sonde de disponibilité ne compte alors plus les migrations en échec de la version plus récente, sans quoi l'instance ne serait jamais prête. **Repassez-la à `false` ensuite** : à `true`, elle laisserait passer en silence le prochain retour arrière, celui qu'on n'a pas vérifié. Le contrôle se fonde sur les migrations, jamais sur le numéro de version : un build local `999-SNAPSHOT` sur une copie de la base de production suit la même règle. La page *Débogage* liste les versions qui ont ouvert la base, avec la dernière migration appliquée à leur premier démarrage.

![La page Débogage : version, migrations et versions ayant ouvert la base](/images/fr/docs/debug.webp "La page Débogage")
