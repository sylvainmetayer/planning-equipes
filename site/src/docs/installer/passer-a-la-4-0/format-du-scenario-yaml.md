---
ordre: 50
---

### Format du scénario YAML

- **Après** : l'application écrit `schemaVersion: 7` (1 en 3.x). Elle lit toujours les fichiers v1 (clé absente ou égale à 1) par une chaîne de conversions ; ce qu'elle ne peut pas convertir est ignoré, et chaque élément ignoré figure aux avertissements du rapport d'import, jamais en silence. Les maillons :
  - 1 → 2 : la clé `ninja` des typologies devient `polyvalent` ;
  - 2 → 3 : `parametresLegaux` et `parametresQualite` passent sous `parametres:` (`legal` et `organisation`), `parametresSolveur` est ignoré ;
  - 3 → 4 : ouvre `contraintes.niveaux` ;
  - 4 → 5 : les horaires des stands deviennent des plages ;
  - 5 → 6 : `journeesTypes` devient `gabarits` ;
  - 6 → 7 : `couverturePause` est ignorée.

  Quelle que soit la version, une clé de `contraintes:` qui nomme une règle fusionnée ou retirée est lue sous le nom qui la remplace, sur la lecture la plus protectrice, et les verrous d'un type retiré, les exceptions ad hoc forcées et la forme dure des jours d'affilée sont convertis, chacun avec un avertissement.
- **Ce que vous faites** : rien pour relire vos anciens fichiers, archives de fin d'événement ou copies avant vidage. Un scénario v2 à v7 ne s'importe pas dans une 3.x (« format plus récent ») : gardez un export v1 avant de monter, c'est votre retour arrière. Le lecteur v1 est retiré en 5.0.
