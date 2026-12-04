# Consignes, publication et gel : ce que l'API garantit

> **En bref**
>
> - Ce que l'API garantit pour poser, simuler et lever une consigne, prévisualiser puis publier un plan sans prévenir tout le monde, lire qui a reçu quelle version et qui a confirmé, et ce que la phase de l'édition fige.
> - À lire avant d'écrire un client de publication ou de consigne : l'aperçu vaut validation complète sans écriture, et publier n'écrit qu'aux personnes dont l'emploi du temps a changé, comptées par personne.
> - Piège : lever une consigne supprime les créneaux qu'elle avait ajoutés, sièges compris, et une écriture refusée par une famille figée (`REFERENTIEL_FIGE`) se distingue d'une écriture périmée par son seul `code`, tous deux en `409`.

Vous saurez poser, simuler et lever une consigne, prévisualiser puis publier un plan sans prévenir tout le monde, lire qui a reçu quelle version et qui a confirmé, déclarer la phase de l'édition, qui fige le référentiel, et lire ce qui a bougé sur une journée. Le schéma donne la forme des appels ; voici ce qu'il ne dit pas.

## Consignes

Une consigne ferme une bande horaire pour **tous** les stands d'une date et rouvre ceux qu'on nomme sur des fenêtres de compensation ([horaires et consignes](horaires-et-fenetres-des-stands.md), [ADR 0043](repo:docs/decisions/0043-consigne-d-edition-fermer-une-bande-sans-rien-detruire.md)).

![Préremplir, simuler, poser et lever une consigne](repo:docs/diagrammes/consigne.svg)

<sub>Source : [`diagrammes/consigne.puml`](repo:docs/diagrammes/consigne.puml).</sub>

**Jours à venir seulement.** Poser, modifier et lever refusent (`400`) une date qui n'est pas strictement après « aujourd'hui », celui de l'horloge du jour J (la date figée par `/api/horloge` en développement, démonstration et recette). `GET /api/consignes` renvoie `aujourdhui` pour que l'écran calcule la même frontière.

