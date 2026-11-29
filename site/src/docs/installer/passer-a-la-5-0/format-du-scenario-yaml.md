---
ordre: 30
---

### Scénario YAML : le format de la 3.x n'est plus lu

- **Avant (4.x)** : l'application écrivait `schemaVersion: 7` et lisait encore le format de la 3.x (clé `schemaVersion` absente ou égale à 1) par une chaîne de conversions. Elle convertissait aussi à la lecture, quelle que soit la version, ce que la 4.0 avait retiré : les noms de règles fusionnés, les verrous de type `ANIMATEUR`, `STAND` et `CRENEAU` de la section `plan:`, les exceptions `INDISPONIBILITE_FORCEE` et `AFFECTATION_FORCEE`, la clé `ninja` des typologies.
- **Après (5.0)** : un fichier sans `schemaVersion`, ou en `schemaVersion: 1`, est **refusé** à l'import, à la validation et par les outils MCP, avec un message qui dit comment le convertir ; il n'est jamais lu à moitié. `schemaVersion` devient obligatoire. Un fichier au format courant qui porte encore un ancien type de verrou, une exception forcée, un ancien nom de règle ou la clé `ninja` est refusé lui aussi, le message nommant la valeur ou la clé. Les scénarios livrés sont tous en `schemaVersion: 7`.
- **Ce que vous faites** : convertissez vos fichiers de la 3.x **avant de monter**, pendant que vous avez encore une 4.x : importez chacun dans une édition (Fichiers, « Importer »), puis exportez-la (« Exporter les données actuelles en scénario ») ; le fichier obtenu se relit en 5.0. Cela vaut pour vos scénarios écrits à la main, vos exports gardés comme retour arrière et le `scenario.yaml` de vos archives de fin d'événement. Un fichier que vous écrivez à la main commence désormais par `schemaVersion: 7`. Si vous n'avez plus de 4.x, lancez-en une le temps de la conversion ([l'image de la dernière 4.x](versioning.md) reste publiée).
