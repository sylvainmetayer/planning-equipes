---
ordre: 30
---

### La comparaison de deux éditions est retirée

- **Avant (5.x)** : la vue *Éditions* de l'écran *Comparer deux versions* (`/comparer?vue=editions`, bouton « Comparer deux éditions » de la page *Éditions*) mettait deux éditions côte à côte : stands, équipe, volumétrie. Elle s'appuyait sur `GET /api/editions/{id}/delta/{cible}`, son export `GET /api/editions/{id}/delta/{cible}/export.csv` et l'outil MCP `comparer_editions`.
- **Après (6.0)** : l'écran *Comparer deux versions* ne compare plus que deux versions du plan, d'une même édition ou de deux éditions ; une adresse `/comparer?vue=editions…` ouvre cette comparaison. Les deux routes et l'outil `comparer_editions` n'existent plus : un appel est refusé comme une route ou un outil inconnu.
- **Ce que vous faites** : cherchez ces deux routes et ce nom d'outil dans vos scripts, vos invites et vos signets, et retirez-les. Pour repérer ce qui a changé d'une année à l'autre, comparez les versions du plan de chaque édition, ou lisez la vue *Indicateurs des calculs* de l'écran *Mesures d'édition*.