**Une même requête pose, remplace ou prolonge.** `POST /api/consignes` prend des dates : une date libre reçoit la consigne, une date déjà sous consigne la voit **remplacée en place** (`dejaSousConsigne` dans l'aperçu), et prolonger une alerte est le même appel avec des dates en plus. Les dates d'une requête s'écrivent en **une seule transaction**. Les heures s'acceptent en `HH:mm` ; une fin absente ou à `00:00` se lit « jusqu'à minuit » et **s'enregistre comme fin ouverte** (`00:00` écrit, `null` relu, partout pareil).

**L'aperçu vaut validation complète, sans écriture.** `POST /api/consignes/apercu` rejoue toute la validation (bande, motif, fenêtres, stands connus, effectifs sous le maximum du stand, un stand par fenêtre) et rend une ligne par date : sièges et minutes avant et après, créneaux à ajouter et à retirer, stands entrants et sortants, mineurs et majeurs disponibles, validation retirée, verrous et règles ad hoc qui nomment une vacation de la bande, personnes assises dans la bande. `POST /api/consignes` renvoie ce même aperçu, calculé **avant** l'écriture (ensuite, plus rien ne distingue les créneaux ajoutés de la grille nominale). `creneauxDuJour` évite de lire une date sans grille comme une date que la consigne a vidée. L'effectif est celui de **l'ouverture**, non du stand : un stand rouvert le matin à 2 et le soir à 7 porte deux ouvertures ; absent, il hérite du plus fort effectif que le stand perd dans la bande, sinon de son minimum.

**La présélection écarte sans interdire.** `POST /api/consignes/preselection` propose cochés les stands qui perdent des minutes dans la bande. Un stand aux horaires posés à la main ce jour-là (`exceptionDatee`, avec son `motif`) est écarté mais reste cochable : la consigne ne contredit pas en silence une décision prise.

**Lever supprime les créneaux ajoutés, sièges compris** : c'est la seule suppression de la fonctionnalité, et elle est annoncée. `POST /api/consignes/levee/apercu` nomme les vacations qui partent et compte les personnes assises, et la publication suivante les dit « retirées ». Il avertit aussi quand les journées figées vident la semaine ([ADR 0089](repo:docs/decisions/0089-la-levee-avertit-quand-les-journees-figees-vident-la-semaine.md)) : quand la levée ajoute des minutes-siège et qu'au moins un animateur disponible ce jour-là tient déjà un siège figé sur chacun des six autres jours de sa semaine ISO, il compte ces gens (`animateursSansJourLibre`), nomme les journées `JOUR` à rouvrir (`joursADeverrouiller`) et dit combien elles en libèrent (`animateursLiberes`) : un avertissement, jamais un refus, sans nommer personne.

**Poser ou lever retire la validation de relecture** des journées touchées, verrou ou non, là où un calcul la conserve sur une journée verrouillée ([ADR 0039](repo:docs/decisions/0039-validation-de-relecture-distincte-du-verrou.md)) : un verrou fige des sièges, et ceux de la bande n'existent plus (`validationRetiree`).

### Ce que la consigne emporte avec elle

- **`POST /api/planning/reset` efface aussi les consignes et les préréglages** de l'édition ; l'export et l'import de base les emportent.
- **Les préréglages sont copiés à la duplication d'édition, les consignes non** : un préréglage (« Plan canicule ») décrit la forme de l'événement, une consigne appartient aux jours d'une édition. Le nom du préréglage porté par une consigne est un nom, non une clé : supprimer le préréglage ne réécrit pas l'histoire. Son `id` est facultatif à la création (`POST /api/consignes/prereglages`).
- **Le motif atteint la personne dont la bande vide la journée** : les lignes « journées aux horaires modifiés » du courriel de publication sont lues sur les dates où la personne tient un siège dans le plan publié **ou dans celui qu'il remplace** ; l'espace animateur et le PDF individuel portent le motif sur ses jours de repos aussi.

### Des fenêtres repas propres à la consigne

Une consigne, la demande et le préréglage peuvent porter leur `repas` : `midiDebut`/`midiFin`, `soirDebut`/`soirFin`, `coupureMinutes`, `justification`. Chaque champ absent garde la valeur de l'édition. Une fenêtre se donne avec ses deux bornes ou aucune, et **doit contenir la coupure** : un soir 19h-19h30 sous une coupure de 60 min est refusé (`400`), car le solveur écarte une fenêtre trop courte comme intenable et la date n'aurait plus aucune règle. La `justification`, en termes métier, est obligatoire dès qu'un champ est renseigné (`400` sinon) et s'affiche à côté de la journée. La surcharge est **datée par construction** : elle ne gouverne que la date de la consigne (solveur, écrans Pauses, Besoin et Intendance, contrôle de grille) et part avec elle à la levée ; `GET /api/parametres/legal` ne bouge jamais. Seules les fenêtres repas se surchargent : les plafonds légaux restent hors d'atteinte d'une consigne.

## Publication

`GET /api/planning/publication` dit qui serait prévenu et ce qu'il lirait, sans rien envoyer ; `POST /api/planning/publication` publie.

![Aperçu puis publication du planning](repo:docs/diagrammes/publication.svg)

<sub>Source : [`diagrammes/publication.puml`](repo:docs/diagrammes/publication.puml).</sub>

Publier marque le plan de travail comme **le plan communiqué** et n'écrit qu'aux personnes dont l'emploi du temps a changé depuis la dernière publication. Le décompte est **par personne** : renommer un stand ne réveille personne, échanger deux vacations réveille exactement deux personnes. Chaque destinataire arrive avec les phrases exactes de son courriel (`changements`), que l'administrateur relit avant tout envoi ([ADR 0011](repo:docs/decisions/0011-publier-plutot-qu-envoyer-a-tous.md)). Le seul garde-fou est de concurrence : publier pendant un calcul figerait un plan sur le point d'être réécrit, d'où `409`.

`premiereDiffusion` distingue quelqu'un à qui rien n'a jamais été envoyé : son planning entier est la nouvelle. Tant que `jamaisPublie` vaut `true`, **l'espace animateur est vide**. Un envoi qui échoue **ne revient pas** dans le décompte suivant, car le compteur mesure ce qui a changé, non ce qui a été délivré : le rapport nomme les manqués, et `POST /api/planning/envoi/animateur/{animateurId}` est le rattrapage (il renvoie le plan **publié**, `400` tant que rien ne l'a été).

