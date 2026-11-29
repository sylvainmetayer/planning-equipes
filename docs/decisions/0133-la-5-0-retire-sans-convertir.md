# 0133 — La 5.0 retire les alias de la 4.x sans les convertir

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : `config/GroupedVariables`, `config/RetiredVariables`, `solver/ConstraintCatalog`, `scenario/ScenarioBinder`, `scenario/ScenarioMigrations`, migration `V171`, `service/solve/WipeBackupService`, outils MCP, routes REST dépréciées, `app.routes.ts`, `service/journal/CatalogueActions`
- **Révise** : [0101](0101-schema-yaml-2-et-chaine-de-conversions.md) (lecture du format 1 et des anciens noms), [0103](0103-retrait-du-lanceur-de-machine-a-la-demande.md) (table `machine_calcul`), [0112](0112-la-copie-avant-vidage-est-un-export-yaml-avec-son-plan.md) point 4 (sort des copies 3.x), [0115](0115-la-phase-de-l-edition-remplace-le-gel.md) (table `gel_referentiel`)

## Contexte

La 4.0 a renommé et regroupé beaucoup de choses, et a gardé chaque ancien nom
lisible « jusqu'en 5.0 » : variables d'environnement, noms de règles, format
du scénario YAML, clés JSON, outils MCP, routes REST, adresses d'écran, tables
d'archive. Chaque alias coûtait un chemin de code de plus, un test de plus et
une phrase de plus dans la documentation, et plusieurs décisions laissaient
ouverte la façon de s'en défaire.

## Décision

1. **Un alias retiré n'est plus lu, et rien ne le convertit à la volée.** Un
   ancien nom de règle est une règle inconnue, un ancien outil MCP n'existe
   pas, une ancienne route répond comme toute route inconnue, une ancienne
   adresse d'écran retombe sur l'accueil. Convertir en silence prolongerait
   l'alias sous un autre nom.
2. **Ce qui perdrait des données en silence est refusé, pas ignoré.** Un
   scénario au format de la 3.x (`schemaVersion` absent ou 1) est refusé avec
   la marche à suivre : l'importer dans une 4.x et le réexporter. Un stand
   envoyé avec `ouvertures` ou `indisponibilites` est refusé en `400` : ignorer
   ces clés enregistrerait un stand sans horaires. Les formats 2 à 6, nés
   pendant la préparation de la 4.0, restent lus.
3. **Une ancienne clé qui ferait faire autre chose que ce que l'appelant
   croit est refusée par son nom**, là où toute autre clé inconnue est
   ignorée : `exclusions` d'une publication, qui préviendrait tout le monde,
   et `ninja` d'une typologie, qui l'enregistrerait non polyvalente.
4. **Une variable retirée avertit au démarrage pendant une majeure, puis se
   tait.** Les anciennes `BRANDING_*` et `LEGAL_*` rejoignent la liste de
   `RetiredVariables` ; celles que la 4.0 avait retirées la quittent. Une
   variable retirée n'empêche jamais de démarrer ; une mention légale requise
   restée sous son ancien nom, elle, manque, et une instance publique refuse
   alors de démarrer comme pour toute mention absente.
5. **La base ne garde plus rien de la 3.x.** `V171` supprime les tables
   `*_avant_4_0`, `gel_referentiel` et `machine_calcul`, efface les copies
   avant vidage prises par une 3.x et retire leur colonne `plan`. Ces copies
   ne pouvaient plus être restaurées : leur fichier est au format refusé au
   point 2.
6. **Le journal garde le libellé des actions qu'on ne peut plus écrire.** Les
   lignes déjà écrites restent lisibles dans l'historique ; le filtre ne
   propose plus ces actions.
7. **Une adresse d'écran qu'un mail déjà envoyé porte reste servie**
   (`/problemes`, `/jour-j`, `/parametres?onglet=globaux`). Toutes les autres
   redirections partent, celles d'avant la 4.0 comprises.

## Conséquences

- La montée en 5.0 passe par la dernière 4.x : c'est elle qui avertit de ce
  qui sera retiré, convertit un scénario 3.x et restaure une copie 3.x.
- Une instance restée en 3.x ne peut pas monter directement en 5.0.
- Chaque retrait a son paragraphe dans le guide « Passer de la 4.x à la 5.0 ».

## Options écartées

- **Garder les alias une majeure de plus** : la promesse « jusqu'en 5.0 » est
  écrite dans le guide de la 4.0 et dans la description de chaque ancien outil.
- **Répondre `410` aux anciennes routes** : c'est un alias de plus à tenir, et
  le contrat OpenAPI est ce qui dit qu'une route existe.
- **Convertir les copies 3.x dans la migration** : la conversion dépend du
  lecteur v1, retiré par la même version.
