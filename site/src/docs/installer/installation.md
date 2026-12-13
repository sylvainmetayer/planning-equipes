# Installer l'application sur votre serveur

> **En bref**
>
> - Vous mettez en ligne l'application et sa base PostgreSQL derrière votre reverse proxy, en une heure environ.
> - Il vous faut un serveur Linux avec Docker Compose, un nom de domaine, un relais SMTP et 2,5 Go de mémoire pour la pile.
> - À retenir : un seul exemplaire de l'application, jamais plusieurs derrière un répartiteur de charge.

En une heure environ, vous mettez en ligne Planning Équipes sur votre propre serveur : l'application et sa base PostgreSQL, derrière votre reverse proxy, avec un contrôle qui confirme que tout répond. Il vous faut un serveur Linux avec Docker Compose, un nom de domaine et un relais SMTP. Vous hésitez encore ? [Héberger soi-même ou le faire héberger](/heberger/) résume ce qu'il faut, et ce qu'on peut prendre en charge à votre place.

## Avant de commencer

| Il vous faut | Pourquoi |
| --- | --- |
| Un nom de domaine et un certificat TLS | `PUBLIC_URL` construit les liens d'espace imprimés sur les PDF : ils doivent rester joignables après l'événement comme pendant |
| Un relais SMTP authentifié | Codes d'accès, liens d'espace, plannings individuels, notifications d'échange : tout passe par l'e-mail ([les faire arriver](courriels.md)) |
| Un reverse proxy | Il termine le TLS et doit être le seul chemin vers l'application : [le durcissement du déploiement](securite.md) |
| Les informations légales de l'organisateur | Éditeur, hébergeur, contact, base légale, durée de conservation ([les renseigner](mentions-legales.md)) |
| 2,5 Go de mémoire pour la pile | 2 Go pour l'application, 512 Mo pour PostgreSQL ([pourquoi autant](calcul-du-planning.md#la-mémoire-de-lapplication)) |
| Un seul exemplaire de l'application | Le verrou qui empêche deux publications à la fois, les plafonds de débit et la file des calculs vivent en mémoire : ne la lancez pas en plusieurs exemplaires derrière un répartiteur de charge |

## Ce que vous recevez

| Élément | Contenu |
| --- | --- |
| L'image | `ghcr.io/sylvainmetayer/planning-equipes`, publiée sans authentification, une étiquette par version (`1.2.0`, `1.2`), plus `main` (la recette, reconstruite à chaque fusion) et `latest`. Elle embarque l'application, l'interface et le client `pg_dump`, écoute sur le port 8080 et tourne sous l'utilisateur 1000. SBOM et signature : [les numéros de version](versioning.md) |
| `docker-compose.prod.yml` | La pile de production : l'application et PostgreSQL 19, rien d'autre |
| `.env.prod.example` | Le fichier d'environnement à copier en `.env.prod`, chaque variable commentée |
| `docker-compose.yml` | Une pile de **développement**, à ne pas déployer : elle publie PostgreSQL sur l'hôte, ajoute pgAdmin et un puits SMTP |
| `scripts/verifier-deploiement.sh` | Le contrôle de fin de déploiement |
| `scripts/restaurer.sh` | La restauration guidée ([la procédure](sauvegarde-et-restauration.md)) |

Prenez ces fichiers dans le [dépôt du projet](repo:docker-compose.prod.yml), à l'étiquette de la version que vous allez déployer.

## Mettre la pile en route

