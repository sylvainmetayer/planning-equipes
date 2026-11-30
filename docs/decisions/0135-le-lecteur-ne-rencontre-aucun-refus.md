# 0135 — Le lecteur ne rencontre aucun refus : chaque commande qui écrit est marquée et masquée

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : l'écran d'un compte lecteur, `styles/pages.css`, `scripts/check-lecture-seule.js`, `@ExportForLecteur`
- **Révise** : [0099](0099-le-lecteur-voit-sans-rien-ecrire.md), conséquence « un bouton secondaire qui échoue répond `403` avec sa phrase » et décision 4 pour les archives de PDF

## Contexte

L'ADR 0099 faisait du serveur l'autorité et laissait l'écran masquer « par
confort » les actions principales : un bouton secondaire, un menu « ⋯ », une
fenêtre restaient cliquables et échouaient sur la phrase du refus. À l'usage,
la règle se lisait différemment d'un écran à l'autre : des formulaires se
remplissaient sans pouvoir s'enregistrer, des boutons grisés ne disaient pas
pourquoi, des exports de tableur échouaient avec un message faux, et le lien
d'espace masqué par le serveur s'affichait « Aucun ». Un lecteur ne pouvait
pas savoir, avant de cliquer, ce qui lui était ouvert.

Deux archives de PDF, les feuilles et l'archive des plannings individuels de
Diffuser › Documents, sont passées d'un `POST` qui rend le plan envoyé à un
`GET` qui rend le plan enregistré. Le test des routes du lecteur tenait toute
archive servie en `GET` pour une donnée brute : elles lui ont été fermées,
alors que la décision 4 de l'ADR 0099 lui ouvre les archives de PDF.

## Décision

1. **Une seule convention à l'écran : masquée.** Toute commande que le serveur
   refuserait à un lecteur — écriture, calcul, export brut — porte un marqueur,
   et la règle globale de `styles/pages.css` la masque pour lui, dans la page,
   dans ses menus et dans ses fenêtres. Le marqueur est la classe
   `write-action`, ou `matButton="filled"` pour l'action principale. Le
   bandeau de l'en-tête dit pourquoi les commandes manquent. Aucune commande
   n'est grisée pour un lecteur sans phrase.
2. **Les formulaires d'un lecteur se lisent.** Les réglages de l'édition, les
   niveaux des règles et la grille des compétences s'affichent avec leurs
   valeurs, sans pouvoir être changés ; un formulaire qui ne sert qu'à créer
   est masqué comme une commande ; une ligne ouvre son détail au lieu de son
   formulaire.
3. **Un autre droit garde ce qu'il ouvre.** Une commande servie par une autre
   porte que celle de l'organisateur (le droit RH) porte `data-lecteur="ouvert"`
   et reste visible ; le contrôle n'accepte ce marqueur que dans les fichiers
   qu'il liste avec leur raison.
4. **Ce que le serveur masque se dit.** Le lien d'espace d'un animateur
   s'affiche « Non communiqué en lecture seule » ; Fichiers dit en une phrase
   que les fichiers bruts restent aux organisateurs et renvoie aux PDF de
   Diffuser › Documents, sans proposer d'export que le serveur refuserait.
5. **Un contrôle automatique liste les commandes sans marqueur.**
   `npm run lecture-seule-check`, joué par la CI, lit chaque commande des
   écrans de l'organisateur : un libellé qui commence par un verbe d'écriture,
   ou un clic qui télécharge une donnée brute, sans marqueur fait échouer le
   build. Les exceptions sont argumentées dans le script.
6. **`@ExportForLecteur` sur un `GET` d'archive.** Une archive rendue depuis le
   plan enregistré et qui ne contient que des PDF ou des ICS porte
   `@ExportForLecteur` : `RoutesLecteurStructuralTest` exige alors qu'elle ne
   produise qu'un rendu et la soustrait à la règle des données brutes. Les
   feuilles et l'archive des plannings individuels redeviennent téléchargeables
   par un lecteur.

Le serveur reste l'autorité : rien de ce qui précède n'ouvre ni ne ferme une
route, l'écran ne fait que refléter le refus que `LecteurFilter` opposerait.

## Alternatives écartées

- **Griser au lieu de masquer** : un bouton grisé demande une phrase pour dire
  pourquoi, écran par écran ; masquer avec un bandeau qui explique tient en une
  règle.
- **Classer les commandes par leur appel à l'API** : suivre un clic jusqu'à la
  requête qu'il envoie traverse services et magasins ; le verbe du libellé est
  un critère lisible, et ses angles morts se ferment en ajoutant un verbe.
- **Une liste des commandes ouvertes au lecteur** : elle grandirait à chaque
  écran ; marquer ce qui écrit garde la règle de l'ADR 0099 — tout ce qui n'est
  pas une lecture est refusé.

## Conséquences

- Un lecteur ne peut déclencher aucun refus du serveur en cliquant, aux angles
  morts du contrôle près : un libellé calculé dans le code ou un verbe absent
  de la liste échappent à la lecture du gabarit.
- Une nouvelle commande qui écrit sans marqueur fait échouer la CI.
