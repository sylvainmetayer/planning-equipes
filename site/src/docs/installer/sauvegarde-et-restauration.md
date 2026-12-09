# Sauvegarder et restaurer

> **En bref**
>
> - Vous vous assurez qu'une copie de la base existe chaque nuit, vous en faites une à la main et vous restaurez sans aggraver les choses.
> - Il vous faut `BACKUP_DIR` désignant un répertoire de l'uid 1000, créé avant le premier démarrage, et `BACKUP_ENCRYPTION_KEY` pour chiffrer.
> - À retenir : tout l'état vit dans PostgreSQL, il n'y a rien d'autre à sauvegarder ; un dump porte des noms, des adresses et des dates de naissance de mineurs, chiffrez-le.

Vous vous assurez qu'une copie récente de la base existe chaque nuit, vous savez en faire une à la main et restaurer sans aggraver les choses. Tout l'état de l'application vit dans PostgreSQL : référentiel, planning résolu, versions du plan, jetons d'espace animateur, sessions. Il n'y a **rien d'autre à sauvegarder**, et rien qui se reconstruise sans la base.

> **Si vous chiffrez les sauvegardes, la clé fait partie de la sauvegarde.** `BACKUP_ENCRYPTION_KEY` perdue, **toutes les sauvegardes chiffrées sont perdues avec elle**, sans recours : conservez-la dans un coffre, à part des sauvegardes et hors de la machine ([chiffrer les sauvegardes](#chiffrer-les-sauvegardes)).

![Sauvegarde automatique et restauration hors application](repo:docs/diagrammes/sauvegarde.svg)

<sub>Source : [`diagrammes/sauvegarde.puml`](repo:docs/diagrammes/sauvegarde.puml).</sub>

## 1. Laisser la sauvegarde de nuit tourner

L'application dumpe la base **toute seule, chaque nuit à 4 h**, dès que `BACKUP_DIR` désigne un répertoire : un `pg_dump --format=custom` complet (schéma et données, toutes éditions), nommé `planning-AAAAMMJJ-HHMMSS.dump`. Seules les `BACKUP_RETENTION` copies les plus récentes sont gardées ; un dump déposé à la main sous un autre nom n'est jamais touché par la rotation.

| Variable | Défaut | Effet |
| --- | --- | --- |
| `BACKUP_DIR` | *(vide)* | Répertoire des sauvegardes. Vide : **rien n'est planifié**, et *Paramètres › Instance* (derrière « Réglages avancés ») l'annonce. Le compose de production le pose sur `/backup` |
| `BACKUP_RETENTION` | `10` | Nombre de copies conservées, entre 1 et 30. Hors bornes, **le démarrage est refusé** : une rétention rognée en silence ne se découvre que le jour où l'on cherche le dump manquant |
| `BACKUP_TIMEZONE` | `Europe/Paris` | Fuseau dans lequel « 4 h » se lit et le fichier est nommé, indépendant de `TZ` |
| `BACKUP_CRON` | `0 0 4 * * ?` | La planification elle-même, si 4 h ne convient pas : **six champs**, secondes en tête (syntaxe Quarkus, `0 46 9 * * ?` pour 9 h 46), lus dans `BACKUP_TIMEZONE` |
| `BACKUP_ENCRYPTION_KEY` | *(vide)* | Clé de chiffrement des dumps, **dédiée** (jamais `INSTANCE_SECRET_KEY`) : 32 octets en base64, `openssl rand -base64 32`. Posée, chaque dump est chiffré avant d'atteindre le disque ; vide, il est écrit en clair et le démarrage le signale. Mal formée, **le démarrage est refusé** |
| `BACKUP_FREE_SPACE_FACTOR` | `3` | Place libre exigée sur le volume, en multiples de la taille du dernier dump. En dessous, la sauvegarde compte comme **un échec** (alerte, état visible) alors que le dump est écrit. `0` désactive le contrôle |

Après chaque dump, l'application le **relit en entier** avec `pg_restore` (binaire `PG_RESTORE`), sans toucher à la base ; un dump chiffré est déchiffré pour l'occasion, ce qui prouve aussi qu'il est complet. Un dump illisible ou tronqué **fait échouer la sauvegarde**, avec un message qui le dit : il est écarté, et il ne chasse aucune bonne copie de la rotation. Si la relecture elle-même est impossible (`pg_restore` introuvable, délai dépassé), la sauvegarde échoue aussi mais le dump est **gardé**, et rien n'est supprimé cette nuit-là. L'espace libre du volume figure dans la carte *Prêt pour l'événement*.

> Une variable changée dans `.env.prod` n'est lue qu'à la **création** du conteneur : `docker compose restart` ne la relit pas, faites `docker compose up -d --force-recreate app`.

`docker-compose.prod.yml` règle aussi **`TZ`** (défaut `Europe/Paris`) sur les deux conteneurs. Il n'entre pas dans les deux planifications de nuit, qui ont chacune leur fuseau, mais décide de **la limite du jour** partout ailleurs : quels créneaux sont « déjà commencés » donc figés pendant l'événement, l'ouverture et la fermeture de la collecte de disponibilités et de la foire aux échanges, l'heure des PDF, la date des fichiers exportés. Il doit être celui de l'événement : en UTC, tout basculerait une à deux heures après minuit, heure de Paris.

### Préparer le répertoire

Le répertoire doit appartenir à l'**uid 1000**, l'utilisateur du conteneur. `docker-compose.prod.yml` y monte `./backup`, à côté du fichier compose : c'est aussi le répertoire qu'un outil externe (borgmatic, restic…) recopie hors machine. **Créez-le avant le premier démarrage**, sinon Docker le crée en `root` et la première sauvegarde échoue sur un refus d'écriture :

```bash
mkdir -p backup && sudo chown 1000:1000 backup
```

> Le répertoire survit au conteneur, **pas à la machine**. Une sauvegarde qui ne quitte jamais l'hôte protège de la fausse manipulation, pas de la perte du serveur : recopiez `./backup` ailleurs, chiffré.

### Chiffrer les sauvegardes

Un dump porte des noms, des dates de naissance de mineurs et des adresses : posez `BACKUP_ENCRYPTION_KEY` dans `.env.prod` (`openssl rand -base64 32`) et chaque dump est chiffré **pendant** qu'il s'écrit. Aucun fichier en clair, même temporaire, n'existe dans `BACKUP_DIR` : le fichier s'appelle `planning-AAAAMMJJ-HHMMSS.dump.enc`. *Paramètres › Instance* dit si les copies sont chiffrées.

- **La clé est celle des sauvegardes seules**, distincte de `INSTANCE_SECRET_KEY` : la perte de l'une ne prive pas de l'autre, et la confier à qui restaure n'ouvre pas les secrets de l'instance. Rangez-la **hors de la machine et hors des sauvegardes** (un coffre de mots de passe) : une copie chiffrée dont la clé dort à côté ne protège de rien.
- **Sans clé, rien ne change** : dumps en clair, avec un avertissement au démarrage. La rotation compte les deux suffixes, et un dump en clair d'avant l'activation coexiste avec les copies chiffrées ; un fichier déposé à la main sous un autre nom n'est jamais touché.
- **Changer de clé ne touche pas aux anciennes copies** : les anciennes copies restent lisibles avec l'ancienne clé, que `scripts/restaurer.sh` accepte pour une seule commande (voir plus bas). Gardez l'ancienne clé tant qu'une copie qu'elle protège est conservée.
- Le chiffrement est authentifié : une clé fausse, un fichier tronqué ou altéré est **refusé en entier**, jamais restauré à moitié.
- Il ne remplace pas la copie hors machine : un `./backup` chiffré qui reste sur l'hôte ne survit pas à l'hôte.

#### Le format, pour le lire sans l'application

AES-256-GCM par blocs, en flux : un en-tête de 16 octets (`PLBK`, la version `0x01`, la taille des blocs sur 4 octets big-endian, 7 octets aléatoires), puis des blocs de `taille + 16` octets (le dernier peut être plus court). Le nonce d'un bloc est les 7 octets de l'en-tête, son rang sur 4 octets big-endian et `0x01` si c'est le dernier bloc, sinon `0x00` ; les données authentifiées sont les 16 octets de l'en-tête. Le rang et l'octet final font échouer un fichier tronqué, réordonné ou prolongé. Avec Python et la bibliothèque `cryptography` :

```python
# Déchiffre un .dump.enc sans rien de l'application (pip install cryptography).
# Usage : BACKUP_ENCRYPTION_KEY=<clé> python3 dechiffrer.py planning-….dump.enc planning.dump
import base64, os, struct, sys
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

aes = AESGCM(base64.b64decode(os.environ["BACKUP_ENCRYPTION_KEY"]))
f = open(sys.argv[1], "rb")
header = f.read(16)
assert header[:5] == b"PLBK\x01", "pas une sauvegarde chiffrée"
size = struct.unpack(">I", header[5:9])[0]
prefix = header[9:16]
block, i = f.read(size + 16), 0
out = open(sys.argv[2] + ".part", "wb")
while True:
    following = f.read(size + 16)
    last = not following
    # Une clé fausse, un fichier tronqué ou altéré lève InvalidTag : la sortie partielle est supprimée.
    try:
        out.write(aes.decrypt(prefix + struct.pack(">IB", i, last), block, header))
    except BaseException:
        out.close()
        os.remove(sys.argv[2] + ".part")
        raise
    if last:
        break
    block, i = following, i + 1
out.close()
os.replace(sys.argv[2] + ".part", sys.argv[2])
```

### Suivre l'état de la sauvegarde

*Paramètres › Instance* montre le dossier, la rétention, la prochaine sauvegarde, les fichiers présents et le compte rendu de la dernière tentative, succès comme échec. Un interrupteur la **suspend** ; seul `BACKUP_DIR` la met en service.

**Une nuit en échec prévient l'administration par e-mail** : `MAIL_ADMIN` reçoit la date de la tentative, la raison, la date de la dernière sauvegarde réussie et le nombre de nuits consécutives en échec. Un second message part à la première réussite suivante.

- Rien ne part quand la sauvegarde est suspendue, que `BACKUP_DIR` est vide (un choix, pas une panne) ou que `MAIL_ADMIN` est vide (l'application le dit une fois au démarrage). Si le SMTP est en panne, l'échec d'envoi est journalisé et rien de plus.
- Si c'est la base qui ne répond plus, le message part quand même : la dernière réussite est lue sur le plus récent dump du répertoire (« inconnue » s'il n'y en a aucun), et les nuits non enregistrées sont comptées dès que la base répond de nouveau, tant que l'application n'a pas redémarré.
- L'exception part aussi au suivi d'erreurs quand `SENTRY_DSN` est renseigné. Une instance qui ne tourne plus du tout ne peut pas s'alerter elle-même : c'est le rôle de [la sonde externe](surveillance.md#sonder-lextérieur).

### Si la sauvegarde échoue sur un refus d'écriture

- **Conteneur passé de l'uid 1001 à 1000** : le volume appartient encore à l'ancien utilisateur, et le compte rendu de *Paramètres › Instance* montre le refus. Reprenez la propriété une fois, pile arrêtée : `sudo chown -R 1000:1000 backup`. Une installation qui utilisait le volume nommé `planning_backups` (monté sur `/backups`) y garde ses anciens dumps : recopiez-les une fois.

  ```bash
  docker run --rm -v planning_backups:/old -v "$PWD/backup":/new \
    alpine sh -c 'cp -a /old/. /new/ && chown -R 1000:1000 /new'
  ```

- **Répertoire `/backups` devenu `/backup`** : un `.env.prod` qui écrit encore `BACKUP_DIR=/backups` **continue de fonctionner**, l'image faisant de `/backups` un lien vers `/backup`. Recopiez les anciens dumps comme ci-dessus et écrivez `BACKUP_DIR=/backup`, sans urgence : le lien est une compatibilité.

## 2. Sauvegarder à la main

Avant une mise à jour ou un geste risqué, le bouton **« Sauvegarder maintenant »** de *Paramètres › Instance* prend une copie tout de suite, sans toucher au serveur. Il n'apparaît que lorsque `BACKUP_DIR` désigne un répertoire, il est réservé aux administrateurs de l'instance et refusé sur une instance de démonstration. La copie s'écrit en arrière-plan : vous pouvez quitter l'écran, qui indique « en cours » puis la réussite ou la raison de l'échec. Elle porte un nom à part, `planning-manuel.dump` (`planning-manuel.dump.enc` quand `BACKUP_ENCRYPTION_KEY` est posée : elle est chiffrée comme celles de nuit, aucun fichier en clair n'existe même un instant), que la rotation de nuit ne compte ni n'efface ; une nouvelle sauvegarde manuelle remplace la précédente, quel que soit son suffixe, **seule la dernière est gardée**. Une seule sauvegarde s'écrit à la fois, celle de nuit comprise : si la nuit tombe pendant une sauvegarde manuelle, elle l'attend jusqu'à 30 minutes puis s'exécute ; passé ce délai, la nuit compte comme une sauvegarde en échec (affichée, comptée dans la série, alertée). Comme les copies de nuit, elle n'est jamais téléchargeable : `scripts/restaurer.sh` la propose dans sa liste.

Depuis le serveur, à la main :

```bash
docker compose -f docker-compose.prod.yml --env-file .env.prod exec -T postgres \
  pg_dump -U festival -d festival --format=custom \
  > "planning-$(date +%Y%m%d-%H%M).dump"
```

Le service s'appelle `postgres`, la base et son propriétaire `festival`, fixés par `docker-compose.prod.yml` et non par `.env.prod`. Rythme conseillé : **quotidien hors événement, horaire pendant** ; le volume est petit, ce qui coûte cher est la journée de saisie perdue.

> Un dump contient des **données personnelles de mineurs** : noms, dates de naissance, adresses électroniques, disponibilités. Chiffrez-le au repos, rangez-le hors de la machine, ne le déposez jamais sur une instance de démonstration ni dans un ticket.

## 3. Restaurer

**La restauration n'est pas une fonctionnalité de l'application, et c'est délibéré** : elle se fait sur la base PostgreSQL, par vous, sur l'hôte. Sauvegarder, c'est le `pg_dump` de nuit ; échanger un jeu de données, c'est le scénario YAML.

Le dépôt livre un **script guidé**, `scripts/restaurer.sh`, à lancer depuis le répertoire de `docker-compose.prod.yml` (bash et `docker compose`, rien d'autre) :

```bash
tmux new -s restauration                              # d'abord : voir la note ci-dessous
scripts/restaurer.sh                                  # liste les dumps du volume, demande lequel
scripts/restaurer.sh planning-20260308-040000.dump    # un dump du volume, nommé
scripts/restaurer.sh --fichier ./copie.dump           # un fichier de l'hôte
scripts/restaurer.sh --essai planning-20260308-040000.dump   # l'exercice, sans toucher la production
```

Faites l'exercice une fois, à froid : **`--essai`** restaure dans un conteneur temporaire de l'image du service `postgres` de la pile (même majeure que la production), supprimé en fin d'exécution, et affiche la durée, le nombre d'éditions et la version du schéma. Le script enchaîne :

| Étape | Ce qu'elle fait |
| --- | --- |
| Déchiffrement | un fichier `.dump.enc` (reconnu à son en-tête, pas à son nom) est **déchiffré en entier** par le programme de l'image applicative, avec `BACKUP_ENCRYPTION_KEY` de `.env.prod`, avant tout arrêt : une clé fausse ou un fichier tronqué ou altéré s'arrête là. Une **ancienne clé** se donne pour cette seule commande : `BACKUP_ENCRYPTION_KEY=<ancienne clé> scripts/restaurer.sh planning-….dump.enc` |
| Contrôle | le fichier est **lu en entier** par `pg_restore` : un fichier qui n'est pas un dump `--format=custom`, ou un dump tronqué, est refusé **avant** tout arrêt. La version du schéma du dump est comparée à celle des migrations de l'image : un dump **plus récent** est signalé et une confirmation demandée (`PLUS-RECENT`, réputée donnée sous `--oui`). Une version du schéma **illisible** (dump ou image) est **refusée**, `--essai` compris, rien n'étant touché : vérifiez le dump et l'accès à l'image, ou passez `--sans-controle-version` pour restaurer sans ce contrôle. La pile doit tourner, et le volume avoir la place d'un dump de précaution |
| Précaution | dump de l'état actuel, `planning-avant-restauration-AAAAMMJJ-HHMMSS.dump` (`.dump.enc`, chiffré avec la même clé, quand `BACKUP_ENCRYPTION_KEY` est posée), dans le volume. La rotation l'ignore : il **ne s'efface jamais seul**, supprimez-le une fois la restauration validée. Son nom est affiché : c'est le chemin du retour |
| Confirmation | le script dit ce qui sera écrasé (base `festival`, instance `PUBLIC_URL`) et demande de taper `RESTAURER` (`--oui` pour une procédure écrite) |
| Restauration | arrêt de `app`, base supprimée puis recréée, `pg_restore` en **une seule transaction** qui s'arrête à la première erreur, relance de `app`. Échec ou interruption (Ctrl-C, SSH coupé) : le dump de précaution est restauré avant la relance, si bien que l'application ne redémarre jamais sur une base vide ou à moitié restaurée |
| Vérification | attente que `app` redevienne `healthy` (`/q/health/ready`), durée de l'interruption affichée |

> **Lancez le script dans `tmux`** (ou `screen`, ou `nohup … > restauration.log 2>&1 &`) en SSH : une session qui tombe ne laisse pas la base à moitié restaurée, le script remet le dump de précaution et relance l'application même sans terminal.

Sur un **autre serveur** PostgreSQL, créez d'abord les deux rôles de l'application (`CREATE ROLE planning_application NOLOGIN; CREATE ROLE planning_app LOGIN PASSWORD '…' IN ROLE planning_application;`) : les droits du dump les nomment, et `pg_restore` s'arrête sans eux. Sur le même serveur, ils existent déjà.

La base est **recréée** plutôt que nettoyée (`--clean`), qui ne supprime que les objets présents dans le dump : restaurer un dump plus ancien que le schéma laisserait les tables des migrations suivantes, que Flyway rejouerait pour échouer. `pg_restore` et `pg_dump` viennent du conteneur `postgres`, donc de la même majeure que le serveur ; le volume des sauvegardes est lu par un conteneur jetable de l'image applicative, si bien que le script marche aussi quand l'application ne démarre plus. La copie de travail est effacée en sortie ; rien ne quitte l'hôte.

### Restaurer un dump plus récent que l'image

Un dump plus récent que l'image déployée (retour arrière d'image, dump d'une autre instance) porte un schéma en avance sur les migrations de l'image, et l'application refusera de démarrer dessus ([les retours arrière](mettre-a-jour.md#une-base-en-avance-sur-limage)). La restauration le signale **avant** tout arrêt et demande confirmation ; le bon geste est presque toujours de déployer d'abord l'image de la version du dump (`APP_VERSION`).

### Ce que la restauration fait perdre

Restaurer pendant l'événement perd toutes les écritures postérieures au dump, d'où le rythme horaire conseillé. Les **sauvegardes avant vidage** d'une édition ([décision 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)) reviennent telles qu'à l'heure du dump `pg_dump`. Rejouer un **export SQL de l'application** (outillage de test, plus proposé à l'opérateur) les **efface toutes**, pour toutes les éditions : l'import supprime chaque édition avant de la réécrire, sans rien sauvegarder avant.
