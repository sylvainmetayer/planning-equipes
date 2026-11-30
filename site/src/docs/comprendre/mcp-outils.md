# Ce que font les outils du serveur MCP

Vous savez quelles familles d'outils le serveur MCP expose, ce qu'elles lisent ou écrivent, quels prompts et quelles ressources il sert, et ce qui reste hors de portée de l'assistant. Le serveur annonce lui-même la liste exacte des outils (le paquet [`mcp`](repo:src/main/java/dev/sylvain/planning/mcp/) en est la source). Les règles communes sont dans [les règles des outils](mcp-conventions-des-outils.md), la connexion dans [le branchement d'un assistant](mcp-connexion.md).

Partout, un outil qui lit un plan lit le **plan enregistré**, et une personne sort par **id**, jamais par nom, dans une liste triée par id (un ordre alphabétique des noms en dirait encore quelque chose).

## Savoir où en est l'édition

`consulter_edition` est le premier appel utile. Il rend la checklist du cycle que la page d'accueil affiche (référentiels, collecte, ouvertures, besoin, dernière résolution, publication, accusés de réception, foire), chaque ligne avec son statut (`A_FAIRE`, `ATTENTION`, `INFO`, `FAIT`) et les chiffres qui le décident, calculés côté serveur donc identiques pour l'écran et l'assistant. Une résolution en cours s'y lit comme un statut, sans faire échouer l'appel. Il ne contient que des comptes et des dates.

- Le bloc `coherence` compte les anomalies de saisie ; `lister_anomalies_referentiel` en donne le détail (famille, gravité, code, fiche par `objet` et `objetId`), sans la phrase ni la date de l'écran : l'avertissement sur un mineur date sa majorité.
- Le bloc `aTraiter` répond à « que dois-je faire ce matin ? » : déclarations et échanges en attente, journées non relues des sept jours à venir, silencieux à relancer. « Aujourd'hui » est celui de `JourJClock`, date simulée comprise.
- `consulter_planning` dit quand le solveur a tourné pour la dernière fois, `consulter_publication` quand les animateurs ont été prévenus. Seule la seconde décrit ce que les gens ont sous les yeux : un plan calculé ce matin et publié la semaine dernière est, pour eux, celui de la semaine dernière. `consulter_publication` dit aussi qui serait concerné par la prochaine publication, sans rien envoyer.
- `comparer_realise_planifie` rend l'écran du même nom pour chaque stand et chaque journée **écoulée** : sièges publiés, tenus, absences, remplacements, vides, retirés (consigne, créneau supprimé : jamais une absence) ou ajoutés, minutes publiées, réalisées et perdues. Chaque journée est comparée à la publication en vigueur à son premier créneau ; une journée commencée avant toute publication (`lateReference`) n'entre dans aucun total. `nature` vaut `DECLARED` : ce qui a été enregistré, pas un pointage.

## Calculer et corriger le plan

`lancer_calcul` lance le calcul complet depuis le plan en place : verrous et passé figé respectés, tout le reste peut bouger ; `deZero` recommence de zéro et perd la qualité atteinte. `lancer_correction` ne rouvre que les sièges en écart et fige le reste pour ce calcul ; ses `animateurIds`, `jours` et `standIds` rouvrent en plus ce qu'ils désignent, pour ce calcul seulement, et **ne touchent pas aux verrous** (ce qui est figé durablement se pose avec `verrouiller`). `consulter_calcul` suit un calcul (le calcul actif, `IDLE` quand rien ne tourne, `historique` pour l'historique) ; `arreter_calcul` et `supprimer_calcul` l'arrêtent et l'oublient.

`diagnostiquer_plan` ne résout rien : il recalcule le score du plan enregistré. Il rend la **lecture du score** (`lecture`), les mêmes phrases que l'onglet Calculer, écrites par gabarits (règles, jours et nombres, jamais une personne), et pour chaque règle en défaut ses `actions` types (code, geste, explication) ; avec `ecartsDurs`, le message anonymisé de chaque écart dur.

