---
ordre: 60
---

### Les anciens noms d'outils MCP ne sont plus publiés

- **Avant (4.x)** : le serveur MCP publiait 82 noms de la 3.x à côté des outils courants, chacun avec une description commençant par « Ancien nom, gardé jusqu'en 5.0 : utiliser … ». Un assistant, une invite ou un script pouvait encore les appeler.
- **Après (5.0)** : seuls les outils courants sont publiés. Un appel sous un ancien nom est refusé par le serveur comme un outil inconnu, sans redirection. Les outils regroupés font, avec un argument (`vue`, `section`, `mode`, `decision`, `source`), ce que faisaient plusieurs anciens noms ([ADR 0127](repo:docs/decisions/0127-un-outil-mcp-par-objet-et-par-verbe.md)) ; leur réponse porte la partie demandée sous une clé du même nom que la valeur de l'argument, là où l'ancien outil la rendait nue. Les anciens outils des journées types rendaient leurs clés de la 3.x (`journeesTypes`, `journeeTypeId`) : les outils du générateur disent `gabarits`, et une date du calendrier y nomme son `gabarit`.
- **Ce que vous faites** : un assistant qui se reconnecte relit la liste des outils et n'a rien à changer. Cherchez les noms de la première colonne dans vos invites, vos instructions système et vos scripts, et remplacez-les par l'outil de la deuxième avec l'argument de la troisième. Les outils du gel du référentiel et de la validation de journée, déjà retirés en 4.0, restent remplacés par `modifier_phase_edition` et `modifier_etat_journee`.

