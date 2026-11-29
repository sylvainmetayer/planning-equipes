---
ordre: 232
---

### The Planning page offers only four views

- **After (4.0)**: four views, one key, `?vue=jour|stand|personne|carte`. "Day" keeps its two modes (`mode=rail|tableau`). "Stand" and "Person" are the two grids of the event; their own rendering (`treemap` for the hours breakdown, `frise` for people) moves to `?rendu=`; the `synthese` becomes the Diagnostic's *Workload* tab. **Five readings leave the page**: "Compare two days" is removed; the summary by person (hours, fairness, payroll) is the Diagnostic's *Workload* report; "By game category" is the *Typology* section of the *Staffing need* tab of the Diagnostic; the breaks and the meals are the Diagnostic's *Meals and breaks* tab; what moved since the last publication is read in *Publish*, *Send* tab, and what the last solve rewrote in the result of the *Calculate* tab.
- **What you do**: nothing for your links. Until 5.0, `?axe=stand|personne` and the grid's `vue` (`treemap`, `frise`) are read as before and rewritten to the 4.0 form, `synthese` leads to *Workload*; `?axe=typologie` leads to the *Typology* section of the Diagnostic's *Staffing need*, `?vue=pauses` to *Meals and breaks*, `?vue=changements` to *Publish* (the day of `date` kept), and `/pauses`, `/intendance` and `/typologies-planning` to the same places. `?comparer=` and its keys (`ecarts`) are ignored. A bookmark or an internal help page that named one of these views should be moved to its new screen before 5.0, which will remove the old keys.