`consulter_planning` lit le plan enregistré sous une `vue` : `etat` (quand il a été calculé, s'il est périmé), `synthese` (par stand et par jour) ou `affectations` (les sièges, filtrés et plafonnés). `analyser_affectation` explique le score d'un siège. Pour retoucher un siège sans relancer le calcul, `simuler_affectation` chiffre un changement sans rien écrire (`mode` `affecter`, `deplacer` ou `candidats`) et `modifier_affectation` l'applique, refusé s'il casse une règle dure, sur un siège **verrouillé** ou dont le créneau est commencé. Deux outils et non un : un assistant qui évalue et applique dans le même appel ne laisse aucune étape où un humain puisse dire non. `modifier_demande_echange` (`decision` `accepter`) est, avec `modifier_affectation`, l'un des deux seuls outils qui écrivent dans le plan sans solveur : il applique l'échange puis le fige par des verrouillages `ANIMATEUR_CRENEAU`. D'où `analyser_impact_echange`, car la prévalidation stockée avec la demande décrit le plan du jour où elle a été envoyée.

`modifier_contrainte` règle une règle pour l'édition, un réglage par appel : `actif`, `poids` (ou `poidsParDefaut`), ou `niveau` d'une règle d'organisation (`OBLIGATOIRE`, `PREFERENCE_FORTE`, `PREFERENCE_NORMALE`, `PREFERENCE_LEGERE` ; une préférence écrit le poids de sa position). `lister_contraintes` donne `niveauReglable` et `niveauChoisi` ; une règle légale, d'affectation, ad hoc, de verrou ou une préférence souple refuse le niveau. L'outil est accepté pendant un calcul et le dit (`RESOLUTION_EN_COURS`). Le réglage se lit dans le journal des actions (filtre « Règles », acteur `ASSISTANT`) avec le nom de la règle et ce qui a changé, sans la valeur ; aucun outil ne relit un historique de pondérations.

## Lire le plan sous différents angles

| Outil | Ce qu'il rend |
| --- | --- |
| `consulter_besoin` | l'onglet Besoin du Diagnostic, sous une `section` : `borne` (défaut), `marge` (`mode` `avant` ou `apres`, refusé hors de cette section), `typologie`, `volumetrie` ou `faisabilite` |
| `simuler_besoin` | les bornes de `consulter_besoin` (section `borne`) sous des hypothèses cumulables — `majeurs`, `mineurs` (négatif : en moins), `standsFermes` (`standId@AAAA-MM-JJ`), `siegesRetires` (le même, ou suivi de `@HH:MM-HH:MM`), `creneauxFusionnes` (`id+idSuivant`) — chacune seule puis toutes ensemble, avec l'écart sur chaque borne et sur la marge ; rien n'est écrit, aucun calcul n'est lancé, au plus vingt hypothèses |
| `consulter_risques` | l'onglet Risques, sous une `section` : `fragilite` (défaut, sans nom ni phrase), `former` (jamais `REFERENT` ; sans plan enregistré, `planPersiste` vaut `false`) ou `tension` |
| `consulter_charge` | le rapport Charge, sous une `vue` : `equite` (défaut ; une colonne que le solveur ne pèse pas est une information, pas un défaut) ou `heures` (`source=persiste` par défaut, `source=publie` refusé tant que rien n'est publié ; `source` est refusé hors de `heures`) |
| `consulter_repas_pauses` | le rapport Repas et pauses, sous une `section` : `pauses` (défaut ; une pause que personne ne peut relayer est un écart dur) ou `enchainements` (`geolocated=false` dit qu'aucun trajet n'était calculable, plutôt qu'une liste vide qui se lirait « tout va bien ») |
| `consulter_placements_possibles` | où placer une personne : les sièges vides du plan enregistré où elle respecte les règles obligatoires, du meilleur gain au moindre, bornés par `plafond` (20 par défaut, 100 au plus) et dits tronqués ; `motif` dit pourquoi la liste est vide ; des identifiants seulement |
| `lister_typologies` | chaque typologie avec ses compteurs et son `etat` (`ORPHELINE`, `FRAGILE`, `INUTILISEE`, `SANS_COMPETENT_INUTILISEE`, `NORMALE`) |
| `analyser_arrivees_groupees` | par groupe et par jour, qui travaille, qui manque, l'écart des arrivées et des départs |
| `comparer_editions` | la vue Éditions de l'écran Comparer deux versions, sans aucun nom : des ids et le nom des champs qui diffèrent, jamais leurs valeurs |

La pause se règle par `consulter_parametres` et `modifier_parametres` (section `legal`) : une seule durée, `dureePauseMinutes` (30 par défaut), refusée sous son plancher d'ordre public de 20 minutes et que rien ne plafonne. Les 30 minutes dues à un mineur s'appliquent à la lecture, pas au réglage : une édition à 25 donne 25 aux majeurs et 30 aux mineurs ([ADR 0048](repo:docs/decisions/0048-une-seule-regle-de-pause.md)). La même section porte `heureDebutSoiree` et `dureeVacationMaxMinutes`.

## Construire la grille et les horaires

Une grille est faite de vacations : un créneau est une vacation, et deux créneaux qui se chevauchent le même jour sont deux relèves décalées, jamais une anomalie ([ADR 0037](repo:docs/decisions/0037-une-grille-est-toujours-des-vacations.md)). Le contrôle (`diagnostiquer_creneaux` en section `controle`, `previsualiser_generateur_creneaux`) signale une vacation au-delà de `dureeVacationMaxMinutes` (6 h par défaut), une vacation que le repos quotidien rend intenable, un doublon, un trou, une date isolée. `diagnostiquer_creneaux`, en section `grille` (le défaut), est le premier appel pour découvrir une édition. `supprimer_creneaux` retire des créneaux avec leurs sièges, par `ids` ou par filtres (dates, heure de début, ou `all=true`), jamais les deux à la fois.

Un seul générateur produit la grille en lot ([ADR 0126](repo:docs/decisions/0126-un-generateur-de-creneaux-unique.md)) : `previsualiser_generateur_creneaux` montre ce qu'il produirait et contrôle la grille obtenue, `appliquer_generateur_creneaux` l'écrit, avec les mêmes arguments et une `source` : `stands` (la grille que les horaires des stands impliquent, en ajout ou, avec `remplacer=true`, à la place de la grille et du plan avec elle), `recurrence` (des fenêtres répétées sur des dates), `gabarits` (le calendrier des gabarits) ou `grille` (lit les gabarits que la grille implique).

Les horaires d'un stand sont un seul objet sous deux formes : son **modèle** (règles récurrentes, ADR 0104) et ses **plages** datées. `lister_stands` les rend sous `horaires` et `plages` (`depliee` : dépliée du modèle ou saisie à la main), pour tous les stands ou un seul (`id`). `creer_horaire_stand` ajoute, selon `forme`, une règle au modèle (`modele` ; une règle identique ne change rien) ou une plage d'un jour (`plage` : date, heures, effectif), ouverture ou fermeture (`mode`). `supprimer_horaire_stand` retire une plage (`forme=plage`, par `plageId` ou toutes celles d'une `date`) ou efface le modèle (`forme=modele`) **et** les plages qu'il a dépliées, en gardant celles saisies à la main. Un argument d'une forme est refusé avec l'autre, et ces écritures sont refusées pendant un calcul et quand la phase de l'édition fige les stands.

`creer_stand` crée aussi, au besoin, son emplacement (`emplacementNom`), ses typologies absentes (`creerTypologiesManquantes=true`) et ses fenêtres d'ouverture (`horaires`), et énumère ce qu'il a créé. Une fenêtre (`creer_horaire_stand`, `creer_stand`) peut nommer son effectif par le suffixe `@N` (`10:00-12:00@2,14:00-@4`) ou l'argument `effectif` d'une ouverture datée ; sans lui elle reprend le minimum du stand. Zéro est refusé (un stand sans personne est une fermeture) et le suffixe est rejeté sur la récurrence d'un créneau.

Les gabarits sont les journées types de la 3.x. `modifier_gabarit` crée ou remplace un gabarit par son nom et ses vacations sur une ligne (« 09:00-12:00, 12:00-13:00 »), et le pose sur une plage ou des dates ; `supprimer_gabarit` retire un gabarit, ou seulement des dates du calendrier. Rien de cela n'écrit un créneau : `appliquer_generateur_creneaux` avec la source `gabarits` le fait, après l'aperçu. `lister_gabarits` rend les dates en écart ou sous consigne, que l'application ne touche pas ([ADR 0032](repo:docs/decisions/0032-journees-types-nommees-vacations-fixes.md)).

## Poser une consigne

Un arrêté ferme une bande horaire pour tous les stands : le plan peut-il être retourné avant la nuit ([ADR 0043](repo:docs/decisions/0043-consigne-d-edition-fermer-une-bande-sans-rien-detruire.md)) ? Huit outils miroitent l'onglet Consignes des Règles : `lister_consignes`, `consulter_preselection_consigne`, `simuler_consigne`, `appliquer_consigne`, `simuler_levee_consigne`, `supprimer_consigne`, `modifier_prereglage_consigne`, `supprimer_prereglage_consigne`. Aucun ne nomme une personne.

Les **fenêtres** s'écrivent `HH:MM-HH:MM` séparées par des virgules, la fin omise ou à `00:00` valant « jusqu'à minuit » (`08:00-10:00,18:00-`). Les **ouvertures** nomment le stand, sa fenêtre et, après `*`, son effectif : `BOURSE=08:00-10:00*2,BOURSE=18:00-22:00*7` ; sans `*N`, la fenêtre hérite du plus fort effectif que le stand perd dans la bande, sinon de son minimum. Le motif est obligatoire (il est imprimé partout où la journée est dite modifiée). Les fenêtres repas (`repasMidi`, `repasSoir`, `coupureRepasMinutes`, `justificationRepas`) ne valent que sur les dates de la consigne.

1. `consulter_preselection_consigne` sur chaque date : ce que la bande prend à chaque stand, les stands proposés, ceux écartés pour horaires posés à la main. N'écrit rien.
2. `simuler_consigne` : par jour, sièges et minutes avant et après, créneaux à ajouter, verrous et règles ad hoc touchés. C'est la validation complète sans écriture : une requête que la simulation accepte sera acceptée telle quelle.
3. `appliquer_consigne`, mêmes arguments : pose ou remplace la consigne d'une date et n'ajoute que les créneaux que les ouvertures exigent. Les dates doivent être à venir et s'écrivent toutes ensemble ou pas du tout.
4. `lancer_correction`, puis `consulter_publication` et `publier_planning`.

Lever suit le même pli : `simuler_levee_consigne` nomme les créneaux ajoutés qui partiraient avec leurs sièges et avertit quand les journées figées épuisent les gens disponibles ; `supprimer_consigne` refuse une date passée ou en cours (un jour travaillé garde la consigne qui l'a gouverné). Un préréglage (« Plan canicule ») mémorise bande, motif et fenêtres et suit la duplication de l'édition. `consulter_alertes_meteo` rend les alertes du matin avec le préréglage suggéré ; il ne pose rien, appliquer reste un `appliquer_consigne` explicite.

## Décider ce que les animateurs ont demandé

`consulter_disponibilites` lit l'onglet Disponibilités de la page Animateurs sous une `section` : `collecte` (défaut : fenêtre, dates, relance automatique), `declarations` (filtrables par `statut`) ou `covoiturage`. `modifier_declaration_disponibilite` décide une déclaration : `decision=appliquer` l'écrit sur la fiche par le même `write*` que l'écran de saisie (données marquées modifiées, plan périmé, journal avec les champs remplacés, `joursIndisponibles` et `souhaits`, avertissements en codes) ; `decision=refuser` laisse la fiche intacte, avec le `commentaire` que l'animateur lira. Ouvrir la collecte reste `modifier_collecte_disponibilites`, à part, parce qu'il peut écrire aux animateurs.

`consulter_foire_echanges` rend la fenêtre de la foire et ses statistiques (volumes, taux, délais, répartitions) sur une période de création (`du`, `au`, ou `touteEdition`, refusé avec les deux autres), sans aucun animateur, pas même par id. `consulter_publication`, vue `confirmations`, compte, parmi les animateurs qui ont un poste sur le plan publié, les confirmés, relancés, silencieux et les **échecs d'envoi** (à part, sans adresse), et date la publication à laquelle ils répondent ; `jamaisPublie` vrai veut dire que la question n'a encore été posée à personne.

La section `covoiturage` de `consulter_disponibilites` rend les « Je viens avec… » de la collecte : membres, statut (`EN_ATTENTE` ou `VALIDEE`), `confirmedByAll`, jours où les indisponibilités divergent, ajustement créé, le tout par id. La validation, l'écart et l'annulation restent des gestes d'écran, parce que la validation prévient les animateurs par courriel ; un assistant crée directement un `ARRIVEE_GROUPEE` par `creer_contrainte_ad_hoc`. `supprimer_contrainte_ad_hoc` sur une arrivée groupée qu'une demande validée soutient rend un résultat en erreur portant la phrase de l'onglet Ajustements (annulez-la depuis Disponibilités > Covoiturage).

## Éditions, scénarios et publication

Un outil par objet et par verbe, le geste passé en argument ([ADR 0127](repo:docs/decisions/0127-un-outil-mcp-par-objet-et-par-verbe.md)). `creer_edition` crée une édition vide, ou la copie d'une autre avec `source`, avec ou sans ses animateurs. `modifier_edition` change un réglage par appel : `nom`, ou `active` (vrai : elle devient l'édition active ; faux : plus rien ne part). La phase reste `modifier_phase_edition`, ouvert à l'organisateur connecté par OAuth, là où `creer_edition` et `modifier_edition` sont réservés à l'administrateur de l'instance.

`importer_scenario` prend un scénario livré (`nom`) ou un contenu YAML (`yaml`), l'un des deux ; `diagnostiquer_scenario` vérifie un YAML sans rien importer, et `supprimer_donnees_edition` vide l'édition. `consulter_publication` lit sous une `vue` : `etat` (défaut), `destinataires` (la trace d'une publication) ou `confirmations`. Quatre outils écrivent aux gens, chacun avec son verbe : `publier_planning` (tout le monde), `envoyer_planning_animateur` (une personne), `envoyer_relance_animateurs` (les silencieux désignés) et `envoyer_message_equipe` (un message libre à un périmètre, dont `previsualiser_message_equipe` donne le nombre à confirmer ; il rend des identifiants, jamais un nom) ; un envoi n'est jamais un mode d'un autre outil, pour qu'un argument oublié n'écrive pas à toute l'équipe. `consulter_sauvegardes` dit l'état de la sauvegarde nocturne, `modifier_sauvegardes` la suspend.

## Les prompts et les ressources

Le serveur sert aussi **vingt-deux prompts**, un par moment du cycle d'un événement, chacun suivant une des neuf entrées du menu (Accueil, Préparer, Fichiers, Planning, Diagnostic, Règles, Diffuser, Aujourd'hui, Administrer), de `demarrer_une_nouvelle_edition` à `tirer_le_bilan_de_l_evenement`. Chacun n'emploie que les noms courants des outils, les enchaîne dans le bon ordre, et dit ce que les outils ne savent pas faire (matrice des stands, saisie en grille, absence du jour J, validation d'un covoiturage : l'écran), sans quoi l'assistant chercherait un outil qui n'existe pas.

Chaque prompt prend un argument `edition` **facultatif** : omis, il demande à l'assistant d'appeler `lister_editions` et de retenir l'édition active, ou de poser la question s'il n'y en a aucune ; dans les deux cas l'édition est passée à chaque appel d'outil. Un prompt qui nomme un outil sortant exige un accord explicite et fait d'abord vérifier que l'édition est l'active ; l'assistant s'arrête plutôt que d'en activer une de son propre chef. `tenir_le_jour_j` prévient par `publier_planning` : `envoyer_planning_animateur` renverrait le plan déjà publié, donc l'ancien. La page MCP de l'interface les lit sur `GET /api/mcp/prompts`. Ils ne sont **pas traduits**.

Deux **ressources**, à attacher une fois pour informer tous les appels suivants :

| URI | Contenu |
| --- | --- |
| `planning://contraintes` | le catalogue des contraintes, généré depuis `ConstraintCatalog` : il ne peut ni décrire une règle absente ni en oublier une ajoutée la veille |
| `planning://vocabulaire` | stand, créneau, poste, vacation, journée type, typologie, version, édition, l'ordre dans lequel on prépare un événement et la table qui range chaque prompt sous son entrée de menu ; le seul texte écrit à la main |

## Anciens noms d'outils

La 4.0 renomme, regroupe ou retire des outils de la 3.x ([ADR 0100](repo:docs/decisions/0100-convention-de-nommage-des-outils-mcp.md), [ADR 0127](repo:docs/decisions/0127-un-outil-mcp-par-objet-et-par-verbe.md)). Un outil regroupé fait sous un seul nom, avec un argument (`vue`, `section`, `mode`, `decision`), ce que faisaient plusieurs ; la 4.x publiait encore ses anciens noms, la 5.0 les a retirés ([guide de la 5.0](../installer/passer-a-la-5-0.md)). Le mode `tension` de l'ancien outil de marge est devenu la section `tension` de `consulter_risques`. L'ancien outil de réglage du solveur n'est plus publié : le budget de calcul est passé à l'instance, et seul le mail de fin de résolution reste dans `modifier_parametres` (section `calcul`). Les outils de plages et de modèle d'un stand nés en 4.0 ne sont pas gardés, aucune version publiée ne les ayant portés ([guide de la 4.0](../installer/passer-a-la-4-0.md)). Ce tableau est le rendu des lignes changées de [`mcp-renommages.tsv`](repo:src/main/resources/mcp-renommages.tsv) ; un nom absent n'a pas changé. Quand le fichier change, `McpRenommageTest` échoue et imprime le tableau à coller entre les deux repères.

<!-- mcp-renommages:debut -->
| Nom en 3.x | Nom en 4.0 |
| --- | --- |
| `accepter_demande_echange` | `modifier_demande_echange` |
| `activer_contrainte` | `modifier_contrainte` |
| `activer_edition` | `modifier_edition` |
| `affecter_journee_type` | `modifier_gabarit` |
| `affecter_poste` | `modifier_affectation` |
| `ajouter_fermeture_stand` | `creer_horaire_stand` |
| `ajouter_horaire_stand` | `creer_horaire_stand` |
| `ajouter_ouverture_stand` | `creer_horaire_stand` |
| `ajouter_validation_journee` | `modifier_etat_journee` |
| `analyser_effectifs` | `consulter_besoin` |
| `analyser_enchainements` | `consulter_repas_pauses` |
| `analyser_faisabilite` | `consulter_besoin` |
| `analyser_marge` | `consulter_besoin` |
| `analyser_ouvertures_stands` | retiré |
| `analyser_pauses` | `consulter_repas_pauses` |
| `analyser_typologies` | `consulter_besoin` |
| `appliquer_declaration_disponibilite` | `modifier_declaration_disponibilite` |
| `arreter_solveur` | `arreter_calcul` |
| `capturer_instantane` | `creer_version` |
| `changements_journee` | `comparer_journee` |
| `compacter_horaires_stands` | retiré |
| `comparer_instantanes` | `comparer_versions` |
| `configurer_collecte_disponibilites` | `modifier_collecte_disponibilites` |
| `configurer_foire_echanges` | `modifier_foire_echanges` |
| `consulter_animateur` | `lister_animateurs` |
| `consulter_collecte_disponibilites` | `consulter_disponibilites` |
| `consulter_historique_ponderation` | retiré |
| `consulter_instantane` | `consulter_version` |
| `consulter_parametres_legaux` | `consulter_parametres` |
| `consulter_parametres_notifications` | `consulter_parametres` |
| `consulter_parametres_qualite` | `consulter_parametres` |
| `consulter_parametres_solveur` | `consulter_parametres` |
| `consulter_stand` | `lister_stands` |
| `creer_creneaux_recurrents` | `appliquer_generateur_creneaux` |
| `creer_stand_complet` | `creer_stand` |
| `definir_journee_type` | `modifier_gabarit` |
| `definir_prereglage_consigne` | `modifier_prereglage_consigne` |
| `deplacer_affectation` | `modifier_affectation` |
| `desactiver_contrainte` | `modifier_contrainte` |
| `desactiver_edition` | `modifier_edition` |
| `diagnostiquer_grille_creneaux` | `diagnostiquer_creneaux` |
| `dupliquer_edition` | `creer_edition` |
| `edition_courante` | `lister_editions` |
| `effacer_horaires_stand` | `supprimer_horaire_stand` |
| `effacer_plages_stand` | `supprimer_horaire_stand` |
| `equite_planning` | `consulter_charge` |
| `etat_edition` | `consulter_edition` |
| `etat_planning` | `consulter_planning` |
| `etat_publication` | `consulter_publication` |
| `etat_sauvegardes` | `consulter_sauvegardes` |
| `expliquer_affectation` | `analyser_affectation` |
| `expliquer_echec_contraintes_dures` | `diagnostiquer_plan` |
| `figer_referentiel` | `modifier_phase_edition` |
| `generer_creneaux_depuis_stands` | `appliquer_generateur_creneaux` |
| `heures_travaillees` | `consulter_charge` |
| `importer_scenario_yaml` | `importer_scenario` |
| `lancer_solveur` | `lancer_calcul` |
| `lever_consigne` | `supprimer_consigne` |
| `lever_gel` | `modifier_phase_edition` |
| `lister_affectations` | `consulter_planning` |
| `lister_declarations_disponibilite` | `consulter_disponibilites` |
| `lister_demandes_covoiturage` | `consulter_disponibilites` |
| `lister_destinataires_publication` | `consulter_publication` |
| `lister_instantanes` | `lister_versions` |
| `lister_jobs` | `consulter_calcul` |
| `lister_journees_types` | `lister_gabarits` |
| `lister_kpi_historique` | `lister_mesures_edition` |
| `lister_validations_journee` | `consulter_etats_journee` |
| `materialiser_journees_types` | `appliquer_generateur_creneaux` |
| `modifier_parametres_legaux` | `modifier_parametres` |
| `modifier_parametres_notifications` | `modifier_parametres` |
| `modifier_parametres_qualite` | `modifier_parametres` |
| `modifier_parametres_solveur` | `modifier_parametres` |
| `modifier_poids_contrainte` | `modifier_contrainte` |
| `plan_formation` | `consulter_risques` |
| `previsualiser_application_journees_types` | `previsualiser_generateur_creneaux` |
| `previsualiser_creneaux_recurrents` | `previsualiser_generateur_creneaux` |
| `previsualiser_derivation_creneaux` | `previsualiser_generateur_creneaux` |
| `previsualiser_reconnaissance_journees_types` | `previsualiser_generateur_creneaux` |
| `realise_vs_planifie` | `comparer_realise_planifie` |
| `reconnaitre_journees_types` | `appliquer_generateur_creneaux` |
| `refuser_declaration_disponibilite` | `modifier_declaration_disponibilite` |
| `refuser_demande_echange` | `modifier_demande_echange` |
| `reinitialiser_donnees` | `supprimer_donnees_edition` |
| `relancer_animateurs` | `envoyer_relance_animateurs` |
| `renommer_edition` | `modifier_edition` |
| `resoudre_incremental` | `lancer_correction` |
| `restaurer_instantane` | `restaurer_version` |
| `resultats_animateur` | `consulter_planning` |
| `retirer_dates_journee_type` | `supprimer_gabarit` |
| `retirer_validation_journee` | `modifier_etat_journee` |
| `simuler_deplacement` | `simuler_affectation` |
| `simuler_swap` | `simuler_affectation` |
| `statut_solveur` | `consulter_calcul` |
| `suggerer_reparations` | `simuler_affectation` |
| `supprimer_creneau` | `supprimer_creneaux` |
| `supprimer_instantane` | `supprimer_version` |
| `supprimer_job` | `supprimer_calcul` |
| `supprimer_journee_type` | `supprimer_gabarit` |
| `supprimer_kpi_historique` | `supprimer_mesure_edition` |
| `synthese_affectations` | `consulter_planning` |
| `synthese_confirmations` | `consulter_publication` |
| `valider_creneaux` | `diagnostiquer_creneaux` |
| `valider_scenario_yaml` | `diagnostiquer_scenario` |
| `volumes` | `consulter_besoin` |
<!-- mcp-renommages:fin -->

## Ce qui n'a pas d'outil

| Ce qui reste dehors | Pourquoi |
| --- | --- |
| Export de scénario YAML, sauvegardes avant vidage | prénom, nom et date de naissance, puisqu'il faut pouvoir les importer à nouveau ; seul un administrateur les lit, les restaure ou les supprime, par l'API ([ADR 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)) |
| Dump SQL, exports PDF, ICS et CSV, import CSV des bénévoles | toutes les données personnelles, ou des binaires faits pour le téléchargement |
| `/api/planning/sample`, `/persisted` | tout le plan, avec les données personnelles ; `consulter_planning` (vue `affectations`) couvre le besoin en restant filtré |
| Espace animateur, abonnement ICS, rotation du jeton d'un animateur | le côté animateur, derrière un jeton personnel ; la rotation invalide un lien déjà imprimé, ce qu'on ne peut pas annuler depuis une conversation |
| Webhooks sortants | une adresse Slack, Discord ou Matrix est un secret et ouvre une sortie réseau : une voie d'exfiltration toute tracée. Ils se règlent dans Paramètres › Instance |
| `/api/horloge` | l'horloge simulée déplace pour tout le monde le mode jour J, le passé figé et les espaces animateurs : un réglage d'instance |
| `/api/config`, `/api/auth`, `/api/branding`, `/api/mentions-legales`, `/api/debug` | clés publiques du navigateur, session admin, habillage, bacs à sable : rien qu'un assistant puisse en faire |