| Nom retiré | Outil de la 5.0 | Ce qui passe en argument |
| --- | --- | --- |
| `accepter_demande_echange` | `modifier_demande_echange` | `decision` : `accepter` |
| `activer_contrainte` | `modifier_contrainte` | `actif` : `true` |
| `activer_edition` | `modifier_edition` | `active` : `true` |
| `affecter_journee_type` | `modifier_gabarit` | argument `dates` |
| `affecter_poste` | `modifier_affectation` | `mode` : `affecter` |
| `analyser_effectifs` | `consulter_besoin` | `section` : `borne` |
| `analyser_enchainements` | `consulter_repas_pauses` | `section` : `enchainements` |
| `analyser_faisabilite` | `consulter_besoin` | `section` : `faisabilite` |
| `analyser_marge` | `consulter_besoin` | `section` : `marge` ; l'ancien mode `tension` : `consulter_risques`, `section` : `tension` |
| `analyser_pauses` | `consulter_repas_pauses` | `section` : `pauses` |
| `analyser_typologies` | `consulter_besoin` | `section` : `typologie` |
| `appliquer_declaration_disponibilite` | `modifier_declaration_disponibilite` | `decision` : `appliquer` |
| `arreter_solveur` | `arreter_calcul` | mêmes arguments |
| `changements_journee` | `comparer_journee` | mêmes arguments |
| `configurer_collecte_disponibilites` | `modifier_collecte_disponibilites` | mêmes arguments |
| `configurer_foire_echanges` | `modifier_foire_echanges` | mêmes arguments |
| `consulter_animateur` | `lister_animateurs` | argument `id` |
| `consulter_collecte_disponibilites` | `consulter_disponibilites` | `section` : `collecte` |
| `consulter_parametres_legaux` | `consulter_parametres` | `section` : `legal` |
| `consulter_parametres_notifications` | `consulter_parametres` | `section` : `notifications` |
| `consulter_parametres_qualite` | `consulter_parametres` | `section` : `organisation` |
| `consulter_parametres_solveur` | `consulter_parametres` | `section` : `calcul` |
| `consulter_stand` | `lister_stands` | argument `id` |
| `creer_creneaux_recurrents` | `appliquer_generateur_creneaux` | `source` : `recurrence` |
| `creer_stand_complet` | `creer_stand` | mêmes arguments |
| `definir_journee_type` | `modifier_gabarit` | mêmes arguments |
| `definir_prereglage_consigne` | `modifier_prereglage_consigne` | mêmes arguments |
| `deplacer_affectation` | `modifier_affectation` | `mode` : `deplacer` |
| `desactiver_contrainte` | `modifier_contrainte` | `actif` : `false` |
| `desactiver_edition` | `modifier_edition` | `active` : `false` |
| `diagnostiquer_grille_creneaux` | `diagnostiquer_creneaux` | `section` : `grille` |
| `dupliquer_edition` | `creer_edition` | argument `source` |
| `edition_courante` | `lister_editions` | la ligne dont `active` est vrai |
| `equite_planning` | `consulter_charge` | `vue` : `equite` |
| `etat_edition` | `consulter_edition` | mêmes arguments |
| `etat_planning` | `consulter_planning` | `vue` : `etat` |
| `etat_publication` | `consulter_publication` | `vue` : `etat` |
| `etat_sauvegardes` | `consulter_sauvegardes` | mêmes arguments |
| `expliquer_affectation` | `analyser_affectation` | mêmes arguments |
| `expliquer_echec_contraintes_dures` | `diagnostiquer_plan` | argument `ecartsDurs` |
| `generer_creneaux_depuis_stands` | `appliquer_generateur_creneaux` | `source` : `stands` |
| `heures_travaillees` | `consulter_charge` | `vue` : `heures` |
| `importer_scenario_yaml` | `importer_scenario` | argument `yaml` |
| `lancer_solveur` | `lancer_calcul` | `deZero` : `true` remplace `reamorcage` : `AUCUN` |
| `lever_consigne` | `supprimer_consigne` | mêmes arguments |
| `lister_affectations` | `consulter_planning` | `vue` : `affectations` |
| `lister_declarations_disponibilite` | `consulter_disponibilites` | `section` : `declarations` |
| `lister_demandes_covoiturage` | `consulter_disponibilites` | `section` : `covoiturage` |
| `lister_destinataires_publication` | `consulter_publication` | `vue` : `destinataires` |
| `lister_jobs` | `consulter_calcul` | argument `historique` |
| `lister_journees_types` | `lister_gabarits` | mêmes arguments |
| `materialiser_journees_types` | `appliquer_generateur_creneaux` | `source` : `gabarits` |
| `modifier_parametres_legaux` | `modifier_parametres` | `section` : `legal` |
| `modifier_parametres_notifications` | `modifier_parametres` | `section` : `notifications` |
| `modifier_parametres_qualite` | `modifier_parametres` | `section` : `organisation` |
| `modifier_poids_contrainte` | `modifier_contrainte` | argument `poids` |
| `plan_formation` | `consulter_risques` | `section` : `former` |
| `previsualiser_application_journees_types` | `previsualiser_generateur_creneaux` | `source` : `gabarits` |
| `previsualiser_creneaux_recurrents` | `previsualiser_generateur_creneaux` | `source` : `recurrence` |
| `previsualiser_derivation_creneaux` | `previsualiser_generateur_creneaux` | `source` : `stands` |
| `previsualiser_reconnaissance_journees_types` | `previsualiser_generateur_creneaux` | `source` : `grille` |
| `reconnaitre_journees_types` | `appliquer_generateur_creneaux` | `source` : `grille` |
| `refuser_declaration_disponibilite` | `modifier_declaration_disponibilite` | `decision` : `refuser` |
| `refuser_demande_echange` | `modifier_demande_echange` | `decision` : `refuser` |
| `reinitialiser_donnees` | `supprimer_donnees_edition` | mêmes arguments |
| `relancer_animateurs` | `envoyer_relance_animateurs` | mêmes arguments |
| `renommer_edition` | `modifier_edition` | argument `nom` |
| `resoudre_incremental` | `lancer_correction` | mêmes arguments |
| `resultats_animateur` | `consulter_planning` | `vue` : `affectations`, avec `animateurId` |
| `retirer_dates_journee_type` | `supprimer_gabarit` | argument `dates` |
| `simuler_deplacement` | `simuler_affectation` | `mode` : `deplacer` |
| `simuler_swap` | `simuler_affectation` | `mode` : `affecter` |
| `statut_solveur` | `consulter_calcul` | mêmes arguments |
| `suggerer_reparations` | `simuler_affectation` | `mode` : `candidats` |
| `supprimer_creneau` | `supprimer_creneaux` | argument `ids` |
| `supprimer_job` | `supprimer_calcul` | mêmes arguments |
| `supprimer_journee_type` | `supprimer_gabarit` | argument `nom` |
| `synthese_affectations` | `consulter_planning` | `vue` : `synthese` |
| `synthese_confirmations` | `consulter_publication` | `vue` : `confirmations` |
| `valider_creneaux` | `diagnostiquer_creneaux` | `section` : `controle` |
| `valider_scenario_yaml` | `diagnostiquer_scenario` | mêmes arguments |
| `volumes` | `consulter_besoin` | `section` : `volumetrie` |
