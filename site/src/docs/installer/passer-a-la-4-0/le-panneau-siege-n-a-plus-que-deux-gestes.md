---
ordre: 233
---

### Le panneau Siège n'a plus que deux gestes « et si »

- **Après (4.0)** : deux gestes. « Simuler un changement » réunit les suggestions de réparation, le déplacement vers un autre siège et le banc ; il montre l'avant et l'après du changement choisi, et « Appliquer » l'écrit avec les mêmes contrôles qu'avant (calcul en cours, verrou, passé figé, personne affichée). « Expliquer » dit pourquoi cette personne est sur ce siège. Libérer, Marquer absent et Verrouiller restent à côté. Côté API, la simulation et les suggestions se lisent en `GET /api/postes/{posteId}/simulation?cible=|animateur=` et `GET /api/postes/{posteId}/suggestions` : ce sont des lectures, ouvertes au lecteur, qui ne peut toujours pas appliquer.
- **Ce que vous faites** : rien dans l'application. Un script qui appelait `POST …/deplacement/simulation` ou `POST …/simulation-swap` continue de fonctionner jusqu'en 5.0 ; passez-le sur `GET …/simulation`, qui lit le plan enregistré avec les réglages de l'édition, avant la 5.0, qui retirera les deux anciennes routes.