### Deux registres d'envoi

Chaque envoi, d'une publication ou d'un renvoi, laisse son état dans `envoi_planning`, des dates et des états seulement (`ENVOYE`, `ECHEC`, `SANS_EMAIL`, `EXCLU`), jamais de contenu, avec sur un échec une cause courte (`ADRESSE_REFUSEE`, `BOITE_PLEINE`, `SERVEUR_INJOIGNABLE`, `AUTRE`) plutôt que le message du serveur, qui cite l'adresse. L'aperçu en tire `envoisEnEchec` (les personnes dont le **dernier** envoi a échoué), et `GET /api/editions/courant/etat` ne dit plus « fait » sur la ligne de publication tant qu'il en reste.

| Registre | Question | Où il se lit |
| --- | --- | --- |
| `envoi_planning` | quelle version a-t-il reçue ? | l'écran Diffuser |
| `envoi_mail` | a-t-il pu être joint ? | la page Animateurs |

`envoi_mail` garde le résultat de **tout** courriel adressé à un animateur, écrit au point de sortie unique, avec une catégorie lue sur le code SMTP : `RELAIS_INJOIGNABLE`, `AUTHENTIFICATION`, `ADRESSE_REFUSEE`, `TEMPORAIRE`, `AUTRE` (un code étendu l'emporte, et seul un `5.1.x` désigne le destinataire : un `553 5.7.1` est l'expéditeur refusé). On le lit par `dernierEnvoi` dans `GET /api/animateurs/confirmations`, sans jamais le mêler au statut de confirmation, et par `echecsEnvoi` dans la synthèse. `ENVOYE` veut dire « remis au relais », rien de plus, et rien du tout sous `MAIL_MOCK=true`, que `GET /api/config` dit (`mailMock`) pour que l'écran écrive « simulé ».

`GET /api/planning/publication/etat` rend **qui a reçu quelle version**, une ligne par animateur de l'édition : la version annoncée (`version.numero`), le dernier envoi (`envoi`), le rappel de la veille et la relance lus dans `notification_planifiee`, l'accusé de réception, `aPrevenir`, `differe` et `joursAPrevenir`. Rien n'y est recalculé : chaque colonne lit le magasin qui répond déjà à sa question.

### Publier pour quelques personnes

`{"cibles": ["id", …]}` restreint une publication aux personnes nommées (« Prévenir les 2 personnes » après un échange accepté, ou un remplacement le jour J). Tous les autres concernés sont **différés** ([ADR 0047](repo:docs/decisions/0047-differer-le-message-d-une-personne-sans-la-perdre-de-vue.md)) : la capture reste globale, leur repère ne bouge pas, ils reviennent au décompte suivant, `reporte` valant `true` sur leur ligne d'aperçu, avec l'écart cumulé depuis ce qu'ils ont reçu (`animateur.plan_notifie_id`). Des cibles qui ne nomment aucun concerné : `409`.

### Le corps du POST

Le `POST` prend un corps JSON `{"cibles": ["id", …]}` et exige `Content-Type: application/json` (la liste est de longueur libre et un id vient du client : ni un séparateur ni une URL n'est sûr). Un corps vide, ou sans `cibles`, publie pour toutes les personnes concernées. Le champ `exclusions` de la 3.x a disparu : un client qui l'envoie encore est **refusé** en `400`, le message nommant la clé, et personne n'est prévenu ; la réponse ne porte plus `avertissements` depuis la 5.0. L'alerte `EXCLUSION_PUBLICATION_RETIREE` de l'accueil se referme, personne par personne, quand une publication a réellement prévenu cette personne.

Chaque ligne d'aperçu porte de quoi trier sans lire de français : `ajouts`, `retraits`, `deplacements`, `mineur` (la même vacation, sur le même stand, glissée d'un quart d'heure au plus, sans décision d'échange en attente : un critère de lecture, jamais une exclusion automatique, car ne pas prévenir quelqu'un est un acte) et `jours`, les dates de ses changements, même règle que `ChangementsJourneeService` : le filtre par jour de Diffuser et les changements d'une journée comptent les mêmes personnes.

### La trace des destinataires

`GET /api/planning/publication/export` rend la liste de l'aperçu en CSV. `GET /api/planning/publication/destinataires` rend la trace : qui a été prévenu de quoi et quand, y compris ceux qu'on n'a pas pu joindre (`SANS_EMAIL`, `ECHEC`) ; sans paramètre, celle de la dernière publication. Elle range séparément `changements` (l'emploi du temps) et `demandes` (les échanges) : une phrase d'emploi du temps dit ce qui a été annoncé et le dira toujours, alors que « votre demande est en attente » cesse d'être vraie dès que l'organisation tranche.

