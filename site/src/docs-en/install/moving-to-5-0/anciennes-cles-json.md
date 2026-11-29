---
ordre: 35
---

### API: the `ninja`, `ouvertures`, `indisponibilites` and `exclusions` keys are removed

- **Before (4.x)**: a stand still returned and accepted `ouvertures` and `indisponibilites`, the same windows as `plages` split by mode. The `ninja` key was read as `polyvalent` in the body of a game category or of a staff member. A publication that still received `exclusions` ignored it and said so in `avertissements`.
- **After (5.0)**: `GET /api/stands` only returns `plages`, each window saying its `mode` (`OUVERTURE` or `FERMETURE`). A stand body that carries `ouvertures` or `indisponibilites` is refused (`400`, the message names the key) rather than saved without opening hours. The `ninja` key is no longer an alias: a game category that carries it is refused (`400`, the message names the key). `POST /api/planning/publication` refuses `exclusions` likewise, and its answer no longer carries `avertissements`.
- **What you do**: a script that reads the opening hours of a stand filters `plages` by `mode`; a script that writes them sends a single `plages` list, each entry with its `mode`. Replace `ninja` with `polyvalent` in any body sent to `/api/typologies`: a game category written with `ninja` is refused. A script that sent `exclusions` removes the key, and goes through `cibles` to notify only a few people: a publication that still carries `exclusions` is refused and writes to nobody.
