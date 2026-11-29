---
ordre: 40
---

### Les archives de la 4.0 sont supprimées

- **Avant (4.x)** : les migrations de la 4.0 gardaient sous un nom d'archive ce qu'elles retiraient du modèle, pour un retour à la 3.x sur une copie de la base. L'application ne lisait ni n'exportait ces tables ; elles restaient dans la sauvegarde nocturne.
- **Après (5.0)** : la migration `V171` les supprime toutes, lignes comprises. **C'est irréversible** : le schéma ne redescend pas, et seule une sauvegarde prise avant la montée les rend.

  | Table supprimée | Ce qu'elle gardait |
  | --- | --- |
  | `declaration_coequipier_avant_4_0` | demandes de covoiturage écartées ou annulées en 3.x, **motif libre compris** |
  | `solve_budget_avant_4_0` | durée et plateau de calcul réglés par édition |
  | `kpi_historique_avant_4_0`, `kpi_realise_avant_4_0` | les deux tables que `mesure_edition` a remplacées, déjà recopiées |
  | `ponderation_contrainte_historique_avant_4_0` | historique des pondérations d'avant le journal des actions |
  | `exclusion_publication_avant_4_0` | personnes qu'une publication 3.x avait reportées |
  | `contrainte_ad_hoc_avant_4_0` | affectations et indisponibilités forcées, raison libre comprise |
  | `journee_type_avant_4_0` | journées types que le générateur ne savait pas appliquer |
  | `gel_referentiel` | gel par famille de la 3.x, remplacé par la phase de l'édition |
  | `machine_calcul` | machines du lanceur à la demande, retiré en 4.0 |

- **Ce que vous faites** : rien pour l'application, qui ne lisait aucune de ces tables. Si l'une d'elles vous sert encore (une journée type non convertie à ressaisir, un motif à relire), exportez-la **avant** de monter, la sauvegarde complète demandée plus haut suffit. Après la montée, retirez ces archives de votre registre des traitements : leur durée de conservation s'arrêtait à la 5.0 ([durées de conservation](conservation-des-donnees.md)). Elles restent dans les sauvegardes prises avant la montée, jusqu'à leur rotation.