1. Écrivez l'environnement. Copiez le modèle (`cp .env.prod.example .env.prod`), puis remplissez au moins les huit variables obligatoires et les mentions légales. Ne commitez jamais ce fichier : il porte des secrets.

   Les huit variables obligatoires sont `APP_VERSION`, `DB_PASSWORD`, `DB_OWNER_PASSWORD`, `ADMIN_PASSWORD`, `SESSION_ENCRYPTION_KEY`, `PUBLIC_URL`, `MAIL_HOST` et `MAIL_FROM`. Le compose refuse de démarrer si l'une manque, et l'application refuse les deux mots de passe d'exemple et, sur une instance publique (`PUBLIC_INSTANCE=true`), cinq mentions légales vides ; la liste complète de ses refus ouvre [l'inventaire des variables](variables-environnement.md#obligatoires-en-production).

2. Choisissez une version nommée : `APP_VERSION=1.2.0`, jamais `main` ni `latest`. Un rapport d'incident doit pouvoir nommer le déploiement : « la 1.2.0 » le fait, « l'image de mardi » non ([ce que promet un numéro](versioning.md)).

3. Préparez le répertoire des sauvegardes, qui doit appartenir à l'utilisateur 1000, sinon Docker le crée en `root` et la première sauvegarde échoue :

   ```bash
   mkdir -p backup && sudo chown 1000:1000 backup
   ```

4. Démarrez. Au premier démarrage, l'application applique ses migrations seule avant de répondre.

   ```bash
   docker compose -f docker-compose.prod.yml --env-file .env.prod up -d
   ```

5. Vérifiez, depuis le répertoire du `.env.prod` (bash, `curl` et `jq` ; aucun accès à l'hôte ni identifiant, une CI de déploiement peut l'appeler telle quelle) :

   ```bash
   scripts/verifier-deploiement.sh https://<domaine>          # version lue dans APP_VERSION
   scripts/verifier-deploiement.sh https://<domaine> 1.2.0    # ou donnée explicitement
   ```

   Le script enchaîne les contrôles ci-dessous et s'arrête au premier échec avec un code de sortie non nul :

   | Contrôle | Ce qui est vérifié |
   | --- | --- |
   | Disponibilité | `/q/health/ready` répond `UP` : base joignable, aucune migration en attente ni en échec. L'attente est bornée (120 s, `--attente`) pour laisser passer les migrations d'un premier démarrage |
   | Version | la version exposée par `/api/config` est celle attendue (`--version-libre` tant que `APP_VERSION=main`) |
   | Marque et mentions | `/api/branding` et `/api/mentions-legales` répondent |
   | Mentions obligatoires | aucune des cinq clés exigées de `LEGAL_MENTIONS` n'est vide ; sauté si l'instance se déclare de démonstration (`LEGAL_DEMO_INSTANCE=true`), ou avec `--instance-demo` |

   Le pied de page de l'application et la page *Débogage* (*Administrer*, Ctrl+K ou `/debug`, onglet *Résolution*) affichent la version déployée : le tag `vX.Y.Z` pour une image de release, le commit pour une image de recette. C'est ce qu'un rapport de faille doit citer ([signaler une faille](repo:.github/SECURITY.md)).

6. Ouvrez l'administration avec le compte `admin` et le mot de passe `ADMIN_PASSWORD`. Si vous branchez un fournisseur d'identité, créez d'abord votre compte nominatif ([OIDC](oidc.md), [comptes locaux](comptes-locaux.md)). Réglez ensuite les paramètres de l'instance, puis chargez ou saisissez la première édition : [Préparer votre première édition](../regles/preparer-edition.md) prend la suite.

## Ce que fait la pile de production

- L'application n'est publiée que sur la boucle locale (`127.0.0.1:8080`) : votre reverse proxy termine le TLS et est le seul chemin d'entrée. Son port de supervision (9000, métriques) n'est jamais publié.
- PostgreSQL n'a aucun port publié ; ses données vivent dans un volume nommé.
- La sauvegarde de nuit écrit dans `./backup` ([sauvegarder et restaurer](sauvegarde-et-restauration.md)).
- Les journaux des conteneurs tournent (5 fichiers de 20 Mo par service, `LOG_MAX_SIZE` et `LOG_MAX_FILE`) pour qu'un disque plein ne fasse pas échouer la sauvegarde ([les journaux](surveillance.md#lire-et-limiter-les-journaux)).
- Le contrôle de santé de `app` interroge `/q/health/ready` : `docker compose ps` l'affiche `healthy` une fois les migrations passées (jusqu'à 180 s de grâce).
