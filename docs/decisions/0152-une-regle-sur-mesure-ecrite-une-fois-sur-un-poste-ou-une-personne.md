# 0152 — Une règle sur mesure s'écrit une fois, sur un poste ou sur ceux d'une personne

- **Statut** : proposé (preuve de mécanique, rien n'est livré dans le build par défaut)
- **Date** : décembre 2026
- **Portée** : lots de règles fournis hors du catalogue, moteur direct, constraint streams, page Règles du planning
- **Prolonge** : [0087](0087-un-second-moteur-de-recherche-arbitre-par-timefold.md) (chaque règle du catalogue s'écrit deux fois), [0106](0106-obligatoire-est-un-niveau-reglable-par-edition.md) (niveau réglable par édition)

## Contexte

Une instance peut avoir besoin d'une règle que ni les règles du catalogue
(activer, doser, régler un seuil, choisir le niveau), ni les exceptions ad hoc,
ni une typologie servant de qualification ne savent exprimer. On ne sait pas
laquelle. Il faut que la mécanique d'accueil soit prête et éprouvée avant
qu'elle n'arrive, sans forker le cœur.

Écrire une règle coûte aujourd'hui deux écritures : le constraint stream, qui la
définit, et le terme du moteur direct (0087), que le test différentiel tient égal
au premier. C'est le prix du moteur direct par défaut ; il est raisonnable pour
une règle livrée avec le produit, pas pour une règle apportée par un tiers.

## Décision

1. **Une interface de lot** (`RuleBatch`), découverte par `java.util.ServiceLoader`
   : elle fonctionne dans l'application et dans le worker, qui n'a pas de
   conteneur CDI, et ne demande ni bean ni configuration. Le build par défaut
   n'en charge aucun.
2. **Deux formes de règle.** La plus simple, **sur un seul poste** (`SingleSeatRule`).
   La règle ne regarde qu'un poste et la personne qui le tient, et rend une
   pénalité entière positive ou nulle : une fonction pure de deux vues en
   lecture seule (`SeatView`, `PersonView`). La seconde, **sur les postes d'une
   personne** (`PersonWeekRule`) : les qualités de la personne (`PersonView`),
   tous les postes qu'elle tient en vues `SeatView` triées (date, début, fin,
   identifiant), et les **jours de l'événement** ; une pénalité entière positive
   ou nulle. Elle n'est appelée que pour une personne tenant au moins un poste,
   et comptée seulement si l'un d'eux n'est pas passé (« compté, non reproché »).
   Les deux formes sont des variantes d'une interface commune `BatchRule` qui
   porte les métadonnées : on n'en ajoute pas une troisième sans que les deux
   moteurs la lisent (un test le vérifie).
   - **Les jours de l'événement** sont la liste triée des dates sur lesquelles
     tombent les postes du problème, pourvus ou non : un créneau sans poste ne
     nomme aucune date, et c'est le seul endroit où le problème les porte. Les
     deux moteurs la déduisent du problème, sans base ni bean. Elle sert à
     distinguer un jour de repos d'un jour sans créneau : une édition fermée le
     mercredi n'a pas de mercredi, travailler mardi puis jeudi n'y fait pas un repos.
   - **Aucun repère de personne.** `PersonView` ne porte ni nom, ni prénom, ni date
     de naissance, **ni identifiant** : une règle ne peut pas viser quelqu'un.
     Viser quelqu'un est le rôle des exceptions ad hoc et des verrous, que
     l'application écrit, journalise et montre. Et l'identifiant ne tiendrait
     pas : l'application le remplace par un pseudonyme avant d'envoyer le problème
     au worker, puis recompte le plan avec les vrais ; une règle qui le lit
     rendrait deux scores et ferait échouer le calcul.
   - **Le statut mineur révèle quelque chose.** `minor` (pour la forme « un poste », la
     personne est mineure le jour du poste ; pour la forme « une personne », elle
     l'est un jour au moins de l'événement, quels que soient les postes qu'elle tient,
     de sorte que la valeur ne bouge pas avec la recherche) est gardé parce que le régime mineur/majeur est légal et qu'une
     règle peut en dépendre. Croisé avec la date du poste, il dit le jour des 18 ans
     de qui les fête pendant l'événement. Le worker n'apprend rien de plus : la
     date de naissance qu'on lui envoie est une date de substitution de la même
     tranche d'âge, sauf pour qui change de tranche pendant l'événement, dont la
     vraie date part, faute de mieux. Mais **les vues sont un contrat entre parties
     de bonne foi, pas un bac à sable** : un lot tourne dans la JVM de l'application,
     avec toute sa classpath, et c'est du code que l'exploitant a choisi de croire.
3. **Écrite une seule fois, évaluée par les deux moteurs.** Côté Timefold, chaque
   règle de lot devient un constraint stream généré (les postes pourvus et non
   passés, la pénalité de la fonction). Côté moteur direct, la règle sur un poste est un terme de la
   table statique, calculé une fois par couple (poste, animateur) ; la règle sur
   les postes d'une personne est lue avec le coût de cette personne, recalculé en
   entier chaque fois qu'un coup la touche ; les règles de lot prennent les indices qui suivent les constantes de l'énumération fermée
   `Rule`. Les deux appellent la même fonction, et le test différentiel tient les
   scores égaux, règle par règle.
4. **Les métadonnées sont complètes ou le démarrage échoue** : nom en camelCase,
   niveau par défaut, catégorie, description et libellé court en français et en
   anglais, activée par défaut, niveau réglable ou non. Deux règles de même nom,
   entre deux lots ou entre un lot et le catalogue, arrêtent le démarrage avec un
   message qui nomme la règle et les lots. **Une règle de lot ne se range pas dans
   une catégorie légale ou protégée** du catalogue (comparée sans accents ni casse, ou
   commençant par « légal » ou « sécurité ») (il n'existe pas de liste
   fermée de catégories, les autres sont libres) : elle serait présentée, et
   confirmée avant d'être éteinte, comme une règle de droit.
   **Une règle qui lève, ou rend moins que 0 ou plus que sa borne, est une erreur
   qui nomme la règle et son lot** : les deux moteurs refusent pareil un appel
   isolé. La borne est `MAX_PENALTY` (100) par appel pour une règle sur un poste,
   et `MAX_PENALTY` par poste tenu pour une règle sur les postes d'une personne
   (qui somme sur tous ses postes) : les deux dépensent au plus 100 points par
   poste de l'édition, soit, au poids maximal de 500, 5e4 points souples par
   poste. Le moteur direct sait ordonner exactement 5e8 points souples, partagés
   par toutes les règles souples : `gamme-25` (5 339 postes) en dépense au plus
   2,7e8, `extreme-02` (6 480 postes) 3,2e8, `extreme-04` (2 400 postes, 171 postes
   par personne) 1,2e8, soit 53 %, 65 % et 24 % de la limite. Pour une règle seule, elle est atteinte à
   10 000 postes (46 000 au niveau moyen, limite 2,3e9) : au-delà, une règle qui
   rend sa borne partout est refusée par le moteur direct (« le score sort de ce
   que le moteur sait ordonner », qui nomme les lots chargés), lisiblement et
   sans rien corrompre, là où Timefold l'accepte. Une règle éteinte n'est appelée par
   aucun des deux moteurs. Un lot n'est pas appelé que sur des couples éligibles — le moteur direct remplit sa table sur tous les
   couples (poste, animateur), là où Timefold ne voit que les postes pourvus — et
   ne lit pas le catalogue à son chargement, qui n'existe pas encore.
   **Une règle en échec arrête le calcul sur un refus lisible** : une règle qui
   lève ou rend hors bornes donne un `409` à l'écran et un job en échec qui porte
   la phrase de la règle (la règle, son lot, la classe de l'exception), jamais le
   texte propre au lot, qui peut nommer n'importe quoi. Le classement est le même
   quand le calcul tourne sur la machine de calcul : le worker le signale par le
   code `REGLE_DE_LOT_EN_ECHEC` de son statut, jamais par son texte. Ce n'est pas
   compté comme une panne de l'application ; le détail complet n'est que dans le
   journal de la machine où la règle a tourné.
5. **Un dossier de jars, par une variable d'environnement** (expérimental).
   `RULE_BATCHES_DIR`, lue directement de l'environnement (le worker n'a ni
   configuration ni CDI), nomme un dossier dont `RuleBatches.load` ajoute les jars à
   son `ServiceLoader` par un `URLClassLoader` dont le parent est le chargeur du
   contrat. Vide ou absente, rien ne change. Un dossier illisible ou sans jar, un
   jar sans lot : démarrage refusé, avec une phrase qui le nomme. L'application et le
   worker doivent charger les mêmes lots : l'empreinte des lots chargés (les
   `lot/règle`, chacun suivi des 12 premiers chiffres hexadécimaux du SHA-256 du
   jar qui le porte, triés ; `classes` pour un lot lu depuis un dossier de classes
   ou dont le jar n'a pas pu être condensé, qui ne se distingue alors que par ses
   noms) voyage dans l'enveloppe de l'échange, et le worker refuse
   d'emblée un problème préparé avec d'autres lots en nommant la différence, plutôt
   que de rendre un plan dont le score serait refusé à l'arrivée. Une instance de
   démonstration ne force rien : c'est là qu'on l'essaie.
