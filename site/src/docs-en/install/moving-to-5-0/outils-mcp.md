---
ordre: 60
---

### The old MCP tool names are no longer published

- **Before (4.x)**: the MCP server published 82 names of the 3.x beside the current tools, each with a description starting with "Former name, kept until 5.0: use …". An assistant, a prompt or a script could still call them.
- **After (5.0)**: only the current tools are published. A call under an old name is refused by the server as an unknown tool, with no redirection. The grouped tools do, with an argument (`vue`, `section`, `mode`, `decision`, `source`), what several old names did ([ADR 0127](repo:docs/decisions/0127-un-outil-mcp-par-objet-et-par-verbe.md)); their answer carries the part asked for under a key named like the argument's value, where the old tool returned it bare. The old day-template tools returned their 3.x keys (`journeesTypes`, `journeeTypeId`): the generator's tools say `gabarits`, and a date of the calendar names its `gabarit` there.
- **What you do**: an assistant that reconnects reads the tool list again and has nothing to change. Look for the names of the first column in your prompts, your system instructions and your scripts, and replace them with the tool of the second one and the argument of the third. The tools of the referential freeze and of the day validation, already removed in 4.0, stay replaced by `modifier_phase_edition` and `modifier_etat_journee`.

| Removed name | 5.0 tool | What becomes an argument |
| --- | --- | --- |
| `accepter_demande_echange` | `modifier_demande_echange` | `decision`: `accepter` |
| `activer_contrainte` | `modifier_contrainte` | `actif`: `true` |
| `activer_edition` | `modifier_edition` | `active`: `true` |
| `affecter_journee_type` | `modifier_gabarit` | `dates` argument |
| `affecter_poste` | `modifier_affectation` | `mode`: `affecter` |
| `analyser_effectifs` | `consulter_besoin` | `section`: `borne` |
| `analyser_enchainements` | `consulter_repas_pauses` | `section`: `enchainements` |
| `analyser_faisabilite` | `consulter_besoin` | `section`: `faisabilite` |
| `analyser_marge` | `consulter_besoin` | `section`: `marge`; the former `tension` mode: `consulter_risques`, `section`: `tension` |
| `analyser_pauses` | `consulter_repas_pauses` | `section`: `pauses` |
| `analyser_typologies` | `consulter_besoin` | `section`: `typologie` |
| `appliquer_declaration_disponibilite` | `modifier_declaration_disponibilite` | `decision`: `appliquer` |
| `arreter_solveur` | `arreter_calcul` | same arguments |
| `changements_journee` | `comparer_journee` | same arguments |
| `configurer_collecte_disponibilites` | `modifier_collecte_disponibilites` | same arguments |
| `configurer_foire_echanges` | `modifier_foire_echanges` | same arguments |
| `consulter_animateur` | `lister_animateurs` | `id` argument |
| `consulter_collecte_disponibilites` | `consulter_disponibilites` | `section`: `collecte` |
| `consulter_parametres_legaux` | `consulter_parametres` | `section`: `legal` |
| `consulter_parametres_notifications` | `consulter_parametres` | `section`: `notifications` |
| `consulter_parametres_qualite` | `consulter_parametres` | `section`: `organisation` |
| `consulter_parametres_solveur` | `consulter_parametres` | `section`: `calcul` |
| `consulter_stand` | `lister_stands` | `id` argument |
| `creer_creneaux_recurrents` | `appliquer_generateur_creneaux` | `source`: `recurrence` |
| `creer_stand_complet` | `creer_stand` | same arguments |
| `definir_journee_type` | `modifier_gabarit` | same arguments |
| `definir_prereglage_consigne` | `modifier_prereglage_consigne` | same arguments |
| `deplacer_affectation` | `modifier_affectation` | `mode`: `deplacer` |
| `desactiver_contrainte` | `modifier_contrainte` | `actif`: `false` |
| `desactiver_edition` | `modifier_edition` | `active`: `false` |
| `diagnostiquer_grille_creneaux` | `diagnostiquer_creneaux` | `section`: `grille` |
| `dupliquer_edition` | `creer_edition` | `source` argument |
| `edition_courante` | `lister_editions` | the line whose `active` is true |
| `equite_planning` | `consulter_charge` | `vue`: `equite` |
| `etat_edition` | `consulter_edition` | same arguments |
| `etat_planning` | `consulter_planning` | `vue`: `etat` |
| `etat_publication` | `consulter_publication` | `vue`: `etat` |
| `etat_sauvegardes` | `consulter_sauvegardes` | same arguments |
| `expliquer_affectation` | `analyser_affectation` | same arguments |
| `expliquer_echec_contraintes_dures` | `diagnostiquer_plan` | `ecartsDurs` argument |
| `generer_creneaux_depuis_stands` | `appliquer_generateur_creneaux` | `source`: `stands` |
| `heures_travaillees` | `consulter_charge` | `vue`: `heures` |
| `importer_scenario_yaml` | `importer_scenario` | `yaml` argument |
| `lancer_solveur` | `lancer_calcul` | `deZero`: `true` replaces `reamorcage`: `AUCUN` |
| `lever_consigne` | `supprimer_consigne` | same arguments |
| `lister_affectations` | `consulter_planning` | `vue`: `affectations` |
| `lister_declarations_disponibilite` | `consulter_disponibilites` | `section`: `declarations` |
| `lister_demandes_covoiturage` | `consulter_disponibilites` | `section`: `covoiturage` |
| `lister_destinataires_publication` | `consulter_publication` | `vue`: `destinataires` |
| `lister_jobs` | `consulter_calcul` | `historique` argument |
| `lister_journees_types` | `lister_gabarits` | same arguments |
| `materialiser_journees_types` | `appliquer_generateur_creneaux` | `source`: `gabarits` |
| `modifier_parametres_legaux` | `modifier_parametres` | `section`: `legal` |
| `modifier_parametres_notifications` | `modifier_parametres` | `section`: `notifications` |
| `modifier_parametres_qualite` | `modifier_parametres` | `section`: `organisation` |
| `modifier_poids_contrainte` | `modifier_contrainte` | `poids` argument |
| `plan_formation` | `consulter_risques` | `section`: `former` |
| `previsualiser_application_journees_types` | `previsualiser_generateur_creneaux` | `source`: `gabarits` |
| `previsualiser_creneaux_recurrents` | `previsualiser_generateur_creneaux` | `source`: `recurrence` |
| `previsualiser_derivation_creneaux` | `previsualiser_generateur_creneaux` | `source`: `stands` |
| `previsualiser_reconnaissance_journees_types` | `previsualiser_generateur_creneaux` | `source`: `grille` |
| `reconnaitre_journees_types` | `appliquer_generateur_creneaux` | `source`: `grille` |
| `refuser_declaration_disponibilite` | `modifier_declaration_disponibilite` | `decision`: `refuser` |
| `refuser_demande_echange` | `modifier_demande_echange` | `decision`: `refuser` |
| `reinitialiser_donnees` | `supprimer_donnees_edition` | same arguments |
| `relancer_animateurs` | `envoyer_relance_animateurs` | same arguments |
| `renommer_edition` | `modifier_edition` | `nom` argument |
| `resoudre_incremental` | `lancer_correction` | same arguments |
| `resultats_animateur` | `consulter_planning` | `vue`: `affectations`, with `animateurId` |
| `retirer_dates_journee_type` | `supprimer_gabarit` | `dates` argument |
| `simuler_deplacement` | `simuler_affectation` | `mode`: `deplacer` |
| `simuler_swap` | `simuler_affectation` | `mode`: `affecter` |
| `statut_solveur` | `consulter_calcul` | same arguments |
| `suggerer_reparations` | `simuler_affectation` | `mode`: `candidats` |
| `supprimer_creneau` | `supprimer_creneaux` | `ids` argument |
| `supprimer_job` | `supprimer_calcul` | same arguments |
| `supprimer_journee_type` | `supprimer_gabarit` | `nom` argument |
| `synthese_affectations` | `consulter_planning` | `vue`: `synthese` |
| `synthese_confirmations` | `consulter_publication` | `vue`: `confirmations` |
| `valider_creneaux` | `diagnostiquer_creneaux` | `section`: `controle` |
| `valider_scenario_yaml` | `diagnostiquer_scenario` | same arguments |
| `volumes` | `consulter_besoin` | `section`: `volumetrie` |
