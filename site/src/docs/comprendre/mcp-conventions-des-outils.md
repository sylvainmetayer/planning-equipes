# Les règles que suit tout outil MCP

> **En bref**
>
> - Ce que doit respecter tout outil MCP, existant ou à ajouter : désigner l'édition, faire revenir un refus métier lisible, déclarer ses hints et son nom, dire ce qu'il advient d'une écriture pendant un calcul, respecter la phase de l'édition, signaler un courriel sortant.
> - À lire avant d'ajouter ou de renommer un outil : chaque règle est tenue par un test structurel, un outil ajouté plus tard ne peut pas y échapper par omission.
> - Invariants : `X-Edition-Id` n'a aucun effet sur `/mcp` (l'argument `edition` est obligatoire), aucun refus ne nomme un animateur, et on ne transforme jamais un refus pendant un calcul en simple avertissement.

Vous savez ce que doit respecter un outil MCP, existant ou à ajouter : désigner l'édition, faire revenir un refus métier lisible, déclarer ses hints et son nom, dire ce qu'il advient d'une écriture pendant un calcul, respecter la phase de l'édition, signaler un courriel sortant. Chaque règle est tenue par un test structurel : un outil ajouté plus tard ne peut pas y échapper par omission.

## Désigner l'édition par argument

Une requête MCP n'est pas une requête JAX-RS : **`X-Edition-Id` n'a aucun effet sur `/mcp`**. Chaque outil qui travaille dans une édition porte un argument `edition` (id ou nom, l'id étant essayé d'abord : un nom d'édition de la forme `E` suivi d'un nombre est donc refusé à la création et au renommage). Il est **obligatoire** ([ADR 0072](repo:docs/decisions/0072-une-seule-edition-active.md)) : omis, l'appel est refusé (`EDITION_REQUISE`), et une édition inconnue aussi (`EDITION_INCONNUE`, avec la liste des éditions), plutôt que d'écrire dans une édition que personne n'a nommée.

