# 0138 — Le manifeste d'installation vit sous le jeton de l'espace

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : espace des animateurs, sécurité HTTP, marque de l'instance
- **Prolonge** : [0019](0019-jeton-et-chemin-dedies-pour-l-abonnement-ics.md), [0053](0053-affichage-mural-par-jeton-dedie.md) (un préfixe public ne désigne que ce pour quoi il est ouvert)

## Contexte

Les bénévoles ouvrent leur espace sur un téléphone pendant l'événement et
retrouvent mal le lien reçu par e-mail. Un raccourci sur l'écran d'accueil, au
nom et à l'icône de l'instance, règle cela sans rien changer d'autre : ni
service worker, ni cache, ni hors-ligne.

Il faut pour cela un manifeste d'application web. Chrome sur Android n'en
propose l'installation que si le manifeste porte un `start_url` ; Safari sur
iOS s'en passe et retient la page où l'on se trouve. L'adresse de l'espace
d'une personne est `/animateur/{jeton}` : **le jeton est l'identifiant**, aucune
autre adresse n'ouvre son espace.

## Options envisagées

| Option | Ce qu'elle coûte |
| --- | --- |
| **A.** Un manifeste unique et public, par exemple `/api/branding/manifeste.webmanifest`, sans jeton | Sans `start_url`, Chrome Android n'installe pas, ou installe un raccourci vers la racine, qui ouvre la page de connexion de l'administration, pas l'espace. Mettre la racine comme `start_url` ne sert personne ; y mettre le jeton est impossible pour un fichier commun |
| **B.** Un manifeste unique dont `start_url` est lu dans une requête (`?jeton=…`) | Le jeton voyage dans l'adresse d'un fichier que le navigateur recharge seul, et dans le journal du proxy sous un second motif d'URL, sur une route publique de plus |
| **C.** Un manifeste par espace, servi sous l'adresse de l'espace | Une route de plus *dans* un préfixe déjà ouvert pour l'espace, et un manifeste qui contient le jeton |

## Décision

**Option C.** `GET /api/espace-animateur/{jeton}/manifeste.webmanifest`, sous le
même préfixe et le même filtre de jeton que les autres appels de l'espace.

- Le jeton figure **déjà** dans le chemin de chaque appel de l'espace : le
  manifeste n'expose rien de plus, et aucune route publique n'est ouverte pour
  lui. Il répond comme les autres routes à un jeton inconnu ou d'une édition
  inactive (le même `404`, ADR 0072), et se lit sans session — un navigateur ne
  joint pas de cookie à un manifeste.
- `start_url` et `scope` désignent l'espace de la personne ; `name`, `short_name`
  et `theme_color` viennent de la marque de l'instance ; `display: standalone`.
- Les **icônes** ne portent rien de personnel et se servent sans jeton, par deux
  adresses nommées une à une dans la politique d'autorisation
  (`/api/branding/icone/192` et `/512`) : le préfixe `/api/branding` ne s'ouvre
  pas pour autant. Elles viennent de la clé `pwa-icon` de `BRANDING_IMAGES`
  (un PNG, mis à l'échelle), à défaut d'une icône neutre livrée.
- La balise `<link rel="manifest">` n'est posée que par l'espace, jamais par
  `index.html`. Le raccourci n'exige aucun service worker (le seul de l'application est celui des notifications, [0139](0139-notifications-push-ecrites-avec-le-jdk.md), enregistré à l'activation) ; le manifeste est `Cache-Control: private`.

## Conséquences

- Le raccourci mémorise une adresse porteuse du jeton, comme le lien du mail :
  quiconque tient le téléphone tient l'espace (derrière le code par e-mail, une
  fois par appareil). Si le jeton est renouvelé, le raccourci mène à un espace
  refusé. Le guide de l'espace le dit.
- Un proxy d'accès qui exempte déjà `/api/espace-animateur/*` n'a rien à
  ajouter pour le manifeste ; seules les icônes veulent une exception, sur
  `/api/branding/icone/*`.
- Une instance déployée sous un sous-chemin n'est pas prise en charge : le
  manifeste désigne l'espace depuis la racine, comme le reste de l'application
  (`<base href="/">`).
- Renoncer à C (revenir à A) ne coûterait que la route et la balise : rien
  n'est écrit en base.
