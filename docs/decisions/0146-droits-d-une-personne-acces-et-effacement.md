# 0146 — La demande d'une personne : l'administrateur choisit l'issue à chaque fois, après avoir vu les deux

- **Statut** : accepté, implémenté
- **Date** : décembre 2026
- **Portée** : écran « Demande d'une personne », `service/rgpd/`, copies avant vidage, versions du planning, destinataires des publications, journal de conservation
- **Prolonge** : [0145](0145-purge-automatique-de-la-conservation.md) (le journal de conservation et l'inventaire des tables d'édition), [0084](0084-sauvegarder-l-edition-avant-de-la-vider.md) et [0112](0112-la-copie-avant-vidage-est-un-export-yaml-avec-son-plan.md) (les copies avant vidage), [0001](0001-cloisonnement-par-edition.md) (tout est partitionné par édition)

## Contexte

Un bénévole, souvent mineur, écrit « donnez-moi tout ce que vous avez sur moi »
ou « effacez-moi », et l'organisateur doit répondre dans le mois. La procédure
était manuelle : supprimer la fiche, puis chaque copie avant vidage de son
édition qui la portait. Or une même personne a **une fiche par édition**, parfois
sous deux adresses ou deux orthographes, et ses données se répartissent sur une
trentaine de tables (affectations, échanges, déclarations, envois de courriel,
journal par identifiant), dans les versions du planning et les publications, et
dans les copies avant vidage. Une procédure à la main oublie une table, et
personne ne s'en aperçoit.

## Décision

**Ni l'anonymisation ni la suppression n'est la valeur par défaut.**
L'administrateur choisit à chaque demande, après un aperçu qui montre *les
deux* issues : ce que chacune toucherait (lignes par sorte d'objet, par
édition) et ce qu'aucune ne peut toucher. La raison tient à ce que les deux
issues répondent à des situations que l'application ne peut pas distinguer :
une personne qui a travaillé trois étés et dont les heures nourrissent
l'équité, les plafonds des mineurs et le bilan d'une édition passée ne se
supprime pas sans coût pour l'organisation, qui a alors un intérêt légitime à
garder une fiche vide ; une personne qui demande l'effacement d'une fiche
saisie par erreur, ou qui n'a jamais travaillé, n'a rien à gagner à voir
survivre un fantôme. Un défaut déciderait à la place de l'administrateur, qui
est le seul à connaître la demande. Le bouton n'est actif qu'après l'aperçu et
après l'enregistrement de qui demande.

**L'anonymisation garde la fiche, ses heures et ce que lisent les statistiques
d'équité, et ne laisse rien qui identifie directement.** Le nom et le prénom
deviennent un libellé construit de l'identifiant seul (« Personne A12 »), l'adresse
et le téléphone sont vidés, les deux jetons (espace et abonnement) sont
remplacés par des valeurs aléatoires, les contacts d'urgence et le représentant
sont supprimés, ainsi que les sessions, les codes d'accès, les appareils
abonnés et les alertes ; les textes libres écrits par ou sur la personne (note
de déclaration, motif et commentaire d'un échange, raison d'un ajustement qui la
nomme) sont vidés, le nom et l'adresse d'un destinataire de publication
aussi. **La date de naissance est gardée telle quelle**, et l'aperçu le dit :
c'est elle qui décide du régime mineur ou majeur du plan, qu'un âge arrondi
ferait changer. Les textes libres de l'organisation qu'on ne peut pas rattacher
à une personne (notes de siège, commentaires de relecture d'une journée,
libellés de versions) ne sont pas cherchés : l'aperçu le dit aussi.

**La suppression retire la fiche et laisse le plan cohérent.** La place tenue
est vidée (une place sans animateur est la façon qu'a le modèle de dire « non
pourvue »), le verrou est levé, un ajustement qui n'a plus deux personnes est
supprimé et la raison de ceux qui restent est vidée, la personne sort des listes
de coéquipiers des autres et des cibles d'une publication planifiée.