`@EditionArg` marque l'argument porteur, `@EditionCiblee` se pose sur la **classe** d'outils (un outil ajouté en hérite), `EditionCibleeInterceptor` lie l'édition autour de l'appel. `McpEditionStructurelleTest` échoue sur tout `@Tool` qui travaille dans une édition sans permettre de la désigner ; tout autre outil sans édition est `@InstanceOnlyTool` (réservé à l'administrateur) ou justifié dans le test. Les lancements de solveur capturent l'édition **à la soumission**, et une section `edition:` dans un YAML importé prime sur l'argument.

> **Piège d'auto-invocation.** Un outil d'écriture qui en appelle un autre sur `this` repasse par l'intercepteur du second, qui journalise l'action une deuxième fois. Passez par un helper privé.

Une seule édition est **active** ; elle seule publie, envoie des courriels et ouvre l'espace animateur, le flux ICS et l'affichage mural. `lister_editions` la signale (aucune entre deux événements), `modifier_edition` la change.

## Faire revenir un refus métier

Sans traitement, un `BusinessError` repart en erreur JSON-RPC générique (« Internal error ») : la phrase du refus est perdue et l'assistant réessaie à l'identique. `RefusMetierInterceptor`, pendant MCP de `api/BusinessErrorMapper`, le fait revenir comme résultat d'outil en erreur (`isError`) portant sa phrase. **Seul un refus délibéré passe par là** : un `IllegalArgumentException` involontaire ou une panne de base gardent leur « Internal error » et leur alerte. Il se lie aux classes d'outils par `@RefusMetier` (à côté de `@EditionCiblee` et `@Journalise`, trois questions différentes), **en dehors** de `EditionCibleeInterceptor` pour que le refus d'une édition inconnue arrive aussi ; `McpRefusMetierStructurelleTest` échoue sur une classe qui l'oublie.

**La phrase traverse telle quelle, ce qui n'est sûr que parce qu'aucun refus ne nomme quelqu'un** : `McpRefusMetierStructurelleTest` échoue sur un `BusinessError` construit à partir du nom, du prénom, de la date de naissance ou de l'adresse d'un animateur. Désignez toujours un animateur par son id dans un message de refus.

## Déclarer les hints et le nom

Les quatre *hints* de la spécification MCP sont déclarés sur **tous** les outils, car leurs défauts (`destructiveHint = true`, `openWorldHint = true`) feraient annoncer un `lister_stands` comme un appel destructif vers l'extérieur.

| Hint | Valeur |
| --- | --- |
| `readOnlyHint` | vrai pour les outils qui ne font que lire |
| `destructiveHint` | vrai pour les suppressions, imports, restaurations et résolutions, qui remplacent le plan enregistré |
| `idempotentHint` | vrai quand rappeler l'outil avec les mêmes arguments ne change plus rien |
| `openWorldHint` | vrai pour les seuls outils qui envoient du courriel |

`McpAnnotationsStructurelleTest` dérive les hints attendus du **préfixe du nom** (`lister_`, `consulter_`, `analyser_`… en lecture ; `supprimer_`, `importer_`, `lancer_calcul`… destructifs ; `creer_`, `modifier_`… non destructifs) : un `supprimer_stand` en lecture seule échoue, un nom non classable aussi. Les outils sortants sont **énumérés** dans le test, jamais déduits : un envoi est une décision relue.

Chaque outil et chaque prompt porte son nom publié en toutes lettres (`@Tool(name = "lister_stands", …)` sur la méthode `listStands`) : renommer la méthode ne renomme jamais l'outil pour les clients branchés. `McpToolNamesTest` échoue sur un `@Tool` ou un `@Prompt` sans `name` explicite.

## Une plage de journées est un argument

Relire ou figer plusieurs journées n'est pas un autre verbe : `modifier_etat_journee` prend un argument `jusqua` et applique l'état demandé à toutes les journées de `jour` à `jusqua`, chacune par les règles d'une journée seule. Les journées dont un prérequis est connu pour manqué sont passées sauf `inclureNonPrets`. La réponse gagne une clé `lot` (posées, déjà dans cet état, refusées, passées, jour par jour) ; sans `jusqua`, elle ne change pas. Le journal garde une seule ligne pour la plage ([ADR 0127](repo:docs/decisions/0127-un-outil-mcp-par-objet-et-par-verbe.md)).

## Nommer un outil

Le nom d'un outil est `<verbe>_<objet>`, le verbe étant pris dans un ensemble fermé : `lister`, `consulter`, `analyser`, `diagnostiquer`, `comparer`, `simuler`, `previsualiser` pour lire ; `creer`, `modifier`, `activer`, `desactiver`, `verrouiller`, `appliquer`, `arreter`, `publier`, `envoyer` pour écrire ; `supprimer`, `deverrouiller`, `lancer`, `importer`, `restaurer` pour écraser ou effacer ; `exporter`. Un outil de réglages à sections se scinde en un outil de lecture et un d'écriture, chacun avec un argument `section`. Un même objet n'a qu'un outil par verbe : ce qui distinguait deux outils voisins devient un argument, sauf un envoi de courriel, qui garde son outil ([ADR 0127](repo:docs/decisions/0127-un-outil-mcp-par-objet-et-par-verbe.md)). `src/main/resources/mcp-renommages.tsv` dit, pour chaque nom publié en 3.1.0, son nom courant ou `retiré` ; la 4.x publiait encore les anciens noms à côté des nouveaux, la 5.0 ne publie plus que les noms courants. `McpRenommageTest` refuse un nom sans ligne, un outil courant hors convention (seuls `verrouiller` et `deverrouiller` se passent d'objet, [ADR 0109](repo:docs/decisions/0109-trois-types-de-verrou.md)), un ancien nom encore publié, et une [table des anciens noms](mcp-outils.md#anciens-noms-doutils) qui ne suit plus le fichier.

## Écrire pendant qu'un calcul tient l'édition

L'atterrissage d'un calcul réécrit les places et reprend les stands, créneaux et animateurs de son problème : une écriture faite entre-temps serait défaite. Chaque outil d'écriture a donc une réponse à « et si un calcul tient l'édition ? », et `McpWarnsWhileSolvingStructuralTest` fait échouer le build sur un outil qui n'en a pas (il relit aussi que la méthode de service d'un outil refusé porte `@RefusedWhileSolving`). Les trois listes sont disjointes et exhaustives.

| Pendant un calcul de l'édition | Outils | Ce que reçoit l'assistant |
| --- | --- | --- |
| **Refusé** | animateurs, stands, horaires, créneaux (modification, suppression, récurrents, dérivés), matérialisation des gabarits, consignes, `modifier_affectation`, `modifier_demande_echange`, `modifier_etat_journee`, restauration, imports, réinitialisation | le refus (`409` côté REST) avec le job en cause nommé |
| **Accepté, averti** (`@WarnsWhileSolving`) | typologies, emplacements, contraintes ad hoc, paramètres légaux, verrouillages, activation et poids des contraintes, création d'un stand, d'un animateur ou d'un créneau | la réponse habituelle, avec **`RESOLUTION_EN_COURS`** dans `avertissements` |
| **Sans rapport** | solveur, éditions, phase, publications et envois, préréglages de consigne, instantanés, paramètres de notification et de sauvegarde | la réponse habituelle ; chaque exclusion porte son motif dans le test |

`RESOLUTION_EN_COURS` veut dire : **enregistré**, mais le calcul en cours a lu le référentiel et le plan à son démarrage et ne verra pas cette écriture ; relancez un calcul ensuite. `consulter_calcul` nomme le job et porte `feasibleAtSeconds` (secondes écoulées quand son plan est devenu faisable, `null` sinon) : l'assistant peut proposer d'arrêter là, `arreter_calcul` gardant le meilleur plan atteint. Relire ou figer une journée est refusé pendant un calcul ([décision 0132](repo:docs/decisions/0132-l-etat-d-une-journee-ne-change-pas-pendant-un-calcul.md)). Un calcul d'une autre édition ou seulement en file ne compte pas. **Ne transformez jamais un refus en avertissement** : il protège contre la résurrection de données par l'atterrissage ; les écrans verrouillent ces saisies, un assistant sans écran n'a que l'avertissement.

## Respecter la phase de l'édition

La phase de l'édition décide quelles familles du référentiel sont figées (`STANDS`, `CRENEAUX`, `TYPOLOGIES_EMPLACEMENTS`, `COMPETENCES`, [ADR 0115](repo:docs/decisions/0115-la-phase-de-l-edition-remplace-le-gel.md)) ; `consulter_edition` le dit dans son bloc `gel`. `modifier_phase_edition` la change : `phase` (`PREPARATION`, `CALCUL`, `PUBLIEE`, `TERMINEE`, retour en arrière compris) ou `structure` (`DEBLOQUER` ou `REFIGER`, en `PUBLIEE` seulement), jamais les deux. Il remplace les deux outils du gel de la 3.x (renvoyés vers lui par le tableau des [anciens noms](mcp-outils.md)) ; l'outil est « sans rapport » avec un calcul, une phase ne changeant aucune donnée qu'un calcul lit.

Le refus d'une écriture figée est posé sur les services : `modifier_stand` qui change un effectif, `supprimer_creneaux`, `creer_typologie` ou `modifier_animateur` qui change des compétences reviennent en refus métier, avec la phrase qui nomme les familles figées et dit comment les rouvrir ; `modifier_stand` qui ne touche que le nom, ou `appliquer_consigne`, passent. Ne rouvrez le référentiel que sur demande explicite : après une publication, toute retouche fait bouger des plannings déjà envoyés.

## Signaler un courriel sortant

Quatre outils font sortir un courriel et sont les seuls à s'annoncer `openWorldHint = true` : `publier_planning` (toute la liste), `envoyer_planning_animateur` (une personne), `envoyer_relance_animateurs` (les silencieux désignés), et `modifier_collecte_disponibilites` lorsqu'il prévient les animateurs. Chacun a son verbe : un envoi n'est jamais un `mode` d'un autre outil, pour qu'un argument oublié n'écrive pas à toute l'équipe. Ils sont refusés sur une édition inactive (`409 EDITION_INACTIVE`), et `ActiveEditionEmissionStructuralTest` échoue sur un outil sortant ni gardé ni argumenté.

`publier_planning` capture d'abord l'instantané publié puis écrit aux gens : un envoi qui échoue à mi-chemin laisse un plan publié cohérent et la trace de qui a été manqué (`consulter_publication`, vue `destinataires`, par id). `envoyer_relance_animateurs` suit la règle de la relance de nuit : **une seule relance par personne et par publication**.

## Là où un outil diffère du REST

L'assistant nomme des ids qu'il a pu inventer, ne voit pas de bouton grisé et lit un résultat vide comme un succès, d'où des écarts volontaires.

| Outil | Écart avec le REST | Raison |
| --- | --- | --- |
| `modifier_animateur` | fusionne au lieu de remplacer | l'assistant ne lit pas l'identité qu'il faudrait renvoyer |
| `modifier_stand`, `modifier_animateur`, `modifier_creneau`, `modifier_emplacement`, `modifier_typologie` | `modifieLe` facultatif | la fusion relit la fiche juste avant d'écrire : sans l'argument, le contrôle de modification concurrente ne dit rien ; passez la valeur lue plus tôt pour être refusé si la fiche a bougé |
| `modifier_affectation` | refuse un animateur que le siège ne peut pas accueillir : scoré sur le plan enregistré, rejeté s'il dégrade le score dur ou crée un écart dur sur le siège ([ADR 0046](repo:docs/decisions/0046-un-placement-intenable-est-dit-avant-le-calcul.md)) | l'écran ne propose qu'un candidat déjà scoré |
| `verrouiller` | rend `{ verrouillage, avertissements }` ; `VERROUILLAGE_SUR_VIOLATION_DURE` dit que les places figées cassent déjà une règle dure | le verrou fige sans exempter : qui enchaîne sur `lancer_calcul` doit savoir d'où viendra le score dur négatif |
| `simuler_affectation`, `modifier_affectation` | un seul outil pour les trois gestes de « Remplacer » du panneau du siège, la cible étant un poste ou une personne | le serveur choisit le geste puis refuse ce qui casserait une règle dure |
| `lancer_calcul` | repart du plan enregistré par défaut ; `deZero` demande le départ à froid | relancer « pour voir » détruirait sinon en silence la qualité atteinte |
| `lancer_calcul` | argument `distant`, et `calculDistant` dans `consulter_calcul` | avec une machine de calcul ([ADR 0086](repo:docs/decisions/0086-le-calcul-deporte-un-worker-sans-conteneur-et-un-crochet.md)), `true` y envoie la recherche, `false` la garde sur place, absent suit l'instance. `calculDistant` vaut `PREPARING` puis `SOLVING`. Un calcul distant qui échoue finit `FAILED` avec son motif : relancez avec `distant=false` |
| `lancer_calcul`, `lancer_correction` | pendant l'événement, les places des créneaux commencés sont reprises du plan enregistré et épinglées ; un job dont toutes les places sont passées finit `FAILED` (« Rien à planifier… ») ([ADR 0044](repo:docs/decisions/0044-le-passe-est-fige.md)) | un assistant ne réécrit pas hier plus que l'écran, et un plan vide à zéro dur se lirait comme un succès |
| `consulter_calcul` | sans `jobId` ni job actif, répond `IDLE` ; un `jobId` inconnu est refusé | un outil qui ne renvoie rien ne s'encode pas |

Les calculs lancés par `lancer_calcul` et `lancer_correction` passent par les soumissions **rejouables** du `SolverJobService`, comme les écrans : le problème est construit au démarrage du job, non à l'appel, d'où la mise en file (`enFile`, sans quoi un solveur occupé refuse) et la fraîcheur d'une écriture faite pendant l'attente ; la file est en mémoire, un redémarrage la perd. Le budget suit [le calcul](api-calcul.md) : sans `secondes`, l'instance fixe la durée et l'arrêt sur plateau (`consulter_parametres`, section `calcul`, en lecture seule) ; au-dessus de son plafond, un `secondes` est refusé par une phrase qui le cite.
