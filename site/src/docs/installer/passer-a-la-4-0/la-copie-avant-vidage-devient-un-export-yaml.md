---
ordre: 150
---

### La copie avant vidage devient un export YAML

- **Après (4.0)** : la copie est **un seul export YAML** dont la dernière section, `plan:`, porte les sièges et les verrous ; la restauration est l'import normal de ce fichier, qui remet le planning ([ADR 0112](repo:docs/decisions/0112-la-copie-avant-vidage-est-un-export-yaml-avec-son-plan.md)). La migration `V147` rend seulement la colonne `plan` facultative : **aucune ligne n'est copiée, réécrite ni supprimée**. Les copies de la 3.x restent restaurables et téléchargeables, leur colonne étant relue comme la section `plan:`. Le fichier d'une copie récente reste un scénario v3 valide ; importé à la main, il ne remet que le scénario (`plan:` est ignorée avec un avertissement), seule la restauration remet le planning. Droits (administrateur seul) et durée (celle de l'édition, sans purge) ne changent pas.
- **Ce que vous faites** : votre registre des traitements (« scénario et planning par identifiants ») reste exact ; ajoutez que le fichier est un export YAML complet, à garder comme la base ([les copies avant vidage](rgpd-limites-a-consigner.md#les-copies-avant-vidage)). La lecture de l'ancienne colonne est retirée en 5.0 : avant, restaurez ou supprimez les copies de la 3.x dont vous avez encore besoin.
