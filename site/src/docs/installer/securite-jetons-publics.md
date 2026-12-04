# Ouvrir un agenda ou un écran sans ouvrir l'administration

> **En bref**
>
> - Vous maîtrisez les deux liens qui s'ouvrent par une URL seule : le flux d'agenda d'un animateur et l'écran mural de la salle de contrôle.
> - Il vous faut purger les journaux d'accès du reverse proxy, ou les écrire sans ces chemins, car le jeton y atterrit tel quel.
> - À retenir : chaque jeton n'ouvre qu'une seule route, ne l'élargissez pas ; l'animateur révoque lui-même son abonnement, et pour une personne partie vous supprimez sa fiche.

Deux liens s'ouvrent par une URL seule, sans session : le flux d'agenda d'un animateur et l'écran mural de la salle de contrôle. Tous deux portent leur jeton dans le chemin, et leur périmètre est volontairement d'une seule route chacun : il ne doit pas s'élargir.

## L'abonnement à l'agenda (ICS) : un second jeton, au périmètre d'un seul document

`GET /api/abonnements/{token}/planning.ics` est la **seule** route de l'application qu'une URL seule ouvre : un client d'agenda abonné ne porte aucun cookie et ne sait pas répondre à un défi d'authentification, l'abonnement serait sinon un `401` à la première resynchronisation.

