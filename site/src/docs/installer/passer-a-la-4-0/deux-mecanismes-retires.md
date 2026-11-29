---
ordre: 30
---

### Le mode en-tête de proxy et le lanceur de machine sont retirés

Les variables concernées n'ont plus aucun effet : si l'une est renseignée, le démarrage l'écrit dans un avertissement et continue ; l'avertissement disparaît en 5.0.

- **Le mode en-tête de proxy** (`REMOTE_USER_ENABLED`, `REMOTE_USER_HEADER`, `REMOTE_USER_SECRET_HEADER`, `REMOTE_USER_SECRET`, `REMOTE_USER_ADMIN_EMAIL`) : l'en-tête d'un proxy n'ouvre plus rien, ni l'administration ni l'espace d'un animateur. **Avant de monter**, configurez [la connexion par un fournisseur OIDC](oidc.md) ou créez des [comptes locaux](comptes-locaux.md), et vérifiez qu'un compte administrateur nominatif s'ouvre ; les animateurs reprennent le code à six chiffres envoyé par courriel. Retirez ensuite les `REMOTE_USER_*`. Votre proxy peut rester devant l'instance comme filtre réseau, il ne remplace plus la connexion.
- **Le lanceur de machine à la demande** (`SOLVER_WORKER_HOOK_URL`, `SOLVER_WORKER_HOOK_SECRET`, `SOLVER_WORKER_INSTANCE`, `SOLVER_WORKER_START_TIMEOUT`, `SOLVER_WORKER_IDLE_TIMEOUT`) : l'application ne démarre ni n'arrête plus aucune machine. Le **worker permanent** (`SOLVER_WORKER_URL`, `SOLVER_WORKER_SECRET`, `SOLVER_WORKER_TLS_FINGERPRINT`, `SOLVER_WORKER_DEFAULT`) ne change pas, ni la règle qu'un échec distant fait échouer la tâche, ni le choix « Sur place » ou « Sur la machine de calcul » de l'onglet *Calculer*. Côté API, `POST /api/machine-calcul/preparer` et `/arreter` n'existent plus, et `GET /api/machine-calcul` ne rend plus que `configured` et `remoteByDefault`. Si vous utilisiez le lanceur, allumez la machine par les outils de votre hébergeur, lancez-y le worker ([la procédure](calcul-sur-une-autre-machine.md)) et renseignez `SOLVER_WORKER_URL` et `SOLVER_WORKER_SECRET` ; sans cela, vos calculs tournent sur place. Retirez ensuite ces cinq variables.
