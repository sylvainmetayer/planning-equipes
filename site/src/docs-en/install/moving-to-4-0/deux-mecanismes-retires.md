---
ordre: 30
---

### The proxy header mode and the machine launcher are removed

The variables concerned have no effect any more: if one is set, startup writes a warning and carries on; the warning goes away in 5.0.

- **The proxy header mode** (`REMOTE_USER_ENABLED`, `REMOTE_USER_HEADER`, `REMOTE_USER_SECRET_HEADER`, `REMOTE_USER_SECRET`, `REMOTE_USER_ADMIN_EMAIL`): a proxy header opens nothing any more, neither the administration nor a staff member's espace. **Before upgrading**, set up [sign-in through an OIDC provider](oidc.md) or create [local accounts](comptes-locaux.md), and check that a named administrator account opens; staff members use the six-digit code sent by e-mail. Then remove the `REMOTE_USER_*` variables. Your proxy may stay in front of the instance as a network filter; it no longer replaces sign-in.
- **The on-demand machine launcher** (`SOLVER_WORKER_HOOK_URL`, `SOLVER_WORKER_HOOK_SECRET`, `SOLVER_WORKER_INSTANCE`, `SOLVER_WORKER_START_TIMEOUT`, `SOLVER_WORKER_IDLE_TIMEOUT`): the application no longer starts or stops any machine. The **permanent worker** (`SOLVER_WORKER_URL`, `SOLVER_WORKER_SECRET`, `SOLVER_WORKER_TLS_FINGERPRINT`, `SOLVER_WORKER_DEFAULT`) does not change, nor does the rule that a remote failure fails the job, nor the "On site" or "On the compute machine" choice of the *Calculate* tab. On the API side, `POST /api/machine-calcul/preparer` and `/arreter` are gone, and `GET /api/machine-calcul` returns only `configured` and `remoteByDefault`. If you used the launcher, start the machine with your host's tools, run the worker on it ([the procedure](calcul-sur-une-autre-machine.md)) and set `SOLVER_WORKER_URL` and `SOLVER_WORKER_SECRET`; without them, your solves run on site. Then remove those five variables.
