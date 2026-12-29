# Intégration continue et livraison

> **En bref**
>
> - Ce que chaque workflow de `.github/workflows/` vérifie, pourquoi une poussée n'en déclenche qu'une partie, comment les actions sont verrouillées et comment l'image est construite, signée et publiée.
> - À lire avant d'ajouter un workflow, un `uses:` ou un test qui lit un fichier de documentation : le filtre `paths` de `tests.yml` doit lister ce qu'un test relit.
> - Piège : `:latest` n'est posé que si le tag poussé est le plus récent du dépôt, et le verrou `actions.lock` ne s'édite jamais à la main.

Vous saurez ce que chaque workflow de `.github/workflows/` vérifie et pourquoi une poussée n'en déclenche qu'une partie, comment les actions sont verrouillées, comment l'image est construite, signée et publiée. Les mises à jour de dépendances et l'inventaire des licences ont [leur page](renovate-et-dependances.md).

Tous les workflows tournent sur des runners GitHub (`ubuntu-latest`). La garde qui empêche une PR de fork de déclencher ces workflows reste en place : elle tenait au socket Docker de l'ancien runner auto-hébergé, et la lever relève de l'ouverture du dépôt aux contributions externes.

## Les workflows

Les PR vers une branche de maintenance `release/X.Y` rejouent la CI comme celles vers `main` (aucun workflow ne filtre les branches cibles). Après fusion, seul `securite.yml` joue aussi sur la poussée vers `release/**` : ajouter cette branche aux poussées de `tests.yml` ou `scenario-tests.yml` fait échouer zizmor (`cache-poisoning`).

