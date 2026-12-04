# Créer les comptes de l'administration

> **En bref**
>
> - Vous donnez à chaque administrateur un compte nominatif, protégé par un mot de passe et un second facteur (code reçu par e-mail ou application d'authentification).
> - Il vous faut que l'application puisse envoyer du mail (`MAIL_*`, et `PUBLIC_URL` pour écrire le lien).
> - Le piège : derrière un fournisseur OIDC, le compte `admin` de la configuration est fermé par défaut ; créez et essayez votre propre compte avant, pour ne pas vous enfermer dehors.

Vous donnez à chaque administrateur son compte nominatif, protégé par un mot de passe et un second facteur (un code reçu par e-mail, ou une application d'authentification au choix du compte), et vous gardez une porte de secours. Les comptes locaux fonctionnent avec ou sans fournisseur d'identité ([la connexion par fournisseur](oidc.md)) ; leur raison d'être est dans l'[ADR 0094](repo:docs/decisions/0094-comptes-locaux-par-mot-de-passe.md).

## Ajouter un compte

1. Ouvrez *Paramètres › Comptes* et ajoutez le compte, en laissant cochée l'invitation.
2. La personne reçoit un lien à usage unique, valable 72 heures, pour choisir son mot de passe (douze caractères au moins, haché en bcrypt).

**L'application doit donc pouvoir envoyer du mail** (`MAIL_*`, et `PUBLIC_URL` pour écrire le lien : hors développement, sans `PUBLIC_URL` joignable le lien pointe vers `localhost`, avec un avertissement au démarrage). Voir [Faire arriver vos e-mails](courriels.md). « Réinitialiser le mot de passe » (même onglet) et « Mot de passe oublié » (page de connexion) envoient un lien valable une heure. L'administrateur ne voit jamais le lien ni le mot de passe.

## La seconde étape de connexion

Un **code à six chiffres reçu par mail** suit le mot de passe (dix minutes, cinq essais), actif par défaut. `AUTH_LOCAL_SECONDE_ETAPE=false` le coupe : réservez-le à une instance sans messagerie, ou derrière un proxy d'accès qui impose son propre second facteur. Les comptes locaux restent ouverts derrière un fournisseur OIDC. Lien, défi et code ne sont stockés que hachés, en tables globales (`compte_jeton`, `compte_defi`), hors de l'export SQL.

## Le second facteur par application

Tout compte nominatif, quels que soient ses droits, peut **choisir** une application d'authentification (TOTP, RFC 6238 : six chiffres, un nouveau code toutes les 30 secondes) à la place du code reçu par e-mail. Rien ne l'impose, pas même aux administrateurs, et aucun réglage de l'instance ne le fait.

- **Activer** : *Mon compte* (menu Compte de la barre du haut ; pour un compte qui n'a que le droit RH ou celui de responsable de stand, le lien *Mon compte* de sa page) affiche un QR code et la clé en texte. Le secret n'est enregistré qu'une fois **un premier code valide saisi**. Huit codes de secours sont alors montrés **une seule fois** : notez-les hors du téléphone. Une nouvelle série annule toutes les précédentes.
- **À la connexion**, l'application remplace le code par e-mail : aucun mail ne part. Elle reste demandée même si `AUTH_LOCAL_SECONDE_ETAPE=false`, qui ne coupe que le code par e-mail : une instance sans messagerie peut donc s'en servir comme seul second facteur. Un code ne sert qu'une fois (un code déjà utilisé est refusé), avec une tolérance d'un pas de 30 secondes d'horloge ([l'heure du serveur](securite.md#lheure-du-serveur-pour-le-second-facteur)). Un code de secours se saisit au même endroit.
- **Les échecs** comptent comme ceux du code par e-mail : cinq essais par connexion, puis le verrou de connexion de l'instance ; en plus, quinze codes faux au total par compte, d'où qu'ils viennent, bloquent les nouvelles connexions pendant `CONNEXION_DUREE_BLOCAGE` (quinze minutes par défaut) ; un code juste remet ce compte à zéro. Ce compteur est en mémoire : un redémarrage de l'application le remet à zéro. Se connecter correctement n'est jamais refusé, aussi souvent que ce soit. Le journal des connexions les enregistre comme n'importe quel échec, avec l'adresse IP et l'heure, jamais le code saisi.
- **Mot de passe oublié** : le lien change le mot de passe et rien d'autre. Le second facteur reste exigé à la connexion suivante.
- **Désactiver** le second facteur, ou **générer de nouveaux codes de secours**, demande une connexion récente (`AUTH_RECENT_WINDOW`, dix minutes par défaut).
- **Tous les droits y ont accès**, y compris un compte en lecture seule : activer son propre second facteur n'écrit rien dans une édition. La route que cela ouvre (`/api/mon-compte/totp`) est la seule que les droits RH et responsable de stand gagnent, aucune autre route de l'administration ne s'ouvre pour eux.
- **Un compte OIDC** n'a pas de second facteur ici : c'est celui du fournisseur.
- **Chiffrement** : le secret est chiffré au repos avec `INSTANCE_SECRET_KEY`, comme les secrets des webhooks, et ne sort dans aucun export ni dump. Sans cette clé, l'activation est refusée plutôt que d'enregistrer le secret en clair ; et l'application refuse de démarrer si un second facteur existe alors que la clé manque ou n'ouvre pas son secret ([que faire](securite.md#lheure-du-serveur-pour-le-second-facteur)).

Si vous êtes le seul administrateur, activez-le en gardant ses codes de secours, et rappelez-vous que le compte de secours de la configuration (voir plus bas) reste la dernière porte.

### Téléphone perdu

1. **Un code de secours** à la place du code de l'application, puis un nouveau second facteur dans *Mon compte*.
2. **Un autre administrateur** ouvre *Paramètres › Comptes* et choisit « Réinitialiser le second facteur » sur la ligne du compte (connexion récente exigée) ; l'action est au journal des actions. Le compte se connecte ensuite avec son mot de passe et un code par e-mail, et peut en activer un nouveau.
3. **Le compte de secours** de la configuration fait la même réinitialisation quand aucun autre administrateur n'est disponible.
4. **En dernier recours, en base**, quand plus aucune de ces portes n'est ouverte : `DELETE FROM compte_totp_secours WHERE compte_id = '<id du compte>'` puis `DELETE FROM compte_totp WHERE compte_id = '<id du compte>'` (l'identifiant se lit dans `SELECT id FROM compte WHERE lower(email) = lower('<adresse>')`). Notez l'intervention : aucune ligne du journal ne la trace.

## Ce que le compte protège

- **Verrou** : le formulaire est verrouillé par adresse comme celui de `admin` (`CONNEXION_MAX_ECHECS`), mais le compteur est plus fin. Il compte par **paire (adresse IP, compte)** au seuil du formulaire, par **adresse seule à dix fois ce seuil** et par **compte**, toutes adresses confondues, **à dix fois ce seuil aussi**. Derrière le wifi partagé d'un festival, les fautes de frappe de plusieurs personnes ne bloquent donc pas tout le monde, mais un mot de passe essayé sur beaucoup de comptes, ou beaucoup de mots de passe sur un compte, rencontrent un mur (dix adresses dans la même fenêtre pour verrouiller un compte : cinquante essais par `CONNEXION_DUREE_BLOCAGE` avec les réglages par défaut). Une connexion réussie ne remet à zéro que les échecs de sa propre paire. Pendant un blocage, le titulaire est refusé lui aussi, même avec le bon mot de passe : c'est le prix assumé, levé seul à la fin de la durée de blocage.
- **Pas d'indice** : une réponse ne dit jamais si une adresse a un compte, et les demandes de code et de lien sont limitées par compte.
- **Sessions** : désactiver un compte coupe sa session à la requête suivante, et **choisir un nouveau mot de passe ferme toutes les sessions ouvertes avec l'ancien** (le titulaire en est prévenu par mail). Une session dont le mot de passe a changé, ou dont le compte a été désactivé puis réactivé, est anonyme (`401`) : l'époque des sessions (`sessions_depuis`) avance à chacun de ces événements. Chaque connexion, réussie ou non, est dans *Paramètres › Connexions* (adresse IP et heure, jamais ce qui a été saisi).

## Ne jamais s'enfermer dehors

Derrière un fournisseur OIDC, le compte `admin` de la configuration est **fermé par défaut**. Avant de brancher le fournisseur, créez votre propre compte administrateur et vérifiez qu'il ouvre l'administration : sinon, le jour où le fournisseur ne répond plus, il ne reste que la base. La procédure complète (préparation, réouverture par `ADMIN_LOCAL_SECOURS=true`, relecture du journal des connexions) est dans [le compte de secours](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors). Mot de passe perdu par le dernier administrateur : même procédure.
