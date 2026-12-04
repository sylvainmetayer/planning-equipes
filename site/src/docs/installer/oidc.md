# Brancher votre annuaire d'entreprise (OIDC)

> **En bref**
>
> - Vous branchez votre annuaire d'entreprise (Keycloak, Zitadel, ADFS 2016 ou plus récent, tout fournisseur OpenID Connect) pour que vos organisateurs s'y connectent.
> - Il vous faut déclarer un client confidentiel (code d'autorisation avec PKCE) et ses deux adresses exactes, puis renseigner les variables ; c'est facultatif.
> - Le piège : le compte est lié au couple émetteur + sujet ; si l'URL de l'émetteur change, plus personne ne peut se connecter, administrateurs compris.

Pour que vos organisateurs se connectent avec leur compte d'entreprise et le second facteur de votre fournisseur d'identité (Keycloak, Zitadel, ADFS 2016 ou plus récent, tout fournisseur OpenID Connect), déclarez l'application chez lui, renseignez quelques variables, puis créez les comptes. C'est facultatif : sans configuration, le compte `admin` de la configuration ouvre l'administration.

## Ce que fait le fournisseur, ce que fait l'application

- Le fournisseur dit qui se connecte (un sujet stable, une adresse) et porte le second facteur.
- L'application décide ce que la personne peut faire : la table `compte` (la personne) et la table `habilitation` (ses droits : `ADMIN`, `ORGANISATEUR`, `LECTEUR`, `RESPONSABLE_STAND` ou `RH`). Sans compte actif portant un droit en vigueur, la session n'ouvre rien, quels que soient les rôles du jeton du fournisseur. Se connecter ne crée aucun compte.
- Les animateurs n'ont pas de compte : leur espace s'ouvre par le lien personnel et le code reçu par e-mail, avec ou sans fournisseur.

## Déclarer l'application chez le fournisseur

Pour Keycloak, le pas-à-pas est dans [Brancher Keycloak](keycloak.md). Créez un client confidentiel (flux « code d'autorisation » avec PKCE), puis déclarez ces deux adresses, exactes et sans joker (le `redirect_uri` suit l'en-tête `Host` de la requête : un joker laisserait un hôte inattendu recevoir le code) :

| Adresse | Valeur |
| --- | --- |
| Redirection après connexion | `<PUBLIC_URL>/api/auth/oidc/login` (la route de connexion fait aussi office de retour du code d'autorisation) |
| Redirection après déconnexion | `<PUBLIC_URL>/login` |

Le fournisseur doit pouvoir annoncer l'adresse de l'utilisateur : les portées demandées par défaut sont `profile` et `email`.

## Renseigner les variables

| Variable | Rôle | Défaut |
| --- | --- | --- |
| `OIDC_ENABLED` | Branche le fournisseur | `false` |
| `OIDC_AUTH_SERVER_URL` | L'émetteur (issuer), **la même URL** vue du navigateur et du conteneur | (vide) |
| `OIDC_CLIENT_ID` | Identifiant du client | `planning-app` |
| `OIDC_CLIENT_SECRET` | Secret du client confidentiel, **32 caractères au moins** : le démarrage est refusé sinon, Quarkus chiffrant l'état PKCE avec lui | (vide) |
| `OIDC_REQUIRE_EMAIL_VERIFIED` | Ne rattache un compte par l'adresse que si le fournisseur la déclare vérifiée. `false` pour un annuaire (ADFS) qui n'envoie jamais `email_verified` ; jamais pour un fournisseur où n'importe qui enregistre une adresse | `true` |
| `OIDC_SCOPES` | Portées demandées | `profile,email` |
| `OIDC_PRINCIPAL_CLAIM` | Revendication qui porte l'adresse de la personne | `email` |
| `OIDC_FORCE_HTTPS` | Redirections en `https` derrière un proxy qui termine le TLS | `false` |
| `OIDC_POST_LOGOUT_PATH` | Page où retombe la personne après la déconnexion | `/login` |
| `OIDC_SESSION_AGE_EXTENSION` | Prolongation de session quand le jeton est rafraîchi | `30M` |
| `OIDC_CONNECTION_DELAY` | Durée pendant laquelle la découverte du fournisseur est retentée au démarrage, l'application pouvant être prête avant lui | `30S` |
| `OIDC_MCP_AUDIENCE` | Audience exigée d'un jeton OAuth présenté au serveur MCP ([`mcp-connexion.md`](../comprendre/mcp-connexion.md)) | `planning-mcp` |
| `ADMIN_LOCAL_SECOURS` | Ouvre (`true`) ou ferme (`false`) le compte de secours. Absent : fermé derrière un fournisseur, ouvert sans | (vide) |

Derrière un proxy qui termine le TLS, posez `OIDC_FORCE_HTTPS=true` ; si le proxy ne transmet pas le schéma, ajoutez `QUARKUS_OIDC_AUTHENTICATION_COOKIE_FORCE_SECURE=true`.

## Créer le premier compte et se connecter

Faites-le avant de laisser le compte de secours fermé : sinon plus personne n'entre le jour où le fournisseur vous oublie.

1. Connectez-vous en `admin` (`ADMIN_PASSWORD`), ouvrez Paramètres › **Comptes**, créez votre compte (votre adresse) et accordez-lui le droit `ADMIN`.
2. Connectez-vous **par le fournisseur** avec cette adresse. Si le fournisseur la déclare vérifiée, le compte se lie au couple **émetteur + sujet** : ensuite seul ce sujet le désigne (une autre personne qui reprendrait la même adresse n'obtient rien, un changement d'adresse ne bloque pas le titulaire).
3. Constatez que l'administration s'ouvre, puis laissez `ADMIN_LOCAL_SECOURS` absent (ou `false`).

Ensuite, un administrateur crée le **compte** (adresse, nom) et accorde un droit ; la personne se rattache à sa première connexion de la même façon. **Désactiver** un compte coupe son accès à la requête suivante, sans toucher au fournisseur. L'écran Paramètres › **Comptes**, visible des seuls administrateurs (un organisateur ne le voit pas et le serveur le lui refuse en 403), permet d'ajouter, désactiver et réactiver un compte, d'accorder et retirer un droit par rôle et par édition ; le refus de désactiver le dernier administrateur, ou de se désactiver soi-même, s'affiche tel que le serveur le dit. Ce que chaque rôle ouvre : [Savoir ce que chaque rôle peut appeler](securite-roles-et-droits.md).

## Changer l'URL du fournisseur

Le compte étant lié au couple **émetteur + sujet**, si l'URL de l'émetteur change (migration, nouveau domaine), plus aucun sujet ne correspond et personne ne peut se connecter, administrateurs compris :

1. Rouvrez le secours : `ADMIN_LOCAL_SECOURS=true`, puis redémarrez ([le compte de secours](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors)).
2. Déliez les comptes en base, pour qu'ils se relient à leur prochaine connexion (adresse vérifiée) :

   ```sql
   UPDATE compte SET oidc_sujet = NULL;
   ```

3. Changez `OIDC_AUTH_SERVER_URL`, redémarrez, reconnectez-vous par le fournisseur.
4. Refermez le secours : retirez la variable et redémarrez.

## Ce que le fournisseur ne couvre pas

- **Le compte `admin` de la configuration** (`ADMIN_PASSWORD`) est la porte de dépannage, fermée par défaut derrière un fournisseur ; la menace, la préparation et la conduite à tenir sont dans [Choisir et protéger la connexion à l'administration](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors).
- **Les comptes locaux avec mot de passe** restent ouverts derrière un fournisseur ([comptes locaux](comptes-locaux.md)).
- **Le serveur MCP** accepte aussi un jeton OAuth du fournisseur, sous les mêmes droits ; sa clé d'API reste utilisable. Le rôle `responsable_stand` n'ouvre que `/api/responsable/*` et `organisateur` que les éditions que ses droits nomment : les routes d'instance réservées aux administrateurs sont dans [Savoir ce que chaque rôle peut appeler](securite-roles-et-droits.md#ce-que-le-rôle-organisateur-nouvre-pas).
