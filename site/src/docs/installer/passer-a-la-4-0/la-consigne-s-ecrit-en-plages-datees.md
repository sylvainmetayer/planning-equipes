---
ordre: 235
---

### La consigne s'écrit en plages datées

- **Après (4.0)** : poser une consigne **écrit des plages datées** sur chaque stand de sa date, marquées comme les siennes : une fermeture sur la bande, une sur chaque créneau ajouté, une ouverture par fenêtre de compensation ([décision 0125](repo:docs/decisions/0125-la-consigne-s-ecrit-en-plages-datees.md)). Elles sont lues au-dessus de celles du stand, et la journée obtenue est la même. Lever la consigne retire exactement ses plages ; une plage de consigne modifiée à la main perd sa marque et reste. Les gestes, l'écran Consignes et les outils MCP (`appliquer_consigne`, `supprimer_consigne`, `simuler_consigne`, `simuler_levee_consigne`) ne changent pas. La migration `V168` écrit les plages des consignes déjà posées, passées comprises ; un test compare, sur chaque scénario livré placé sous deux consignes, les fenêtres et les sièges à ceux de la 3.x.
- **Ce que vous faites** : rien pour vos données. Une fiche de stand ouverte avant la pose ou la levée d'une consigne est refusée à l'enregistrement (rechargez-la). Les plages d'une consigne apparaissent dans celles du stand (`consigne: true` dans l'API) : un script qui lit les horaires d'un stand doit les lire avec elles. Un export YAML ne les porte pas, il porte la consigne, et l'import les réécrit.
