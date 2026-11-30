# 0136 — Des clés d'API nommées, et pourquoi ce n'est pas un « mode en-tête »

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : authentification de `/api` et de `/mcp` par une clé, rôles et droits par édition
- **Prolonge** : [0097](0097-mcp-par-oauth-et-rotation-de-la-cle.md), [0099](0099-le-lecteur-voit-sans-rien-ecrire.md) · **Ne revient pas sur** : [0102](0102-retrait-du-mode-en-tete-de-proxy.md)

## Contexte

La seule clé d'API de l'instance ouvre `/mcp` en entier, réinitialisation
comprise. Un assistant qui analyse sans écrire, un tableau de bord d'une seule
édition ou un script de lecture n'ont pas besoin de tant, et `/api` ne se lit
sans session que par le formulaire de connexion et son code envoyé par e-mail,
qu'un script ou un compte local sans messagerie ne passe pas. La décision 0102
a retiré le seul mode où l'application laissait un tiers dire qui l'appelait ;
il faut qu'une clé ne le rétablisse pas.

## Décision

**Une clé nommée est créée dans Paramètres par un administrateur** : un nom, un
rôle (lecteur ou organisateur), les éditions qu'elle voit (au moins une), une
expiration facultative. Elle vaut sur `/mcp` (comme la clé de l'instance) et sur
`/api` (en-tête `X-Api-Key`).

**Une clé est une identité restreinte, pas une seconde logique d'autorisation.**
L'application en fait le compte que serait celui d'une personne portant les
mêmes droits (un droit Lecteur ou Organisateur par édition, sans jamais celui
d'administrateur) : `LecteurFilter`, le périmètre des éditions d'`EditionContext`,
`InstanceOnlyFilter`, le masque du jeton d'espace et les intercepteurs MCP la
lisent comme ils lisent un compte, et une règle ajoutée pour les comptes vaut
aussitôt pour les clés. Une édition hors périmètre est refusée comme une
édition inexistante, sans dire si elle existe.

**La valeur n'est jamais conservée** : son SHA-256 seulement, le préfixe de huit
caractères pour la reconnaître à l'écran, la valeur elle-même montrée une fois
à la création ou au renouvellement (qui, comme la clé MCP, exige une connexion
récente). Une clé se révoque, jamais ne se supprime : le journal peut encore
dire laquelle a agi. Un renouvellement garde l'ancienne valeur le temps du
recouvrement choisi (sept jours au plus), comme la clé de l'instance.

**Un refus ne dit pas pourquoi.** Une clé inconnue, expirée ou révoquée reçoit
la réponse d'une requête sans clé (`401`) et compte dans le verrou sur les clés
refusées, qui est le même sur `/api` et sur `/mcp` : séparer les deux ouvrirait
à celui qui devine un compteur de plus. L'état des clés est lu en mémoire et
vidé à chaque écriture : une révocation joue dès la requête suivante. La
dernière utilisation s'écrit au plus une fois par minute. Un plafond de débit
par clé (en plus du plafond par adresse de `/mcp`) et un plafond du nombre de
clés en vigueur bornent ce qu'une clé volée ou une instance généreuse peuvent
coûter.

## Pourquoi ce n'est pas un mode en-tête

0102 a retiré un mode où **un proxy affirmait une identité** : l'application
croyait un en-tête parce qu'un secret partagé le rendait crédible, et tout ce
qui joignait l'origine sans passer par le proxy pouvait l'imiter. Ici :

- l'en-tête ne porte pas une affirmation mais un **secret que seule
  l'application sait vérifier** (son empreinte est dans sa base), et un
  proxy qui le recopie n'authentifie rien à sa place ;
- l'application décide seule de ce que la clé ouvre, depuis ses lignes, jamais
  depuis ce que l'appelant ou le proxy déclare de son rôle ;
- un proxy d'accès reste un filtre réseau : il laisse passer ou non
  `X-Api-Key`, et ne fabrique ni ne change une identité ;
- une clé n'est pas une session humaine : pas de second facteur, pas de cookie,
  pas de rôle d'administrateur, et un en-tête de clé ne contourne pas la
  connexion d'un compte nommé (il ne lui donne rien d'un compte).

## Alternatives écartées

- **Un en-tête d'identité honoré derrière un proxy** : c'est le mode retiré
  par 0102.
- **Des portées par route ou par outil** : une matrice de permissions que
  personne ne teste ; deux rôles qui existent déjà et ont leurs tests de routes
  suffisent.
- **Une clé sans périmètre d'édition, ou « toutes les éditions » par défaut** :
  une clé qui ne dit rien de ses éditions les voit toutes, le moindre privilège
  s'écrit au contraire en les nommant.
- **Remplacer la clé de l'instance** : elle reste l'équivalent « administrateur »
  pour `/mcp`, sans changer ce que les clients configurés ont déjà.
- **Un cache de clés qui survit à la révocation** : la révocation doit jouer à
  la requête suivante, une seule instance se tient à jour sans cache partagé.

## Conséquences

- Une table d'instance (`cle_api`, `cle_api_edition`), sans `edition_id`, hors
  du dump comme `mcp_cle` : un identifiant de cette machine, qu'une restauration
  ailleurs ne doit pas donner à qui détiendrait l'ancien dump.
- La création, le renouvellement et la révocation sont des actions du journal
  (une ligne portant l'id de la clé, jamais son nom ni sa valeur) ; un appel par
  clé porte l'id de la clé comme acteur. Le refus d'une clé connue mais morte
  (expirée, révoquée) va au journal technique avec son id et son nom, et à sa
  fiche (« dernier refus »), jamais une valeur.
- Un proxy qui n'ouvre que l'interface doit ouvrir `X-Api-Key` sur `/api` pour
  qu'un script passe : le dire dans la page de sécurité, sans quoi la clé ne sert
  qu'aux assistants.
- Les deux rôles disparaissent avec le droit correspondant d'un compte : un
  nouveau rôle de compte n'ouvre rien à une clé tant qu'on ne l'y ajoute pas.
