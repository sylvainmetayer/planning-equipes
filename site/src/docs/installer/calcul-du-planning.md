# Régler le calcul du planning

> **En bref**
>
> - Vous fixez le budget de calcul de l'instance, vous la protégez contre l'enchaînement de calculs et vous dimensionnez la mémoire.
> - Il vous faut un hôte qui donne 2 Go à l'application et 512 Mo à PostgreSQL.
> - À retenir : le solveur est unique pour toute l'instance (une résolution à la fois, un seul cœur) ; une durée demandée au-dessus de `SOLVER_SECONDS_LIMIT_MAX` est refusée, jamais rognée.

Vous fixez le budget de calcul de l'instance, vous la protégez contre l'enchaînement de calculs, vous dimensionnez la mémoire et vous savez ce que fait le moteur de recherche. Le solveur est **un seul pour toute l'instance** : une résolution à la fois, toutes éditions confondues. Il n'utilise qu'un cœur : une machine plus rapide fait gagner du temps ([Résoudre sur une autre machine](calcul-sur-une-autre-machine.md)).

## Fixer le budget de calcul de l'instance

Ce que le calcul fait de ce temps est expliqué dans [combien de temps ça prend](/comment-marche-le-calcul/). Le budget est **un réglage d'instance**, le même pour toutes les éditions ; *Paramètres › Calcul* l'affiche sans le modifier.

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `SOLVER_SECONDS_LIMIT` | `900` | Durée maximale d'un calcul, en secondes |
| `SOLVER_UNIMPROVED_SECONDS_LIMIT` | `180` | Arrêt si le plan, déjà faisable, ne progresse plus depuis ce temps, en secondes ; `0` : jamais |
| `SOLVER_SECONDS_LIMIT_MAX` | `3600` | Durée maximale qu'un lancement peut demander (`?seconds=`, MCP), en secondes |

Une durée demandée au-dessus de `SOLVER_SECONDS_LIMIT_MAX` est **refusée** avec un message qui cite le plafond, jamais rognée en silence. **Le démarrage est refusé** si `SOLVER_SECONDS_LIMIT_MAX` est inférieur à `SOLVER_SECONDS_LIMIT`. `SOLVER_UNIMPROVED_SECONDS_LIMIT_MAX` est retirée en 4.0 : la poser n'empêche pas de démarrer et, depuis la 5.0, n'est plus signalée.

## Borner le nombre de calculs d'une instance publique

Le budget borne **un** calcul. Une instance ouverte à des inconnus, ou qui partage sa machine (une démonstration publique à côté d'une production), doit aussi borner combien on peut en enchaîner. Deux gardes, coupées par défaut, valent pour toute l'instance **et seulement si elle se déclare publique** :

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `PUBLIC_INSTANCE` | `false` | `true` : l'instance est publique. Elle applique les deux gardes ci-dessous et refuse de démarrer sans [mentions légales](mentions-legales.md) |
| `SOLVER_MAX_SOLVES_PER_HOUR` | `0` (aucune limite) | Calculs acceptés sur les 60 dernières minutes glissantes |
| `SOLVER_MAX_QUEUED_JOBS` | `0` (aucune limite) | Tâches qui peuvent attendre derrière celle qui tourne (« Planifier »), celle-ci non comprise |

Le quota compte chaque calcul **accepté au lancement**, quel que soit le chemin : résolution complète ou incrémentale, écran, API (`POST /api/solve` compris) ou assistant MCP, et la vérification du besoin par un calcul (le défaut de *Diagnostic › Besoin en animateurs*), qui est un vrai calcul. Un lancement refusé pour une autre raison ne compte pas ; une tâche planifiée puis retirée de la file, si. Au-delà, le lancement est refusé (`409`) par une phrase que l'écran affiche telle quelle (« Cette instance limite le calcul à 12 résolutions par heure. Prochaine résolution possible à 14:32. », l'heure dans le fuseau de `NOTIFICATIONS_TIMEZONE` ; la file pleine se refuse de même). Sur une instance qui n'est **pas** publique, les gardes ne font rien et l'application dit au démarrage qu'elles sont ignorées si vous les avez posées.

Le compteur et la file vivent **en mémoire** : un redémarrage les remet à zéro et **perd les calculs planifiés**. Au démarrage, ceux qu'une version précédente avait laissés en file ou en cours sont marqués **interrompus** dans l'historique, avec la raison sur la tâche et leur nombre au journal ; rien ne repart seul, relancez le calcul. Un calcul parti sur une machine distante est suivi de nouveau. Pour une démonstration, un ordre de grandeur : une douzaine de calculs par heure, une file de deux, et `SOLVER_SECONDS_LIMIT_MAX` abaissé à ce qu'un visiteur a la patience d'attendre.

## La mémoire de l'application

Le conteneur de l'application a besoin de **2 Go** (`mem_limit: 2g` dans `docker-compose.prod.yml`), PostgreSQL de 512 Mo : l'hôte doit pouvoir les leur donner. Le calcul est le seul gros consommateur, sa recherche locale allouant sans relâche. L'image règle la JVM par `JDK_JAVA_OPTIONS` :