| Workflow | Rôle |
| --- | --- |
| `tests.yml` | Suite backend, E2E, contrôles du frontend, Sonar |
| `scenario-tests.yml` | Scénarios lents, sur les chemins qui peuvent casser la convergence du solveur |
| `e2e-lourd.yml`, `e2e.yml`, `e2e-suite.yml` | Specs Playwright `@lourd` ; lancement manuel de l'E2E ; suite réutilisable |
| `securite.yml`, `scorecard.yml` | Analyses de sécurité, détaillées dans [les analyses automatiques](../installer/securite-analyses-automatiques.md) |
| `docker-ghcr.yml`, `image-pr.yml` | Publication de l'image ; construction à blanc de l'image d'une PR |
| `restauration.yml` | Rejoue `scripts/restaurer.sh` sur une vraie pile |
| `charge.yml` | À la demande : les scénarios k6 contre une démo montée dans le runner ([la charge d'une démo publique](tests-de-charge.md)) |
| `release.yml` | Corps d'une release publiée |
| `licences-renovate.yml`, `artefacts-renovate.yml`, `angular-renovate.yml` | Commits de rattrapage sur les PR Renovate, voir [Renovate](renovate-et-dependances.md#renovate) |
| `numeros-reserves.yml` | Collision de numéros de migration ou d'ADR entre PR ouvertes |
| `verify-lockfile.yml` | Vérification du verrou des actions |
| `mutation.yml`, `analyse-dynamique.yml` | Chaque nuit sur `main` : tests de mutation sur les contraintes (PIT) ; OWASP ZAP *baseline* sur le jar de production |
| `site.yml`, `oidc-keycloak.yml` | Vitrine ; essai OIDC contre un vrai Keycloak |

Chaque job qui démarre l'application contre un PostgreSQL à lui (E2E, OIDC, ZAP, smoke test de l'image, charge) crée d'abord le compte limité `planning_app`, membre du rôle `planning_application`, et garde `festival`, le super-utilisateur de l'image `postgres`, comme propriétaire (`DB_OWNER_USER`) : depuis la 7.0, l'application refuse de tourner sous le propriétaire. Le job E2E le fait par le pilote JDBC du jar (`.github/scripts/CreateDatabaseRoles.java`), l'image Playwright n'ayant pas `psql` ; `restauration.yml` passe par le conteneur `db-roles` de la pile de production.

## Pourquoi une poussée ne joue pas tout

Une poussée consomme des dizaines de minutes de runner quel que soit son contenu : la suite, l'E2E en trois parts, les scénarios dès qu'une PR a touché le solveur, la sécurité. Quatre filtres limitent ce coût.

- **Les poussées de documentation sautent la suite.** `tests.yml` ignore `docs/`, `site/` et le Markdown, moins les fichiers qu'un test relit ou que le job compare à son build (le contrat OpenAPI, l'inventaire des licences, les ADR, les diagrammes, les pages que `DiagramsStructuralTest` ou un autre test structurel lit), réinclus nommément. Le job `e2e` a un filtre plus étroit, calculé par un petit job `e2e-scope` qui relit le diff comme GitHub lit `paths`. Une page qui montre un diagramme doit figurer dans cette liste, sans quoi une poussée qui ne toucherait qu'elle ne jouerait pas le contrôle du diagramme.
- **Les specs `@lourd` ont leur workflow.** Il ne part sur une PR que sous le label `e2e-lourd` (ou `timefold`, `quarkus`, `playwright`), et chaque nuit sur `main`.
- **Une PR Renovate ne joue pas les scénarios** hors des labels `timefold` ou `quarkus`.
- **La mutation et l'analyse dynamique ne tournent plus sur les PR.** Six PR ouvertes en même temps saturaient la limite de jobs simultanés de GitHub, et ces deux mesures bougent peu d'une PR à l'autre.

Sur une PR, GitHub évalue le filtre `paths` sur l'ensemble des fichiers de la PR, pas sur la dernière poussée : une PR mixte code et documentation rejoue tout à chaque poussée.

Sur une PR, une poussée annule les runs de la précédente : chaque workflow déclenché par `pull_request` porte un groupe `concurrency` par référence, avec `cancel-in-progress: ${{ github.event_name == 'pull_request' }}`. Sur `main` et les tags, rien n'est annulé : un run commencé va au bout, et dans une rafale de fusions seul le dernier run en attente part après lui (GitHub n'en garde qu'un par groupe).

## La suite de tests en parallèle

- **La suite backend est jouée en cinq jobs.** `test` lance `verify -DskipITs=false -Pcoverage,unit` : les classes qui n'ont besoin que d'une JVM, les tests d'intégration, le packaging. Les quatre parts de `test-conteneur` jouent les classes de `src/test/container-tests.txt`, une ligne sur quatre chacune (`-Dsurefire.includesFile`). Chaque classe est dans un seul des cinq, et `ContainerTestsInventoryTest` garde le fichier égal aux annotations. Les cinq rapports JaCoCo vont à Sonar, qui les fusionne.
- **L'E2E est joué en trois parts**, chacune sur sa pile (`--shard=1/3` à `--shard=3/3`, par fichier de spec puisque `fullyParallel` est faux). `shard-weights` donne la taille de chaque part en nombre de tests, pour qu'elles durent autant malgré les specs qui lancent un vrai calcul.
- **Le jar est construit une fois.** Le job `test` téléverse `target/quarkus-app` (artefact `quarkus-app`, gardé sept jours pour qu'un « Re-run failed jobs » de l'E2E le retrouve) et `e2e-suite.yml` le reprend quand on lui passe `app-artifact`. Sans cet argument, la pile package elle-même, ce que font `e2e-lourd.yml` et `e2e.yml`. L'E2E n'attend que `test` : il tourne pendant les tests conteneur, et une classe conteneur rouge garde la PR rouge sans l'empêcher de partir.
- **La couverture d'un `@QuarkusTest` demande l'extension `quarkus-jacoco`.** L'agent JaCoCo seul ne mesure rien : Quarkus réécrit le bytecode des beans qu'il charge, qui ne correspondent plus à `target/classes`, et chaque bean passait pour non couvert. Le profil `coverage` ajoute donc l'extension `quarkus-jacoco` (en `test`, elle n'entre pas dans le jar), l'agent laisse de côté le `QuarkusClassLoader`, et les deux écrivent dans `target/jacoco-quarkus.exec`.
- **SonarCloud est lancé par le job `sonar`**, pas par l'analyse automatique de SonarCloud, qui est désactivée : celle-ci ne lisait ni la couverture ni les exclusions. Le job attend `test` et `frontend`, reprend les classes compilées et les rapports JaCoCo (artefact `sonar-backend`) et le `lcov` de Vitest (`coverage-frontend`), puis lance le scanner avec le secret `SONAR_TOKEN`.
- **`.mvn/maven.config` coupe la découverte des fichiers de préfixes** de Maven 3.10 (`aether.remoteRepositoryFilter.prefixes.resolvePrefixFiles=false`). Sinon chaque session Maven, y compris celle que Quarkus ouvre dans `generate-code-tests`, demande `/.meta/prefixes.txt` à chaque dépôt déclaré par un POM de dépendance, avec trois reprises : un dépôt qui répond 503 fait perdre jusqu'à dix minutes au job `test`.
- **Le même fichier rend Maven patient face aux refus de Maven Central.** Un 429, 502, 503 ou 504 est retenté cinq fois, à 10, 20, 30, 40 puis 50 secondes, au lieu de trois fois en 30 secondes, et une requête muette au-delà de deux minutes est abandonnée plutôt qu'attendue une demi-heure.

## Numéros de migration et d'ADR