L'espace animateur est un second lecteur de cette trace : `GET /api/espace-animateur/{jeton}` renvoie dans `changements` les phrases de la dernière ligne qui concerne le porteur du jeton (son emploi du temps seulement) avec `changementsLe`. Elles ne sont jamais recalculées : un stand renommé depuis ne réécrit pas ce qui a été annoncé. La ligne est servie quel que soit le sort de l'envoi : sans adresse ou après un échec, l'espace est le seul endroit où ces phrases existent encore. Une première diffusion renvoie une liste vide. **Une décision d'échange n'est pas annoncée au moment où elle est prise** mais par la publication qui la porte : accepter un échange change le plan de travail, pas le plan publié.

## Les changements d'une journée

`GET /api/journees/{jour}/changements?reference=publication|resolution` dit ce qui a bougé sur une journée, lu deux fois sur les mêmes faits : par siège (stand, heures, titulaire avant et après : `nouveau`, `retiré`, `remplacé`, `horaires modifiés`) et par animateur, dans les phrases de la publication. La seconde lecture **est** le diff de publication filtré sur la date : l'onglet Journée et l'écran Publication ne racontent pas deux histoires. Il est calculé sans le cadre de première diffusion. La lecture par siège apparie sur la clé naturelle (stand, jour, heures) ; les sièges d'une même case sont interchangeables. Une personne **gardée sur son stand à d'autres heures** (un créneau rogné par une consigne) est une ligne `HORAIRES` (`heureDebutAvant`/`heureFinAvant` portent la référence), comptée dans `horairesModifies`, non un retrait plus un siège nouveau ; deux sièges rognés sur un même stand restent deux retraits et deux nouveaux.

Deux références, et **aucune n'est inventée** : `publication` compare au dernier instantané publié ; `resolution` compare à l'instantané automatique pris juste avant la dernière résolution **effective**, celle qui a réellement remplacé le plan (`snapshot_avant_solve_id`). Un calcul interrompu ou refusé sur son problème ne déplace pas la référence, sinon l'onglet comparerait le plan à lui-même ; une restauration ou un import entre deux calculs non plus : ce qu'ils ont changé se lit comme changé depuis le calcul.

La purge des instantanés automatiques épargne celui que la référence désigne ; une suppression à la main ramène à « rien à comparer ». Sans paramètre, la publication quand il y en a une, le calcul sinon (`reference` dit laquelle). Sans référence, la réponse porte `referenceDisponible: false` et des compteurs à zéro : « rien à comparer » n'est pas « aucun changement ». Une journée que la grille ne porte pas répond vide, pas `404`. C'est une lecture, sans trace au journal ; `comparer_journee` rend la même chose par ids.

## Accusé de réception

