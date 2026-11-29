# Créer les comptes de l'administration

Vous donnez à chaque administrateur son compte nominatif, protégé par un mot de passe et un code reçu par e-mail, et vous gardez une porte de secours. Les comptes locaux fonctionnent avec ou sans fournisseur d'identité ([la connexion par fournisseur](oidc.md)) ; leur raison d'être est dans l'[ADR 0094](repo:docs/decisions/0094-comptes-locaux-par-mot-de-passe.md).

## Ajouter un compte

1. Ouvrez *Paramètres › Comptes* et ajoutez le compte, en laissant cochée l'invitation.
2. La personne reçoit un lien à usage unique, valable 72 heures, pour choisir son mot de passe (douze caractères au moins, haché en bcrypt).

**L'application doit donc pouvoir envoyer du mail** (`MAIL_*`, et `PUBLIC_URL` pour écrire le lien : hors développement, sans `PUBLIC_URL` joignable le lien pointe vers `localhost`, avec un avertissement au démarrage). Voir [Faire arriver vos e-mails](courriels.md). « Réinitialiser le mot de passe » (même onglet) et « Mot de passe oublié » (page de connexion) envoient un lien valable une heure. L'administrateur ne voit jamais le lien ni le mot de passe.

## La seconde étape de connexion

Un **code à six chiffres reçu par mail** suit le mot de passe (dix minutes, cinq essais), actif par défaut. `AUTH_LOCAL_SECONDE_ETAPE=false` le coupe : réservez-le à une instance sans messagerie, ou derrière un proxy d'accès qui impose son propre second facteur. Les comptes locaux restent ouverts derrière un fournisseur OIDC. Lien, défi et code ne sont stockés que hachés, en tables globales (`compte_jeton`, `compte_defi`), hors de l'export SQL.

## Ce que le compte protège

- **Verrou** : le formulaire est verrouillé par adresse comme celui de `admin` (`CONNEXION_MAX_ECHECS`), mais le compteur est plus fin. Il compte par **paire (adresse IP, compte)** au seuil du formulaire, par **adresse seule à dix fois ce seuil** et par **compte**, toutes adresses confondues, **à dix fois ce seuil aussi**. Derrière le wifi partagé d'un festival, les fautes de frappe de plusieurs personnes ne bloquent donc pas tout le monde, mais un mot de passe essayé sur beaucoup de comptes, ou beaucoup de mots de passe sur un compte, rencontrent un mur (dix adresses dans la même fenêtre pour verrouiller un compte : cinquante essais par `CONNEXION_DUREE_BLOCAGE` avec les réglages par défaut). Une connexion réussie ne remet à zéro que les échecs de sa propre paire. Pendant un blocage, le titulaire est refusé lui aussi, même avec le bon mot de passe : c'est le prix assumé, levé seul à la fin de la durée de blocage.
- **Pas d'indice** : une réponse ne dit jamais si une adresse a un compte, et les demandes de code et de lien sont limitées par compte.
- **Sessions** : désactiver un compte coupe sa session à la requête suivante, et **choisir un nouveau mot de passe ferme toutes les sessions ouvertes avec l'ancien** (le titulaire en est prévenu par mail). Une session dont le mot de passe a changé, ou dont le compte a été désactivé puis réactivé, est anonyme (`401`) : l'époque des sessions (`sessions_depuis`) avance à chacun de ces événements. Chaque connexion, réussie ou non, est dans *Paramètres › Connexions* (adresse IP et heure, jamais ce qui a été saisi).

## Ne jamais s'enfermer dehors

Derrière un fournisseur OIDC, le compte `admin` de la configuration est **fermé par défaut**. Avant de brancher le fournisseur, créez votre propre compte administrateur et vérifiez qu'il ouvre l'administration : sinon, le jour où le fournisseur ne répond plus, il ne reste que la base. La procédure complète (préparation, réouverture par `ADMIN_LOCAL_SECOURS=true`, relecture du journal des connexions) est dans [le compte de secours](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors). Mot de passe perdu par le dernier administrateur : même procédure.
