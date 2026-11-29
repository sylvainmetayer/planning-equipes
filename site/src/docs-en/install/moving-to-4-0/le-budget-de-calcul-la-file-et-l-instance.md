---
ordre: 20
---

### The solve budget, the queue and the public instance

- **After (4.0)**:
  - **The budget is an instance setting**: `SOLVER_SECONDS_LIMIT` (900 s by default) and `SOLVER_UNIMPROVED_SECONDS_LIMIT` (180 s; `0`: never), the same for every edition, shown but not editable. `SOLVER_SECONDS_LIMIT_MAX` now only bounds what a launch requests (`?seconds=`, MCP). `SOLVER_UNIMPROVED_SECONDS_LIMIT_MAX` is retired: setting it has no effect, and startup says so in a warning. Migration `V145` removes both settings from each edition and keeps the values an edition had set in `solve_budget_avant_4_0`, which the application no longer reads and 5.0 will drop. A YAML scenario no longer sets its duration: `parametresSolveur` is ignored, and the import says so.
  - **The queue is in memory**: a restart **loses** the solves that were waiting (and the ones that were running, as before). At startup, the jobs a 3.x left queued or running become *interrupted* in the history, with the reason on the job and their number in the log; nothing restarts by itself. A solve that went to a remote compute machine is still followed.
  - **The quota only applies to a public instance**, declared by `PUBLIC_INSTANCE=true`. Without it, `SOLVER_MAX_SOLVES_PER_HOUR` and `SOLVER_MAX_QUEUED_JOBS` are ignored (with a warning if you set them). The refusal to start without the five required legal notices stays on a public instance; elsewhere it becomes a **warning**.
- **What you do**:
  - If an edition had set a duration or a plateau, find them in `solve_budget_avant_4_0` and set `SOLVER_SECONDS_LIMIT` and `SOLVER_UNIMPROVED_SECONDS_LIMIT` for the whole instance.
  - **If your instance is open to strangers (a public demo), set `PUBLIC_INSTANCE=true`**: without it, it no longer refuses to start without legal notices and no longer applies its quota. An instance that does not set it but has its quota set, or incomplete required notices, says so at startup and names the variable; `PUBLIC_INSTANCE=false` confirms it is not public and silences the warning.
  - Before a restart, check that no solve is waiting in the queue.
  - Scripts that wrote `dureeResolutionSecondes` or `plateauSecondes` through `/api/parametres-solveur` see those fields ignored; those that read `cappedFromSecondsLimit` or `cappedFromPlateauSeconds` on a job, or `maxPlateauSeconds` in the budget bounds (`instance`), no longer find them.