| Option | Défaut de la JVM | Pourquoi |
| --- | --- | --- |
| `-XX:MaxRAMPercentage=75` | 25 % de la limite du conteneur | À 25 %, le tas plafonne à 512 Mo sous 2 Go et le solveur passe son temps à collecter. Trois quarts laissent le reste (métaspace, code compilé, piles, environ 200 Mo mesurés pendant un calcul) hors du tas |
| `-XX:+UseParallelGC` | G1, ou Serial sous deux cœurs ou environ 1,8 Go | Un collecteur fait pour le débit : un calcul qui alloue beaucoup y gagne, pour des pauses de l'ordre du dixième de seconde sans effet sur les écrans |

Sur une petite machine (Raspberry Pi 4, trois cœurs, image construite sur place pour arm64 : celle du registre ne vise que `linux/amd64`), ces options font évaluer à la recherche **plus de deux fois plus de coups par seconde** que les défauts sous 1 Go. Trois conséquences :

- 75 % suppose une limite de mémoire sur le conteneur. Sans limite (un `docker run` nu, un manifeste sans `resources.limits`), la JVM prend les trois quarts de la mémoire de l'hôte au détriment de PostgreSQL, et le collecteur parallèle rend rarement ce qu'il a pris : posez toujours une limite.
- Ne gardez pas 1 Go avec cette image : le conteneur risque d'être tué en plein calcul. Un hôte qui ne peut pas donner 2 Go redéfinit `JDK_JAVA_OPTIONS` avec un pourcentage plus bas et accepte un calcul plus lent.
- Pour changer ces options, redéfinissez `JDK_JAVA_OPTIONS` dans `environment:` ; la valeur remplace celle de l'image en entier, reprenez ce que vous gardez. `JAVA_TOOL_OPTIONS` ne convient pas : la JVM le lit avant la ligne de commande, la valeur de l'image gagne sur le tas, et un autre collecteur choisi là (`-XX:+UseG1GC`, que certains agents de supervision injectent) **empêche la JVM de démarrer** (« Multiple garbage collectors selected »), le conteneur redémarrant en boucle.

## Le moteur de recherche

Il n'y a qu'un moteur : les résolutions cherchent leur plan avec le moteur direct. Le choix de l'ancien moteur, `SOLVER_ENGINE`, est retiré en 6.0 : la variable n'est plus lue et le démarrage s'en plaint sans refuser de démarrer ([décision 0147](repo:docs/decisions/0147-le-choix-de-l-ancien-moteur-de-calcul-est-retire.md)). La vérification du besoin par un calcul suit ce moteur ; les résolutions « jusqu'à la faisabilité » restent sur Timefold.

Le moteur direct ([décision 0087](repo:docs/decisions/0087-un-second-moteur-de-recherche-arbitre-par-timefold.md), qui donne les mesures et la commande) atteint un plan sans écart dur trois à quatre fois plus tôt que ne le faisait la recherche de Timefold sur `festival-hivernal`, sans demander plus de mémoire sur une petite machine. Il n'est pas cru sur parole : chaque plan qu'il rend est re-scoré par les contraintes de l'application avant d'être enregistré.

- Une résolution qui repart du plan en place préfère y rester : à score égal, elle garde le titulaire trouvé au lieu d'échanger des animateurs que les règles ne distinguent pas. C'est une préférence de la recherche, pas une garantie siège par siège ; une résolution de zéro n'est pas concernée, et un plan publié reste protégé par sa propre règle.
- Un écart entre les deux scores fait échouer le calcul, avec un message qui donne les deux ; le plan enregistré n'est pas touché et rien ne bascule seul sur une autre recherche. C'est un défaut à signaler.
- Le moteur refuse de lui-même, par un message sur la tâche, ce qu'il ne sait pas scorer.

  | Refus | Quand |
  | --- | --- |
  | « l'animateur … est apprécié sur … typologies de jeu proposées par un stand, pour 64 au plus » | Une fiche porte plus de 64 appréciations sur des typologies qu'un stand propose |
  | « le siège … n'a pas de stand ou pas d'horaire complet » | Un créneau sans heure de fin |
  | « le siège … est tenu par un animateur absent du problème » | Un plan de départ qui nomme quelqu'un que l'édition ne connaît plus |
  | « … porte deux états », « … porte deux plafonds », « pas exactement un jeu de paramètres » | Un fait en double, qu'aucune table ne permet |
  | « … couples siège × animateur » | Plus de 15 millions de couples (15 000 sièges pour 1 000 animateurs) : la table du moteur n'y tient plus dans une petite machine. Une édition courante en compte moins d'un million. La tâche **échoue** sans repli ; une instance de cette taille n'est pas prise en charge |
  | « le score … sort de ce que le moteur sait ordonner » | Plus de 500 millions de points soft, ou un medium du même ordre : des poids démesurés |
