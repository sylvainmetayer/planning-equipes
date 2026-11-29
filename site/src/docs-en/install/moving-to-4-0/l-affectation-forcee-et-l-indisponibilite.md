---
ordre: 220
---

### The forced assignment and the forced unavailability are converted

- **After (4.0)**: three types of exception ([ADR 0117](repo:docs/decisions/0117-deux-types-d-exception-les-forcees-sont-converties.md)): incompatibility, affinity, grouped arrival. The `indisponibiliteForcee` and `affectationForcee` rules are removed; their names are read with a warning in a 3.x file or copy. Migration `V161` converts each exception, without touching the saved plan:

| 3.x exception | Becomes |
| --- | --- |
| forced assignment on a timeslot | one staff member + timeslot lock for each named person who holds a seat of the scope on the saved plan |
| forced unavailability on a timeslot | the **whole day** added to the unavailable days of the fiche |
| forced unavailability with no timeslot | every day carrying a timeslot, added to the unavailable days of the fiche |
| forced unavailability on a stand; forced assignment with no timeslot, or that nobody holds | nothing: reported in the migration log, kept in the `contrainte_ad_hoc_avant_4_0` archive |

- **What is lost**: a forced unavailability on **a single timeslot** becomes a **whole day**, the fiche knowing no timeslot. If the saved plan seats the person on another timeslot that day, it carries a hard availability breach (Problems page) that the next solve corrects. Each case is reported in the migration log (`RAISE WARNING`, one message per exception): read it before the first solve. Event-day mode also marks an absence by adding the **whole day** to the fiche's unavailable days.
- **What you do**: nothing for your data. The `contrainte_ad_hoc_avant_4_0` archive (`convertie` column) is neither read nor exported and 5.0 drops it; once a return to 3.x is ruled out, `DROP TABLE` removes it with no effect. A script, prompt or MCP tool that created an `INDISPONIBILITE_FORCEE` or `AFFECTATION_FORCEE` exception is refused: lock the person's timeslot (`verrouiller`, type `ANIMATEUR_CRENEAU`) or add the day to their `joursIndisponibles` (`modifier_animateur`). A 3.x YAML that carries one of these types is read with the same conversion (a forced assignment is only converted if the file carries a `plan:` where the person holds the seat), each case a warning of the import report. The built-in help gives the gesture: "How to do without a forced assignment".