Deux PR ouvertes en même temps prennent volontiers le même « suivant », et `FlywayMigrationsFrozenTest` ne le voit qu'une fois les deux sur `main`. Personne ne réserve de numéro : une migration qui ne dépasse plus la plus haute version de la base (Flyway refuse une version plus basse qu'une version déjà appliquée) est renumérotée juste avant la fusion par [le script du coordinateur](conventions-du-depot.md#les-numéros-de-migration). Le job `frontend` lance `.github/scripts/check-reserved-numbers.sh` contre la pointe de la base, pas contre le point de départ de la branche : une telle migration n'y est qu'un avertissement (la poussée sur `main` la refuse, si le script a été oublié), un ADR ajouté doit porter un numéro libre, et le message nomme le fichier déjà là. Pour un ADR, la seconde PR échoue à sa prochaine exécution après la fusion de la première, avant sa propre fusion.

`numeros-reserves.yml` regarde plus tôt, parmi les PR ouvertes : une collision y est un avertissement posé sur le fichier, jamais un échec, puisque aucune des deux n'a tort tant que rien n'est fusionné.

## Le verrou des actions

Les actions sont épinglées par SHA dans les workflows et verrouillées dans `.github/workflows/actions.lock` ([`gh-actions-lock`](https://github.com/github/gh-actions-lock), extension `gh` en préversion dont le format bouge encore). Le verrou fige chaque action, directe ou transitive, à un commit, avec les identifiants numériques du propriétaire et du dépôt. Le runner le revérifie au démarrage de chaque job, et `verify-lockfile.yml` lance `gh actions-lock --verify` sur chaque PR et sur `main`.

Après tout ajout ou changement d'un `uses:` :

```bash
gh extension install github/gh-actions-lock --pin v0.5.1   # la version de verify-lockfile.yml
gh actions-lock --no-narrow   # SANS --no-narrow, l'outil réécrit les SHA en tags
gh actions-lock --verify      # lecture seule, comme la CI
```

Le verrou ne s'édite pas à la main. Renovate le régénère à chaque montée d'une action (il appelle l'outil avec `--no-narrow`), et un gestionnaire `custom.regex` suit la version de l'extension (`--pin vX.Y.Z` de `verify-lockfile.yml`), en PR à part et sans automerge.

Les trois `uses: ./.github/workflows/e2e-suite.yml` restent en `./` : la règle `self-repository` de zizmor est coupée dans `.github/zizmor.yml`, l'outil les accepte et le workflow appelé a sa propre entrée dans le verrou.

Un workflow ajouté est lu par actionlint et zizmor (`securite.yml`, job `workflows`) : pas de `${{ … }}` dans le corps d'un `run:` (la valeur passe par `env:`), `persist-credentials: false` sur chaque `actions/checkout` qui ne pousse rien, aucun cache lu par un build qui publie une version.

## L'image

### Publication

`docker-ghcr.yml` pousse l'image sous le seul tag `sha-…`, la démarre contre un vrai PostgreSQL (smoke test), la scanne avec Trivy, la signe, puis publie `:main` à chaque fusion et `X.Y.Z` et `X.Y` sur un tag `vX.Y.Z`. Trois garde-fous :

- **Trivy passe avant la signature.** Une CVE corrigeable de gravité HIGH ou CRITICAL dans les paquets système arrête le job, l'image n'existe alors que sous `sha-…`.
- **Signature et attestations.** L'image porte un SBOM CycloneDX et une signature cosign en mode keyless, plus les attestations GitHub natives (provenance, SBOM).
- **Pas de cache pour une version.** Un tag `v*` est construit sans cache, couches et dépôt Maven compris. `:main` est aussi reconstruite sans cache chaque dimanche et sur lancement manuel, pour les correctifs Ubuntu.

`:latest` n'est jamais posé par `metadata-action` (`latest=false`) : une étape dédiée le pose, uniquement quand le tag poussé est le plus récent du dépôt, sinon la publication d'un correctif sur une ligne ancienne le ferait reculer.

`release.yml` écrit le corps d'une release publiée (git-cliff sur les messages de commit du tag) et ne touche à rien d'autre : ni tag, ni branche, ni fichier. La politique de version est dans [les versions et releases](../installer/versioning.md).

### Construire l'image d'une PR

Les jobs de `tests.yml` désactivent Quinoa et ne passent jamais par son installation npm avec le Node qu'il télécharge : une montée de Node pouvait passer verte en PR puis casser l'image de `main`. `image-pr.yml` construit donc l'image sans la publier. Il ne part que sur le `Dockerfile`, `docker/entrypoint.sh`, `.dockerignore`, `pom.xml`, `.mvn/`, `mise.toml`, les manifestes npm, la configuration de build Angular et `application.properties` (qui porte la version de Node de Quinoa).

`restauration.yml` joue `scripts/restaurer.sh` pour de vrai : pile de production montée avec l'image du commit, sauvegarde déposée dans le volume, base modifiée, restauration, vérification. Il couvre aussi le mode `--essai`, le refus d'un fichier qui n'est pas un dump ou d'un dump tronqué, et le retour à l'état d'avant d'une restauration qui échoue en cours de route. Il ne part que sur `scripts/`, `docker-compose.prod.yml`, le `Dockerfile` et lui-même.

### Le contexte de construction

Le démon Docker reçoit le contexte entier avant que le moindre `COPY` ne soit évalué, et le `Dockerfile` ne copie que `pom.xml`, `.mvn`, `src` et `.git`. `.dockerignore` exclut donc `explorbot/`, `assets/`, `site/`, `.quinoa/`, `.claude/worktrees/` et `src/main/webui/coverage/`.
