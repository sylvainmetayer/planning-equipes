# Les outils de l'organisateur

> **En bref**
>
> - Trois choses à portée : brancher d'autres outils (assistant IA, webhook), retrouver l'aide et les pages légales, gagner du temps au clavier.
> - Sur quel écran : *Paramètres*, onglets *MCP* et *Instance* (derrière « Réglages avancés »), et l'icône « ? » de la barre du haut.
> - À avoir fait avant : pour un webhook, avoir sous la main l'adresse du récepteur et son format.

Vous branchez l'application à vos autres outils, vous retrouvez l'aide et les pages légales, et vous travaillez plus vite au clavier.

## Brancher un assistant IA

Un assistant IA peut consulter et piloter l'application en langage naturel, sans jamais voir les données personnelles des animateurs. Le branchement (clés, outils exposés, confidentialité) est décrit dans [Le serveur MCP](../comprendre/mcp-connexion.md) ; les clés se gèrent dans Paramètres, onglet *MCP* (derrière « Réglages avancés »).

## Prévenir un autre outil de l'équipe (webhooks)

L'application peut annoncer ce qui se passe à l'outil où l'équipe travaille (Slack, Discord, Matrix, Telegram, ou un outil d'automatisation comme n8n) par un message signé : planning publié, demande d'échange à trancher, échanges qui dorment, disponibilités déclarées, calcul terminé, sauvegarde en échec, alerte météo. Les messages portent des comptes, jamais un nom.

1. Ouvrez Paramètres, cliquez sur « Réglages avancés », puis l'onglet *Instance*, carte *Webhooks*.
2. Créez le webhook (adresse et format), testez-le d'un bouton, suivez-le dans son journal de livraisons.

Un récepteur en panne est relancé plusieurs fois et ne retarde jamais l'opération qu'il annonce. L'application refuse d'appeler une adresse interne. La sauvegarde de nuit, elle, se suit dans Paramètres, onglet *Instance* ([Sauvegarder et restaurer](../installer/sauvegarde-et-restauration.md)).

## Retrouver le mode d'emploi dans l'application

- **Aide** : le mode d'emploi, avec une recherche, consultable pendant qu'un calcul tourne ou sur une édition vide. L'icône « ? » de la barre d'outils ouvre l'aide courte de l'écran et de l'onglet affichés (ce que l'écran répond, comment faire le geste principal, le lien vers le guide du site), suivie de sections détaillées, par exemple « Comment faire sans affectation forcée ».
- **Nouveautés** : la liste des versions, la plus récente en haut, chacune avec son numéro, sa date et ses points marquants (« À surveiller » d'abord, puis les nouveautés) ; une préversion `-rc.N` est annoncée comme telle, et ce qui n'est pas encore publié apparaît sous « À venir ». Rien n'est à tenir à jour à la main.

## Travailler plus vite

- **Palette de commandes** : Ctrl+K, ou « Rechercher » dans la barre du haut, ouvre une zone de saisie unique qui mène à n'importe quel écran (ou onglet, ou vue) et retrouve un animateur, un stand ou un créneau. « g » suivi d'une lettre va droit à un écran, « / » saisit le filtre de la page, « < » et « > » changent de jour sur le Planning et « ? » liste les raccourcis ; les raccourcis à une touche se coupent. Le menu, la palette et « g » rouvrent chaque écran tel que vous l'avez laissé dans cet onglet (jour, vue, filtres, tri) ; un second clic sur l'entrée de l'écran affiché le rend nu. Vide, la palette propose d'abord les derniers écrans et fiches de l'onglet. Revenir d'une fiche à sa liste remet la ligne quittée à l'écran, avec le focus. Rien de cela n'est gardé ailleurs qu'en mémoire de l'onglet : une déconnexion ou un changement d'édition l'efface.
- **Thème** : un bouton de la barre d'outils fait tourner l'affichage entre « automatique » (qui suit le système d'exploitation en direct), « clair » et « sombre ». Un choix explicite survit au rechargement.

## Les pages publiques et leur contenu

Quatre pages sont lisibles sans être connecté, et sans lien valide.

| Page | Ce qu'elle dit |
| --- | --- |
| Mentions légales | Éditeur, hébergeur, contact, propriété intellectuelle |
| Politique de confidentialité | Quelles données, pourquoi, combien de temps, qui y accède (y compris les outils de mesure d'audience et de suivi d'erreurs) et comment exercer ses droits. Elle s'adresse explicitement aux animateurs mineurs |
| Conditions d'utilisation | La ligne de partage : l'application calcule des propositions, l'organisation décide. Elle reste l'employeur, le responsable des données et du respect de la réglementation ; le logiciel est fourni en l'état |
| Déclaration d'accessibilité | Liée depuis chaque écran : l'état de conformité au RGAA que l'organisation déclare, les contenus non accessibles, où signaler un défaut. Vide, elle le dit plutôt que d'annoncer une conformité |

Ces pages sont à renseigner par l'hébergeur de l'instance : [Installer chez vous](../installer/index.md).