6. **La règle entre dans le catalogue**, donc dans `GET /api/constraints` et sur la
   page Règles du planning : activation, niveau et importance par édition, comme
   une règle livrée.

## Pourquoi pas les autres options

- **(a) Écrite deux fois par l'auteur du lot.** Le moteur direct n'est pas une
  interface publique : ses structures aplaties changent avec ses optimisations, et
  une divergence est un échec du solveur, sans repli. Demander à un tiers de tenir
  deux écritures d'accord avec un test interne, c'est lui faire porter le coût du
  moteur.
- **(b) Timefold seul.** Cela oblige à rendre le moteur direct optionnel dès qu'un
  lot est présent, donc à perdre sa vitesse précisément chez l'instance qui a une
  règle de plus, ou à laisser le moteur direct ignorer la règle, ce qui est
  l'inverse de ce qu'il garantit : il fait rescorer son plan par Timefold et échoue
  sur un score différent.

## Conséquences et limites

- Deux formes seulement. Une règle sur une équipe à un moment (un poste, les
  autres du même créneau) demande un autre état incrémental dans le moteur direct
  et n'est pas décidée ici.
- Le moteur direct recalcule en entier le terme d'une personne que touche un
  coup. Ordres de grandeur, sur `gamme-18` (14 jours, 132 animateurs), descente
  semée d'un million de coups, une JVM neuve par passe, sur une machine en partie
  occupée : la dispersion entre passes est grande, seuls les rapports comptent.
  - Sans lot : de l'ordre de 350 000 coups/s (médiane, trop dispersée pour mieux
    dire). Une passe se rejoue par `./mvnw test -Pscenario-tests
    -Dtest=HandSearchThroughputTest
    -Dthroughput.scenario=gamme-18-14j-35stands-132animateurs-effectifs-par-fenetre.yaml
    -Dthroughput.warmups=0 -Dthroughput.passes=1 -Dthroughput.moves=1000000`,
    lancée autant de fois qu'on veut de passes.
  - La règle `eviterJourneeIsolee` du lot d'exemple, allumée : 195 000 à 212 000
    coups/s sur six passes (dispersion de 8 %), soit environ 1,7 fois plus lent.
    Les vues des postes sont construites une fois (elles ne dépendent pas de
    l'occupant, un rang calculé une fois les trie) ; reste, à chaque coup, le tri
    des postes de la personne et la fonction de la règle, rappelée en entier.
  - Une règle sur un seul poste, allumée : débit inchangé, mais la construction
    du problème (`FlatProblem`) passe d'environ 46 ms à 126 ms (2,7 fois), la
    fonction étant évaluée pour chaque couple poste-animateur.
  - Un lot chargé dont la règle est éteinte : aucun coût visible.

  Les lignes « avec lot » ont été mesurées avec un banc jetable, non versionné :
  `HandSearchThroughputTest` ne charge pas de lot et n'allume pas de règle, et
  aucune commande du dépôt ne les rejoue telles quelles.
- Le texte anglais est exigé et conservé, mais l'API et la page ne servent encore
  que le français, comme pour les règles livrées.
- Pas d'option par règle, pas de versionnage du contrat, pas de chargement à
  chaud : un lot est une dépendance de la classpath, une instance à la fois.
- Un lot retiré alors que la base garde un réglage de ses règles : l'application
  démarre, et le dit dans le journal (les noms réglés en base que le catalogue ne
  connaît pas), sans refuser.
- Un lot retiré est toléré à l'import : `ScenarioDomainMapper` laisse de côté un nom
  de règle absent du catalogue, et l'import, la validation du fichier et la
  restauration de la copie d'avant vidage le nomment dans un avertissement qui cite
  `RULE_BATCHES_DIR`. Le réglage ignoré n'est pas écrit, et celui que l'édition gardait
  pour la règle reste tel quel, que le fichier la cite ou non : on remet le jar, puis
  on règle la règle de nouveau. Les noms fusionnés ou retirés en 4.0 restent refusés
  par leur nom (0133).
- Le lot d'exemple (`examples/rule-batch/`, règle « journée isolée », éteinte
  par défaut) est un projet Maven autonome, hors du module de l'application : son
  jar n'entre ni dans le build par défaut ni dans l'image publiée. Le lanceur
  rapide de Quarkus fixe sa classpath au build, donc déposer un jar à côté ne
  suffit pas : d'où le dossier de la décision 5, monté dans l'application et dans le
  worker.
