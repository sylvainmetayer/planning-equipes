---
ordre: 180
---

### The lock has only three types

- **After (4.0)**: three types ([ADR 0109](repo:docs/decisions/0109-trois-types-de-verrou.md)): staff member + timeslot (`ANIMATEUR_CRENEAU`), stand + day (`STAND_JOUR`), day (`JOUR`). Migration `V151` converts each old lock into what it froze on the saved plan, so that the plan does not move at the next solve:

| Old lock | Becomes |
| --- | --- |
| `ANIMATEUR` | one staff member + timeslot lock per timeslot where the staff member holds a seat |
| `STAND` | one stand + day lock per day on which the stand has seats |
| `CRENEAU` | one staff member + timeslot lock per staff member who holds a seat on that timeslot |
| `JOUR`, `ANIMATEUR_CRENEAU` | unchanged |

  A lock with no matching seat froze nothing and disappears. The `animateurVerrouilleFige` rule is removed: a staff member is no longer locked "everywhere", and empty seats are not frozen (as before). The MCP tool `verrouiller` keeps its name, its `type` argument takes the three new values, and the API refuses the old ones with `400`. The `plan:` section of a YAML that names an old type is read with the same conversion, one warning per converted lock.
- **What you do**: nothing for your locks, those of old editions included; a 3.x copy before a wipe stays restorable, converted on reading. A script or prompt that laid an `ANIMATEUR`, `STAND` or `CRENEAU` lock lays one lock per timeslot or per day.
