# 0137 — Un second facteur par application, au choix du compte, à la place du code par e-mail

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : connexion des comptes locaux, second facteur, codes de secours
- **Prolonge** : [0094](0094-comptes-locaux-par-mot-de-passe.md), [0097](0097-mcp-par-oauth-et-rotation-de-la-cle.md)

## Contexte

Le second facteur d'un compte local est un code à six chiffres reçu par e-mail.
Il ne vaut que ce que vaut la messagerie : si la boîte est compromise, le mot
de passe oublié et le code de connexion le sont ensemble, et une instance sans
messagerie n'a, au mieux, aucun second facteur. Une application
d'authentification (RFC 6238) n'a pas ce point commun avec le mot de passe.

## Décision

**Le second facteur par application est au choix de chaque compte.** Rien ne
l'impose, pas même aux administrateurs, et aucun réglage de l'instance ne le
fait : l'exiger de tous ferait dépendre l'accès à l'administration d'un
téléphone que l'application ne sait ni remplacer ni vérifier, et un
administrateur qui perd le sien se retrouverait dehors par la règle même qui
devait le protéger. Un compte qui le choisit en prend la charge, avec ses codes
de secours.

**Il prend la place du code par e-mail, il ne s'y ajoute pas.** Un compte qui a
choisi l'application ne reçoit plus de code par e-mail ; un compte qui ne l'a
pas choisi garde le comportement de `AUTH_LOCAL_SECONDE_ETAPE`. Le réglage de
l'instance continue de dire seulement si le code par e-mail est demandé : une
instance sans messagerie peut le couper et laisser l'application comme seul
second facteur des comptes qui la choisissent. Deux seconds facteurs cumulés
n'en font pas un meilleur : le plus faible reste la porte la plus facile, et
une panne de la messagerie bloquerait un compte qui n'en a plus besoin.

**Le calcul est celui de la RFC 6238** (HMAC-SHA1, pas de 30 secondes, six
chiffres), écrit avec le JDK et tenu aux vecteurs de la RFC par un test : ce
sont les paramètres que toute application accepte, et une bibliothèque de plus
pour vingt lignes ne se justifie pas. Un code n'est accepté que dans une
fenêtre d'un pas de chaque côté, et **une seule fois** : le dernier pas
accepté est gardé, un code déjà utilisé est refusé, sous le verrou de la ligne
du compte pour que deux essais parallèles ne passent pas tous les deux.

**Le secret n'est écrit qu'après un premier code valide.** L'enrôlement ne garde
rien côté serveur : il rend le secret scellé avec la clé de l'instance (la
même que celle des secrets de webhooks, AES-GCM), et le renvoie avec le code ;
une interruption ne laisse donc aucun état à nettoyer. Sans clé configurée,
l'enrôlement est refusé plutôt que d'écrire le secret en clair. Le secret est
chiffré au repos et ne sort dans aucun export ni dump.

**Huit codes de secours**, de soixante bits, montrés une fois, conservés par leur
empreinte, à usage unique ; une nouvelle série les annule tous. Ils se saisissent
là où va le code de l'application.

**Les échecs passent par le verrou existant.** Un code faux est un échec de
formulaire de connexion comme un faux code par e-mail : même compteur par
adresse, même journal des connexions (l'heure et l'adresse, jamais la valeur),
cinq essais par défi. Un plafond par compte, indépendant de l'adresse, compte en
plus les codes faux (quinze par fenêtre, remis à zéro par un code juste) ; une
connexion réussie n'est jamais refusée.

**Le mot de passe oublié ne contourne rien**, parce qu'il ne change que le mot
de passe. Activer, désactiver, régénérer les codes ou réinitialiser le second
facteur d'un compte exige une connexion récente, même sur son propre compte :
une session laissée ouverte ne doit pas pouvoir remplacer le second facteur du
titulaire par le sien. Un administrateur, ou le compte de secours de la
configuration, réinitialise celui d'un autre ; l'action est au journal.

## Alternatives écartées

- **L'imposer aux administrateurs** : voir plus haut ; la porte de secours de la
  configuration n'est pas un second facteur de remplacement.
- **Le cumuler avec le code par e-mail** : deux facteurs faibles qui s'ajoutent
  gardent le plus faible comme plafond et ajoutent une panne possible.
- **Une bibliothèque TOTP** : un parseur d'URI, un encodeur base32 et une
  boucle de comparaison ; ce que la bibliothèque ajouterait, ce sont des
  options que l'instance ne veut pas (SHA-256, huit chiffres) et une
  dépendance à suivre.
- **Écrire le secret à l'affichage du QR code** : un secret jamais confirmé
  serait un état à nettoyer, et un compte à moitié enrôlé n'aurait plus de
  second facteur lisible.
- **Des passkeys (WebAuthn)** : un autre sujet, avec ses propres états ; ce
  choix ne l'exclut ni ne le prépare.

## Conséquences

- Deux tables d'instance, `compte_totp` et `compte_totp_secours`, sans
  `edition_id`, hors du dump comme les autres secrets de l'instance.
- Changer `INSTANCE_SECRET_KEY` rend illisibles les secrets déjà enregistrés :
  les comptes concernés ne passent plus avec leur application, et un autre
  administrateur réinitialise leur second facteur. La page de sécurité le dit,
  avec la nécessité d'une horloge juste (NTP) sur l'hôte.
- Dernier recours quand plus aucun administrateur ne passe : deux `DELETE` en
  base, documentés avec la procédure.
- Une clé d'API n'est pas une session humaine (0136) : le second facteur ne la
  concerne pas.
