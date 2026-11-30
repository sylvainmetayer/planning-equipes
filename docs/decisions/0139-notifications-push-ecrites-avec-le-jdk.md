# 0139 — Les notifications push de l'espace : le chiffrement écrit avec le JDK, une fonction absente sans ses clés

- **Statut** : accepté, implémenté (fonction expérimentale)
- **Date** : novembre 2026
- **Portée** : espace des animateurs, canal de notification, sécurité des appels sortants, schéma (migration `V180`)
- **Prolonge** : [0072](0072-une-seule-edition-active.md), [0074](0074-deux-jobs-planifies-de-plus-webhooks-et-meteo.md), [0138](0138-le-manifeste-d-installation-vit-sous-le-jeton-de-l-espace.md)

## Contexte

Une absence remplacée à 7 h 40, un poste déplacé : l'animateur doit le savoir
dans les minutes qui suivent, pas à la prochaine ouverture de son courrier. Le
mail et l'agenda sont les seuls canaux ; les SMS et WhatsApp sont écartés (un
numéro, un fournisseur, un coût par message).

Web Push livre une notification à un navigateur, par le service de push de son
éditeur. Il suppose un chiffrement du message de bout en bout (RFC 8291 sur
`aes128gcm`, RFC 8188), l'identification du serveur par un jeton signé
(VAPID, RFC 8292), un service worker côté navigateur, et — sur iPhone — un
espace ajouté à l'écran d'accueil ([0138](0138-le-manifeste-d-installation-vit-sous-le-jeton-de-l-espace.md)).

## Options envisagées

| Option | Ce qu'elle coûte |
| --- | --- |
| **A.** Une bibliothèque Web Push Java | Une dépendance de plus, avec ses propres dépendances cryptographiques, à valider, à tenir à jour et à auditer pour une centaine de lignes que le JDK sait faire |
| **B.** Le chiffrement et la signature écrits avec le JDK seul, dans une classe pure testée contre les exemples des RFC | Du code de cryptographie à nous : il se prouve, il ne se relit pas — ses tests rejouent les valeurs de l'annexe A de la RFC 8291, de l'exemple de la RFC 8188 et du jeton de la RFC 8292 |
| **C.** Un relais tiers (OneSignal, Firebase) | Les adresses d'appareils et les messages chez un sous-traitant de plus, pour un service qui n'en demande pas |

## Décision

**Option B.** Aucune dépendance, Java ni npm.

- `WebPushCrypto` : ECDH P-256, HKDF-SHA-256, AES-128-GCM, et la signature
  ES256 **rendue en 64 octets bruts** (R puis S), pas la séquence DER de
  `Signature`, que les services de push refusent. Pure, statique, sans journal ;
  une clé publique reçue est vérifiée sur la courbe avant tout accord de clés.
- **Absente sans ses clés.** La paire VAPID et un contact sont des variables
  d'instance ; sans paire cohérente (vérifiée au démarrage par une signature),
  sans la clé qui chiffre les adresses, ou sur une instance de démonstration, la
  fonction n'existe pas dans l'espace : pas de bouton mort, rien à configurer
  pour qui n'en veut pas.
- **Un acte explicite.** La personne active depuis son espace, appareil par
  appareil (cinq au plus), et retire d'un geste. Le service worker (`/sw.js`)
  est enregistré à ce geste, sur la portée de l'espace, et ne fait que montrer
  une notification et ouvrir l'espace : ni `fetch`, ni cache, ni hors-ligne.
  Deux routes sous la session de l'espace enregistrent et retirent un
  appareil : aucune route publique, aucun jeton de plus.
- **Le fait, jamais le détail.** Trois faits, ceux du mail et à la même
  personne : une publication qui touche son planning, le rappel de la veille, la
  réponse de l'organisation à un empêchement signalé. Le texte ne nomme
  personne et ne dit rien d'un mineur ; il mène à l'espace. Une rafale tient en
  une alerte par personne et par minute. L'envoi est un canal de plus sur le
  même fait (`NotificationDispatcher`, dont les `switch` restent exhaustifs), à
  côté du mail et jamais devant lui : il ne retarde ni ne fait échouer un mail.
- **Seule l'édition active émet** (0072), relue à chaque envoi.
- **Une adresse donnée par un navigateur est une URL choisie par un tiers.**
  Elle passe par la garde des webhooks (https, 443 et 8443, aucune adresse
  interne), à l'abonnement puis à chaque envoi, la connexion partant vers
  l'adresse vérifiée ; la différence est que `WEBHOOKS_RESEAUX_AUTORISES` ne lui
  ouvre jamais rien. On ne tient pas de liste de services de push : la garde
  décide de l'adresse, pas du fournisseur.
- **Une adresse d'appareil désigne un téléphone** : chiffrée au repos avec la
  clé des secrets de webhook, seule son empreinte SHA-256 reste lisible. Elle
  suit la fiche (cascade) et l'édition, ne sort dans aucun export, dump ni
  duplication.
- **Ce qui devient d'un envoi.** Un abonnement que le service dit disparu (404,
  410) est supprimé au premier échec ; un échec transitoire est retenté deux
  fois (trois essais), chacun attendu trois secondes au plus ; un appareil qui
  ne répond pas à temps deux envois de suite est retiré comme un 404 ; une
  personne enregistre dix appareils au plus par fenêtre de dix minutes (chaque
  enregistrement résout un nom que choisit le navigateur) ; une issue, jamais l'adresse ni le message, est
  enregistrée comme celle d'un mail (`envoi_push`).

## Conséquences

- La fonction exige `INSTANCE_SECRET_KEY` en plus de la paire VAPID : un seul
  secret d'instance chiffre ce qui désigne un appareil ou un salon.
- Changer la paire VAPID invalide les abonnements existants : chacun se
  réactive depuis son espace.
- Le service de push voit **qu'une notification a été envoyée à un appareil**,
  pas ce qu'elle dit : à consigner au registre avec les sous-traitants.
- Sur iPhone, la fonction n'est pas garantie : elle demande l'écran d'accueil,
  et l'espace le dit.
- Une alerte non délivrée n'est pas rejouée : le mail et l'espace restent la
  référence.
