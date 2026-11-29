---
ordre: 35
---

### API : les clés `ninja`, `ouvertures`, `indisponibilites` et `exclusions` sont retirées

- **Avant (4.x)** : la fiche d'un stand rendait et acceptait encore `ouvertures` et `indisponibilites`, les mêmes plages que `plages` séparées par mode. La clé `ninja` était lue comme `polyvalent` dans le corps d'une typologie ou d'un animateur. Une publication qui recevait encore `exclusions` l'ignorait et le disait dans `avertissements`.
- **Après (5.0)** : `GET /api/stands` ne rend plus que `plages`, chaque plage disant son `mode` (`OUVERTURE` ou `FERMETURE`). Un corps de stand qui porte `ouvertures` ou `indisponibilites` est refusé (`400`, le message nomme la clé) plutôt qu'enregistré sans horaires. La clé `ninja` n'est plus un alias : une typologie qui la porte est refusée (`400`, le message nomme la clé). `POST /api/planning/publication` refuse de même `exclusions`, et sa réponse ne porte plus `avertissements`.
- **Ce que vous faites** : un script qui lit les horaires d'un stand filtre `plages` par `mode` ; un script qui les écrit envoie une seule liste `plages`, chaque entrée avec son `mode`. Remplacez `ninja` par `polyvalent` dans tout corps envoyé à `/api/typologies` : une typologie écrite avec `ninja` est refusée. Un script qui envoyait `exclusions` retire la clé, et passe par `cibles` pour ne prévenir que quelques personnes : une publication qui porte encore `exclusions` est refusée et n'écrit à personne.
