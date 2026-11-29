---
ordre: 180
---

### Le verrou n'a plus que trois types

- **Après (4.0)** : trois types ([ADR 0109](repo:docs/decisions/0109-trois-types-de-verrou.md)) : animateur + créneau (`ANIMATEUR_CRENEAU`), stand + journée (`STAND_JOUR`), journée (`JOUR`). La migration `V151` convertit chaque ancien verrou en ce qu'il figeait sur le plan enregistré, pour que ce plan ne bouge pas au prochain calcul :

| Ancien verrou | Devient |
| --- | --- |
| `ANIMATEUR` | un verrou animateur + créneau par créneau où l'animateur tient une place |
| `STAND` | un verrou stand + journée par jour où le stand a des places |
| `CRENEAU` | un verrou animateur + créneau par animateur qui tient une place sur ce créneau |
| `JOUR`, `ANIMATEUR_CRENEAU` | inchangés |

  Un verrou sans place correspondante ne figeait rien et disparaît. La règle `animateurVerrouilleFige` est retirée : un animateur ne se verrouille plus « partout », et les places vides ne se figent pas (comme avant). L'outil MCP `verrouiller` garde son nom, son argument `type` prend les trois nouvelles valeurs, et l'API refuse les anciennes en `400`. La section `plan:` d'un YAML qui nomme un ancien type est lue avec la même conversion, un avertissement par verrou converti.
- **Ce que vous faites** : rien pour vos verrous, ceux des anciennes éditions comprises ; une copie avant vidage de la 3.x reste restaurable, convertie à la lecture. Un script ou une invite qui posait un verrou `ANIMATEUR`, `STAND` ou `CRENEAU` pose un verrou par créneau ou par journée.
