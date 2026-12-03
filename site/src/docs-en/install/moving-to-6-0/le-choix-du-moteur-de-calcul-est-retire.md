---
ordre: 40
---

### The choice of the former solve engine is removed

- **Before (5.x)**: `SOLVER_ENGINE=timefold` had plans searched by Timefold's search, as before 3.0.0, instead of the direct engine, the default since 3.0.0. The setting followed the problem to a remote compute machine.
- **After (6.0)**: a full solve always searches its plan with the direct engine, and Timefold scores every plan again before it is believed: a gap between the two scores fails the solve, with no fallback. The variable is no longer read and nothing of it travels to a compute machine. The staffing check by a solve follows the direct engine; "until feasibility" solves stay on Timefold. A saved plan stays readable, re-scorable and re-seedable.
- **What you do**: if you set `SOLVER_ENGINE`, remove it: still set, it has no effect, the startup names it in a warning and goes on, it never refuses to start over it. An instance that set it to `timefold` for an edition of more than 15 million seat × staff member pairs has no recourse left: the solve fails, with no fallback ([the search engine](calcul-du-planning.md#le-moteur-de-recherche)).