**Les versions du planning et les publications ne gardent pas la personne, et
on y retire plutôt qu'on n'y supprime.** Une version est un instantané de
sièges : la supprimer ferait perdre à l'édition le plan que ses animateurs ont
reçu, la référence d'un jour écoulé et la comparaison de deux publications. À
la suppression, on y *vide* donc le siège de la personne (son identifiant devient
`null` dans le contenu) ; à l'anonymisation l'identifiant reste, il désigne une
fiche qui n'identifie plus personne. Les destinataires d'une publication, eux, portent un
nom et une adresse écrits en clair : ils sont **anonymisés** (libellé construit de
l'identifiant, adresse vidée) quand la fiche reste, **supprimés** quand elle s'en
va, le compte des envois d'une publication passée perdant alors la ligne de
cette personne, ce que le coût d'un nom en clair justifie.

**Les copies avant vidage qui contiennent la personne sont supprimées, dans les
deux cas.** Une copie est un export complet, pas un document qu'on nettoie à
moitié : la garder, c'est garder le nom, l'adresse, le téléphone et la date de
naissance, et la restaurer ferait revenir la personne. Elle est reconnue en la
lisant comme l'import la lit — un animateur de même identifiant, de même nom ou
de même adresse que l'une des fiches confirmées —, et jugée sur son texte
quand elle ne se lit plus, pour ne jamais être gardée par accident. L'aperçu les
liste avant. On y perd un filet de sécurité de l'édition ; c'est assumé, et
l'administrateur peut en reprendre une autre avant.

**Les sauvegardes de nuit ne sont pas touchées, et l'aperçu le dit.** Une
sauvegarde est un fichier chiffré de toute l'instance, qu'on ne rouvre pas : y
effacer une personne reviendrait à la restaurer dans une base qu'il faudrait
ensuite repasser. Elles roulent (`BACKUP_RETENTION`) et la personne en sort à
leur rotation ; la durée est celle que l'aperçu affiche. Il en va de même des
papiers, archives et courriels déjà téléchargés ou envoyés, hors de portée.

**La demande couvre plusieurs fiches, que l'administrateur confirme.** La
recherche (adresse ou nom, sans accent ni casse) passe édition par édition, par
`EditionContext.executeIn`, dans les éditions que le compte voit — jamais par
une requête sans prédicat d'édition — et *propose* : deux orthographes ou deux
adresses sont deux candidats, que l'administrateur coche ou non. La sélection
survit à plusieurs recherches.

**Qui demande, et comment son identité a été vérifiée, sont une étape
obligatoire et consignée.** Deux listes fermées — la personne ou son représentant
légal (une demande pour un mineur peut venir de lui) ; pièce d'identité, courriel
depuis l'adresse connue, connu de l'organisation, autre justificatif —, jamais un
champ libre, qui finirait par contenir un nom. L'export, l'anonymisation et la
suppression sont refusés sans elles.

**Chaque export, anonymisation et suppression écrit une ligne par édition au
journal de conservation** (`EXPORT_PERSONNE`, `ANONYMISATION_PERSONNE`,
`SUPPRESSION_PERSONNE`) : la nature, la date, le nombre de lignes touchées et leur
décompte par table, l'édition et le compte qui a agi, la réponse aux deux listes
fermées. Jamais un nom, une adresse ni l'identifiant de la fiche. Les lignes sont
écrites édition par édition, dès que chacune est faite : un échec plus loin ne
laisse aucune opération sans trace. L'historique des actions reçoit les trois
mêmes entrées, sans identifiant de fiche.

**Refusée pendant un calcul, ouverte quelle que soit la phase.** L'atterrissage
d'un calcul réécrit les animateurs de son problème et ramènerait la personne : la
demande est refusée tant qu'un calcul tient l'une des éditions qu'elle couvre,
par l'appel explicite `refuseIfSolving` fait édition par édition (l'annotation
`@RefusedWhileSolving` résout l'édition unique d'une requête, et celle-ci n'en
désigne aucune). La phase d'une édition (préparation, calcul, publiée, terminée) ne
bloque rien, et c'est un test de `GelReferentielStructuralTest` qui le dit : la loi
n'attend pas la fin de l'événement. La règle de l'édition active ne s'applique pas :
rien ne sort de l'application.