![Lecture d'un abonnement ICS et révocation](repo:docs/diagrammes/abonnement-ics.svg)

<sub>Source : [`diagrammes/abonnement-ics.puml`](repo:docs/diagrammes/abonnement-ics.puml).</sub>

### Pourquoi un jeton de plus plutôt que le jeton d'espace

Le jeton d'abonnement est une clé séparée (`animateur.abonnement_token`), de même génération que l'autre (`gen_random_uuid()`, 122 bits d'aléa, unicité globale) mais de cycle de vie indépendant ([décision 0019](repo:docs/decisions/0019-jeton-et-chemin-dedies-pour-l-abonnement-ics.md)).

### Ce qu'il permet, exactement

Son détenteur peut lire, indéfiniment, **un seul document** : le planning publié de son propriétaire, soit ses vacations, ses stands et les coéquipiers que son PDF individuel imprime déjà. C'est une donnée nominative : ce jeton dit *qui travaille où et quand*, pour une personne. Il n'ouvre ni l'espace animateur, ni les demandes d'échange, ni les disponibilités, ni le trombinoscope, ne télécharge pas le PDF et n'écrit nulle part. Le garde qui le résout est lié à une seule route (`@AbonnementTokenRequired`), et le jeton d'espace ne fonctionne pas sur cette route, ni l'inverse.

### Révocation

**L'animateur révoque lui-même**, depuis son espace (« cette adresse a fuité, la remplacer »). L'adresse n'est affichée que là, son porteur est donc le seul à pouvoir savoir qu'elle a fuité, et atteindre ce bouton coûte déjà le jeton d'espace **et** le code e-mail, une preuve plus forte que celle de l'abonnement. La rotation tue l'ancienne adresse immédiatement sans affecter le jeton d'espace (le lien déjà imprimé sur un PDF survit). Une fiche ou une édition supprimée emporte son jeton : l'adresse cesse d'exister (`404`). Il n'y a pas d'état « abonné / non abonné » : le jeton existe toujours.

Il manque, et c'est assumé, un geste côté admin pour révoquer l'abonnement d'une autre personne : pour couper l'accès d'une personne partie, supprimez sa fiche, ce qui coupe tout.

### Le jeton dans le chemin, et les journaux

Comme le jeton d'espace, il atterrit tel quel dans les journaux d'accès du reverse proxy, **beaucoup plus souvent** : un client d'agenda resynchronise seul, plusieurs fois par jour, depuis chaque appareil. Purgez ces journaux ou écrivez-les sans ces chemins ([ce qui reste à la charge du reverse proxy](securite.md#ce-qui-reste-à-la-charge-du-reverse-proxy)). `Referrer-Policy: no-referrer` couvre le reste.

### Pas de limiteur de débit ici, et pourquoi

Les limiteurs de l'application bornent des tentatives d'authentification, un envoi de mail ou l'usage d'une clé partagée qui ouvre tout. Cette route lit, sans effet de bord, sur un jeton qui n'ouvre qu'un document. Un plafond par animateur y serait **contre-productif** : un abonnement se resynchronise seul, depuis un téléphone, un ordinateur et une tablette à la fois, à un rythme que l'application ne choisit pas. L'énumération n'est pas praticable sur 122 bits d'aléa ; un jeton inconnu ou révoqué reçoit le même `404` à phrase fixe (« Abonnement inconnu ou révoqué »), qui ne renseigne sur rien ; et **la limitation par IP du reverse proxy reste la première ligne**, comme pour les exports et le reste de l'API.

Reste ouvert : rien ne borne le coût d'un client mal réglé qui appellerait toutes les minutes. Chaque appel recompose le plan publié sur le référentiel du jour (la publication n'est lue qu'une fois puis gardée en mémoire), comme le téléchargement de l'espace : ce n'est pas une classe de charge nouvelle, mais la première déclenchée par une machine plutôt que par un humain.

### La règle côté proxy d'accès

Le préfixe `/api/abonnements/` **n'existe que pour cette route** : un proxy d'accès qui authentifie ses visiteurs (Pangolin et consorts) a besoin d'un motif d'URL qui ne désigne que le flux à excepter.

| À configurer | Valeur |
| --- | --- |
| Exception d'authentification | `/api/abonnements/*`, et **ce préfixe seul** |
| Ce qu'il ne faut pas faire | élargir l'exception à `/api/espace-animateur/*` : cela ouvrirait du même geste toutes les routes de l'espace, dont la seule écriture publique |

Côté application, la même exception est déclarée dans `application.properties` (`quarkus.http.auth.permission.abonnement-ics`), et `AuthentificationAdminTest` vérifie qu'elle s'applique et qu'elle **ne déborde pas** du préfixe.

## L'affichage mural : un troisième jeton, pour un écran sans surveillance

`GET /api/mural/{jeton}` est la route que lit la TV de la salle de contrôle, et la **seule** sous le préfixe `/api/mural/`, exempté de l'authentification admin comme `/api/abonnements/` ([décision 0053](repo:docs/decisions/0053-affichage-mural-par-jeton-dedie.md)).

### Ce qu'il permet, exactement

Une lecture, pour **une** édition : les stands ouverts du jour, qui les tient (prénom et initiale du nom, ou nom complet si le lien a été créé ainsi), les places libres, les pauses sans relais et la consigne du jour. Ni référentiel, ni exports, ni espace animateur, aucune écriture ; ni téléphone, ni e-mail, ni âge, ni motif d'absence (le téléphone de la fiche ne sort que vers une session d'administration, la vue murale n'a aucun champ pour le recevoir, et ses « changements non publiés » sont un compte, jamais une liste de noms). « Afficher sur la TV », depuis Aujourd'hui, crée le même lien que les Paramètres : toute l'édition, initiales. Le jeton ne fonctionne sur aucune autre route, et ceux d'espace et d'abonnement ne fonctionnent pas sur celle-ci.

### Création, stockage, révocation

L'administrateur crée les liens depuis **Paramètres → Affichage mural**, avec un libellé, l'option des noms complets et, au besoin, les lieux affichés (une TV par zone). Le jeton (256 bits d'aléa) n'est montré **qu'une fois** : la base n'en garde que l'empreinte SHA-256, comme les sessions de l'espace, donc une copie de la base ne rouvre aucun écran, et une adresse perdue se remplace par un nouveau lien. La liste montre la date du dernier accès, à la minute près. Révoquer coupe l'écran à sa lecture suivante ; supprimer l'édition emporte ses liens. Un jeton inconnu et un jeton révoqué reçoivent le même `404`. Création et révocation sont journalisées, les lectures non (une par minute et par écran n'est pas une trace).

« Imprimer », sur la page Planning, ouvre la même mise en page (`/impression/:date`) sans aucun jeton : elle lit `GET /api/affichage-mural/apercu` **sous la session admin**. Rien ne s'ajoute sous `/api/mural/`.

Les liens ne voyagent ni dans l'export SQL ni dans la duplication d'une édition : ce sont des accès de cette instance. Revers attendu : **importer un dump SQL les supprime tous** (l'import vide les éditions, les liens partent en cascade, même pour une édition recréée à l'identique). Recréez-les depuis Paramètres après chaque import ; chaque TV se rouvre sur sa nouvelle adresse.

### Débit, cache et journaux

`AffichageMuralRateLimiter` porte deux gardes, aucune ne comptant les lectures valides d'une adresse :

- **les lectures refusées, par adresse** : seul un `404` (jeton inconnu ou révoqué) compte. Au-delà du plafond, l'adresse reçoit `429` avec `Retry-After` pour tout jeton qu'elle n'a pas déjà lu avec succès, jusqu'à une fenêtre après son dernier refus : essayer des jetons coûte du temps et ne touche plus la base ;
- **les lectures, par lien valide** : un plafond large qui borne ce qu'une adresse fuitée peut tirer, un lien pouvant s'ouvrir sur plusieurs écrans.

Un jeton déjà servi (retenu en mémoire par son empreinte) passe même quand son adresse est verrouillée : du bruit venu de la même adresse ne coupe jamais un écran. Cela compte **derrière un proxy non déclaré** (`CONNEXION_PROXYS_FIABLES` vide, le défaut), où toutes les requêtes portent l'adresse du proxy : un plafond sur toutes les requêtes laisserait trente requêtes au hasard par minute éteindre toutes les TV de l'événement. La déclaration des proxys reste nécessaire : sans elle, un tel bruit verrouille l'adresse partagée, et un écran **nouveau**, ou le premier affichage après un redémarrage qui vide la mémoire, attend la fin de la fenêtre.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `AFFICHAGE_MURAL_MAX_REFUS` | `30` | Lectures refusées tolérées par adresse avant le verrou ; `0` le coupe |
| `AFFICHAGE_MURAL_MAX_LECTURES_PAR_LIEN` | `120` | Lectures servies par lien et par fenêtre ; `0` coupe le plafond |
| `AFFICHAGE_MURAL_FENETRE` | `PT1M` | Durée du verrou (depuis le dernier refus) et de la fenêtre par lien |

La réponse porte `Cache-Control: no-store` (elle nomme des personnes et change chaque minute) et `X-Robots-Tag: noindex`. Le jeton revient **toutes les minutes** dans les journaux d'accès du reverse proxy : mêmes précautions que pour l'abonnement ([ce qui reste à la charge du reverse proxy](securite.md#ce-qui-reste-à-la-charge-du-reverse-proxy)). Il ne part chez aucun tiers : la page `/mural/*` ne charge pas le beacon Cloudflare, et les rapports d'erreur remplacent le jeton de `/mural/…` et `/api/mural/…` par `<jeton>`, comme celui de l'espace ([`observabilite.md`](observabilite.md)).

### La règle côté proxy d'accès

| À configurer | Valeur |
| --- | --- |
| Exception d'authentification | `/api/mural/*`, et **ce préfixe seul**, en plus de la route SPA `/mural/*` qui ne porte aucune donnée |
| Ce qu'il ne faut pas faire | élargir l'exception à `/api/affichage-mural/*` : c'est la gestion des liens, réservée à l'admin |

Côté application : `quarkus.http.auth.permission.affichage-mural`.

## Le raccourci sur l'écran d'accueil : un manifeste sous le jeton de l'espace

« Ajouter à l'écran d'accueil » donne un raccourci au nom et à l'icône de l'instance, qui ouvre l'espace de la personne dans une fenêtre sans barre d'adresse. Il ne demande aucun service worker (celui des notifications est à part, et sans cache), aucun cache et ne fonctionne pas hors ligne ([décision 0138](repo:docs/decisions/0138-le-manifeste-d-installation-vit-sous-le-jeton-de-l-espace.md)).

Le navigateur exige que le manifeste dise où le raccourci démarre, et la seule adresse qui ouvre l'espace de quelqu'un est celle qui porte son jeton. Le manifeste est donc **propre à chaque espace**, servi sous l'adresse de l'espace : `GET /api/espace-animateur/{jeton}/manifeste.webmanifest`. Il ne crée aucune route publique de plus (le préfixe `/api/espace-animateur/*` est déjà celui de l'espace, et le jeton est déjà dans le chemin de chaque appel), et répond exactement comme les autres routes de l'espace à un jeton inconnu ou d'une édition inactive : le même `404`. Il se lit sans session, un navigateur ne portant pas de cookie pour un manifeste.

| Ce que dit le manifeste | Origine |
| --- | --- |
| `name`, `short_name` | `BRANDING_PRODUCT_NAME` |
| `theme_color` | clé `accent` de `BRANDING_COLORS`, sinon un bleu neutre |
| `start_url`, `scope` | l'espace de la personne (`/animateur/{jeton}`) |
| `display` | `standalone` |
| `icons` | `/api/branding/icone/192` et `/api/branding/icone/512` |

Il ne contient aucune donnée de la personne, sa réponse est `Cache-Control: private` et `Referrer-Policy: no-referrer` comme le reste de l'application. Les **icônes** sont celles de l'instance et se servent sans jeton : ce sont, avec `/api/branding`, les deux seules adresses publiques de ce préfixe, désignées une à une dans `quarkus.http.auth.permission.auth-public`. Elles viennent de la clé `pwa-icon` de `BRANDING_IMAGES` (un fichier PNG, mis à l'échelle en 192 et 512 pixels), à défaut d'une icône neutre livrée avec l'application ; un logo SVG ou distant n'est jamais repris tel quel. La balise `<link rel="manifest">` n'est posée que sur les écrans de l'espace.

Le raccourci mémorise **l'adresse porteuse du jeton**, comme le lien du mail : un jeton renouvelé le rend inutile, et la personne rouvre alors le lien reçu.

### La règle côté proxy d'accès

| À configurer | Valeur |
| --- | --- |
| Exception d'authentification | `/api/espace-animateur/*` (déjà exceptée pour l'espace) et `/api/branding/icone/*`, **sans** étendre le préfixe `/api/branding` |