`POST /api/espace-animateur/{jeton}/confirmation` (« j'ai lu et je serai là ») est la seule chose que l'espace écrit à propos du planning lui-même. Cliquer deux fois répond `200` avec la **première** date ; confirmer avant toute publication répond `409`. `GET /api/animateurs/confirmations` rend une ligne par animateur, `NON_VU` compris, et `GET /api/animateurs/confirmations/synthese` trois nombres (confirmés, relancés, silencieux) parmi les personnes qui ont un poste sur le plan publié, avec la date de cette publication.

| Statut | Ce qu'il dit |
| --- | --- |
| `NON_VU` | rien n'est revenu : personne n'a encore été interrogé, ou le plan a bougé depuis |
| `CONFIRME` | le bouton a été cliqué, avec la date |
| `RELANCE` | une relance est partie, de nuit ou à la main, et reste sans réponse |

L'absence de ligne en base **vaut** `NON_VU` : la remise à zéro est une suppression, il n'y a jamais deux façons d'écrire « n'a pas répondu ». `affecte` distingue quelqu'un sans poste dans le plan publié : on ne lui a rien demandé, la colonne ne le compte pas parmi les gens à relancer. **Republier ne remet à `NON_VU` que les personnes dont l'emploi du temps a réellement changé** (`PublicationDiffService`) : redemander à quelqu'un prévenu d'une seule décision d'échange ferait du bouton un réflexe.

### Une relance ne part jamais deux fois

`POST /api/animateurs/relances` (corps `{ "animateurIds": […] }`) envoie le rappel de confirmation sans attendre la nuit, même texte, et **réserve la même clé** que le job nocturne (`animateurId|date de publication`) dans le journal des envois planifiés, avant de faire partir le courriel : quelqu'un relancé à la main n'est pas relancé la nuit suivante, et quelqu'un que la nuit a déjà écrit est rendu dans `dejaRelancesPourCettePublication`. La clé porte la date de la dernière publication : elle change pour tout le monde à chaque republication ; c'est le statut qui ferme cette porte-là (une personne déjà `RELANCE` est refusée, seule une republication qui bouge son emploi du temps la remet à `NON_VU`). Le compte rendu ne porte que des ids : `envoyes`, `dejaConfirmes`, `sansEmail`, `dejaRelancesPourCettePublication`, `echecs`, `sansPoste`. Un envoi échoué est **compté**, non avalé, et laisse une alerte à l'accueil ; une fiche sans adresse aussi. La route répond `400` tant que rien n'a jamais été publié, ou si un id ne désigne personne : alors rien ne part, pas même aux ids valides qui le précédaient.

## Phase de l'édition et gel du référentiel

La phase de l'édition décide quelles familles du référentiel sont figées ([ADR 0115](repo:docs/decisions/0115-la-phase-de-l-edition-remplace-le-gel.md)) : elle se lit dans `GET /api/editions/courant` (`phase`, `phaseDepuis`, `structureDebloquee`) et se déclare par `PUT /api/editions/courant/phase` (`{ "phase": "CALCUL" }`), retour en arrière compris ; déclarer la phase où l'on est ne change pas sa date. La publication fait passer l'édition en `PUBLIEE` d'elle-même. En `PUBLIEE` seulement, `PUT /api/editions/courant/deblocage-structure` rouvre la structure et `DELETE` la refige (`409` ailleurs) ; entrer dans une phase et publier refigent une structure débloquée. `GET /api/editions/courant/gel` liste l'état des quatre familles. Figer ou rouvrir **une** famille n'existe plus : les routes d'écriture du gel de la 3.x ont quitté l'API en 5.0, et la phase fige ou rouvre les quatre ensemble.

Une écriture qu'une famille figée couvre est refusée en **`409`**, comme une écriture périmée ; on les distingue par le `code` : `MODIFICATION_CONCURRENTE` appelle « recharger ou écraser », `REFERENTIEL_FIGE` « changer de phase ou débloquer la structure » et porte `familles` ([les conventions](api-conventions.md#lire-un-refus)). Trois conséquences ne se lisent pas dans le schéma :

- **le refus porte sur le champ, non sur la route** : un `PUT /api/stands/{id}` qui ne change que le nom passe sous un gel des stands, le même `PUT` qui change un effectif est refusé, par comparaison avec la fiche stockée (l'édition en lot refuse exactement les lignes qu'elle modifie) ;
- **un fichier est refusé en entier**, avant la première ligne : l'import d'animateurs dès qu'il change les compétences d'une personne déjà inscrite ;
- **ce qui remplace tout est refusé dès qu'une famille quelconque est figée** : l'import de scénario, la restauration d'une copie avant vidage, la remise à zéro, et un **calcul dont le client fournit le problème** (`POST /api/solve`, `POST /api/solve/async`), dont l'atterrissage réécrit stands, créneaux et compétences. Un calcul construit par le serveur n'est jamais refusé.

Deux cas restent ouverts. L'import d'un dump SQL n'est pas refusé : il remplace toute la base et restaure la phase que portait chaque édition. Les consignes restent ouvertes aussi, leur écriture de grille ne passant pas par les méthodes que le gel garde.