**Réservée à l'administrateur, refusée sur une instance de démonstration, sans
outil MCP.** La ressource est `@InstanceOnly` ; un organisateur, même de toutes
les éditions, et un lecteur sont refusés. Sur une démonstration tout l'écran est
refusé, recherche comprise (`@RefusedOnDemoInstance`, que
`DemoInstanceStructuralTest` connaît), car rien n'y est réel. Aucun outil MCP :
les noms ne sortent pas par là, et l'exclusion est argumentée dans les tests.

**L'export est un seul PDF lisible, toutes les éditions confirmées ensemble,
produit côté serveur avec OpenPDF.** Un export brut de données personnelles :
`Cache-Control: no-store`, jamais servi à un lecteur, mêmes précautions que la
feuille de régie. Il couvre chaque table de l'inventaire ; les identifiants de
session et d'accès, les empreintes et les jetons n'y sont jamais imprimés.

**Un inventaire par personne, lu dans la base.** `PersonDataCatalogue` dit, pour
chaque table qui porte la personne, la colonne, ce que l'export en montre et ce
que fait chaque issue ; `PersonDataInventoryTest` lit le catalogue de la base,
comme `EditionDataInventoryTest` le lit pour l'édition, et échoue par son nom sur
toute colonne qui nomme une personne (`animateur_id`, `demandeur_id`,
`cible_id`, un acteur, une adresse, un téléphone…) que ni l'export ni l'effacement
ne couvre, sauf exclusion écrite avec sa raison. Les comptes des organisateurs sont
hors de ce périmètre : ils ont leur pseudonymisation ([0145](0145-purge-automatique-de-la-conservation.md)).

## Conséquences

- La procédure manuelle de `rgpd-limites-a-consigner.md` devient l'écran ; la
  limite qui reste à consigner est celle des sauvegardes de nuit, jusqu'à leur
  rotation.
- Une table qui porte une personne et que personne n'a classée fait échouer la
  construction : ajouter une table de personnes, c'est écrire sa ligne au
  catalogue avec son export et son sort.
- Supprimer ou anonymiser enlève un filet (copies avant vidage) que l'administrateur
  peut vouloir garder : l'aperçu est là pour qu'il le voie avant.
- Les statistiques d'équité survivent à l'anonymisation et pas à la suppression :
  c'est la différence qu'on demande à l'administrateur de peser.

- Une demande sur plusieurs éditions n'est pas atomique, et le dit : chaque
  édition s'écrit dans sa transaction, la réponse donne l'état de chacune (faite,
  déjà faite, en échec avec une phrase sans nom), un échec ne défait pas les
  autres, et rejouer la demande saute les fiches déjà parties ou anonymisées. Le
  garde-fou des calculs est reposé juste avant chaque édition. La recherche se
  fait en POST, un nom ou une adresse n'ayant rien à faire dans une adresse web
  (journaux du proxy, historique du navigateur), et refuse plus de 200 fiches
  plutôt que de les couper en silence.

## Alternatives écartées

- **Anonymiser par défaut, ou supprimer par défaut** : un défaut décide à la place
  de l'administrateur, seul à connaître la demande et ce que l'organisation doit
  garder.
- **Supprimer les versions du planning qui contiennent la personne** : perdre le
  plan reçu par les animateurs, la référence du réalisé et la comparaison des
  publications, pour un identifiant qui ne dit rien une fois la fiche partie.
- **Nettoyer les copies avant vidage au lieu de les supprimer** : réécrire un
  fichier de restauration sans le laisser cohérent est pire que de le perdre.
- **Réécrire les sauvegardes de nuit** : revenir à les restaurer, ce que
  [0015](0015-sauvegarde-par-pg-dump-restauration-hors-application.md) refuse
  d'offrir.
- **Un champ libre pour dire comment l'identité a été vérifiée** : il se remplirait
  d'un nom.
- **Un outil MCP** : les noms ne sortent pas par là.
