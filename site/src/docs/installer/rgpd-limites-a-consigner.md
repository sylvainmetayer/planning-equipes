# Consigner au registre ce que l'instance conserve

Votre registre doit décrire les mesures telles qu'elles sont, sans prétendre qu'elles sont complètes. Les limites connues se consignent d'abord, les traitements plus larges (calcul déporté, rapport de conformité, contacts d'urgence) suivent.

## Aucune purge automatique

La durée annoncée est tenue à la main, à date fixe (procédure de purge de [`exploitation.md`](exploitation.md)). Le choix est délibéré (voir [décision 0016](repo:docs/decisions/0016-purge-manuelle-avant-automatisation.md)) : la tâche planifiée, son journal et le test de cascade viennent quand plusieurs instances tournent en parallèle. Consignez donc non pas « purge automatique : non », mais « purge manuelle, à date fixe, tracée au [journal des purges](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations) ».

## Les jetons d'accès dans les journaux du proxy

Les jetons d'accès voyagent dans le chemin de l'URL et atterrissent tels quels dans les journaux d'accès du reverse proxy, qui doivent être purgés ou écrits sans ces chemins (voir [ce qui reste à la charge du reverse proxy](securite.md#ce-qui-reste-à-la-charge-du-reverse-proxy)).

## L'abonnement à l'agenda

C'est le point le plus exposant après la purge manuelle : une adresse permanente qui, à elle seule, sert le planning publié d'une personne nommée (ses vacations, ses stands, ses coéquipiers) à qui la détient, sans second facteur. **Elle est communiquée volontairement à un tiers** : le fournisseur de l'agenda de l'animateur (Google, Apple, Microsoft, un serveur CalDAV…), qui la rappelle plusieurs fois par jour et en conserve le contenu selon ses règles. Ce destinataire n'est **pas** un sous-traitant de l'hébergeur : la personne le choisit pour son compte, et l'abonnement doit donc rester un geste explicite de sa part, jamais un envoi automatique.

- **Ce qui le borne** : le jeton est distinct de celui de l'espace et n'ouvre **qu'un document en lecture** ; il fait 122 bits d'aléa ; la personne le **révoque elle-même** depuis son espace ; il disparaît avec sa fiche ou son édition ; le contenu n'est que le plan **publié**, rien que la personne n'ait déjà reçu.
- **Ce qui ne le borne pas** : rien n'expire, rien ne compte les accès, rien ne distingue le propriétaire d'un tiers qui aurait récupéré l'adresse. Une adresse qui a fuité reste exploitable **jusqu'à ce que quelqu'un la remplace**, et seule la personne concernée peut s'en rendre compte. Le bouton de remplacement de l'espace est donc une mesure de sécurité : consignez-le à ce titre et invitez les animateurs à s'en servir.

## L'affichage mural

L'écran montre des noms à quiconque passe devant : qui tient quel stand, maintenant et ensuite, pour la journée du jour.

- **Ce qui le borne** : par défaut le **prénom et l'initiale du nom** (le nom complet est un choix de l'organisation, lien par lien) ; ni téléphone, ni adresse, ni âge, ni motif d'absence ; la journée en cours seulement, et les lieux du lien s'il en est restreint. Le jeton n'ouvre que cette lecture, est **haché** en base, **révocable** depuis les Paramètres, rattaché à une édition et purgé avec elle. Il ne voyage ni dans l'export SQL ni dans l'archive de fin d'événement ; la mesure d'audience n'est pas chargée sur l'écran et le suivi d'erreurs le reçoit masqué.
- **Ce qui ne le borne pas** : l'écran lui-même. Une adresse photographiée sur la TV ou relevée dans un journal d'accès montre la même chose ailleurs jusqu'à sa révocation ; la date du dernier accès, dans la liste des liens, permet de le remarquer. Si l'écran est visible du public, la politique de confidentialité de l'instance doit le dire.

## Le numéro de téléphone

Facultatif, saisi sur la fiche ou importé d'une colonne du fichier d'animateurs, il sert à appeler un remplaçant le jour J. Il s'affiche sur la fiche et sur l'écran Aujourd'hui (session d'administration), et **nulle part ailleurs** : ni affichage mural, ni planning PDF, flux ICS ou CSV de référentiel, ni MCP (le test de confidentialité MCP refuse toute vue qui le porterait). Il voyage avec la fiche là où elle voyage entière : export SQL, sauvegardes et scénario YAML de l'édition, à traiter avec les égards d'un dump.

## Les sauvegardes, l'export SQL et l'archive de fin d'événement

- **Sauvegardes** : un dump complet, mineurs et jetons compris, existe en permanence sur le volume. Le registre doit le dire, et l'entrée n'est honnête que si l'externalisation chiffrée annoncée au socle existe réellement.
- **Export SQL** : plus étroit (il laisse dehors les accès et sessions d'espace, le journal et l'horloge), mais il porte les déclarations, les confirmations et les destinataires de publication, adresse comprise. Mêmes égards.
- **Archive de fin d'événement** (Fichiers, onglet Archive) : un seul ZIP réunit le planning global, les CSV Équité et Heures, les six référentiels (animateurs compris, avec dates de naissance et adresses), le scénario YAML de l'édition, la relecture de publication et les plannings individuels, mineurs compris. Une fois téléchargée, elle **échappe à toute conservation de l'application** (ni `JOURNAL_RETENTION`, ni la [purge annuelle](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations)) : sa garde et sa suppression reviennent à qui la détient. Elle ne couvre **que l'édition** de l'onglet (jamais le dump SQL, qui emporte toutes les éditions), ne contient **aucun jeton** (ni celui de l'espace, ni QR code, ni celui de l'abonnement ; un test le vérifie), et son manifeste `LISEZMOI.txt` rappelle son contenu, le responsable de traitement et la durée de conservation déclarés (clés `responsable-traitement` et `conservation` de `LEGAL_MENTIONS`).

## Les demandes de covoiturage

Une demande vit dans `declaration_coequipier` : les identifiants des coéquipiers nommés et le statut (en attente ou validée). L'organisation qui l'écarte, ou qui annule l'arrivée groupée validée, la **supprime** : il ne reste que la ligne du journal des actions, qui ne garde que l'identifiant. La clé étrangère sur le demandeur fait que sa fiche supprimée emporte ses demandes.

**L'archive de la 3.x.** La 3.x gardait en base une demande écartée ou annulée, avec un **motif libre écrit par l'administrateur à l'intention de l'animateur**. La 4.0 l'avait déplacée, motif compris, dans `declaration_coequipier_avant_4_0` : un texte sur une personne, tapé par une autre, que l'application ne lisait, ne montrait ni n'exportait plus. **La 5.0 supprime la table** (migration `V171`) : ce texte n'existe plus que dans les sauvegardes prises avant la montée, jusqu'à leur rotation ([purger et conserver](conservation-des-donnees.md#larchive-du-covoiturage-3x)). Retirez-la du registre une fois ces sauvegardes échues.

## Les déclarations de disponibilités

Une déclaration traitée, appliquée ou refusée, survit à sa décision, pour que l'organisation puisse dire *pourquoi* une fiche affirme ce qu'elle affirme et que l'animateur relise la réponse dans son espace. Elle n'a **aucune purge propre** : elle disparaît avec son édition (cascade sur `edition_id`), à la [purge annuelle](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations). Consignez donc **la durée de l'édition, pas davantage**.

La table ne porte aucune donnée nouvelle (dates, identifiants de typologie, un mot libre : les catégories de la fiche) et n'admet qu'une proposition en attente par personne. Le mot libre reste le point sensible : c'est le seul champ où quelqu'un peut écrire une raison de santé ou de famille que personne ne lui a demandée. Il part tel quel dans le dump nocturne **et dans le fichier que l'administrateur télécharge depuis les Paramètres** : même donnée, même finalité, mais une seconde voie qui quitte la machine à la main. Consignez-le **comme donnée en champ libre**, traitée avec la consigne de la rubrique sauvegarde de [`exploitation.md`](exploitation.md) : rien n'y est demandé, exigé ni exploité au-delà de la décision qu'il éclaire.

## Les envois automatiques de nuit

Le rappel de la veille, la relance de confirmation et la relance de la collecte des disponibilités partent d'une tâche planifiée, sans relecture humaine, vers des adresses d'animateurs, mineurs compris. Trois bornes se consignent telles quelles :

- rien ne part que de l'**édition active**, désignée explicitement par un administrateur (toute édition naît inactive, et son espace, son flux ICS et son affichage mural sont fermés) ;
- le rappel ne dit que ce qui a **déjà été publié** ;
- le journal `notification_planifiee` ne stocke **ni nom ni adresse**, seulement un identifiant d'animateur, joint à la lecture : une fiche supprimée laisse une alerte qui ne nomme plus personne. Sans purge propre, il disparaît avec son édition, à la purge annuelle.

## Les empêchements, les envois du planning et le résultat des courriels

- **Empêchement signalé** (`signalement_absence`) : une personne ne sera pas là un jour donné ou sur un poste. **Aucun texte libre** : le motif facultatif est une liste fermée (raison personnelle, transport, autre), pour qu'aucune raison de santé ou de famille n'y soit écrite. Le courriel à l'organisation nomme la personne, la journée, le poste et le motif ; celui qui répond à l'animateur ne porte que la journée et le poste, à sa propre adresse. La ligne suit la fiche, le créneau et le stand (cascade) et disparaît avec l'édition.
- **Note de siège** (`note_siege`) : une ligne libre de 280 caractères posée par l'organisation sur un siège du plan, pour passer une information (« elle a la clé de la réserve »). **Texte libre, donc une personne peut y être nommée** : l'écran avertit que toute l'organisation la lit. Elle ne part dans aucun courriel, espace, PDF, calendrier, affichage mural ni webhook, et l'historique ne garde que le nom du champ, jamais le texte. Elle suit la clé naturelle du siège (stand, jour, horaires), sans clé vers le stand : un siège disparu la laisse « orpheline », visible et supprimable. Elle est dans la sauvegarde SQL, absente d'une duplication d'édition et du fichier de scénario, et disparaît avec l'édition.
- **État de chaque envoi du planning** (`envoi_planning`) : par publication et par renvoi, une ligne par personne (parti, échoué, sans adresse, différé). Des **dates et des états seulement** : ni contenu (déjà dans `publication_destinataire`), ni adresse, ni message d'erreur du serveur de messagerie (il cite volontiers l'adresse refusée), remplacé par une cause courte.
- **Résultat de chaque courriel à un animateur** (`envoi_mail` : code d'accès, invitation à déclarer, relances, rappel, échanges, covoiturage, absences) : **un identifiant d'animateur, le nom du modèle, « parti » ou « en échec », une catégorie d'échec courte, une date**, sans adresse, contenu ni réponse du serveur. Ce n'est **pas un suivi de lecture** : aucun pixel, aucun lien traqué, « parti » veut dire remis au relais. Une modification de la fiche, n'importe laquelle, lève l'interdiction de relancer une adresse refusée : aucune empreinte de l'adresse n'est stockée. La ligne a **la purge de l'historique des actions** (`JOURNAL_RETENTION`, chaque nuit) et cascade avec son édition.

## Le responsable de stand

Le droit `RESPONSABLE_STAND` ajoute une catégorie de destinataires du planning publié, internes à l'organisation et désignés par l'organisateur ; c'est sa **minimisation** qui la rend tenable.

- Par défaut il lit **les horaires et les places à pourvoir** de ses stands, **sans aucun nom**. Un administrateur peut ajouter le **prénom et le nom** des animateurs prévus (réglage par défaut de l'édition, surchargeable stand par stand dans les deux sens, avec une date d'ouverture facultative avant laquelle seuls les horaires s'affichent). **Jamais** d'adresse, téléphone, date de naissance, âge ni statut mineur.
- Le périmètre est borné trois fois : les stands de son droit, l'**édition active** seulement, le plan **publié**. Ce plan est la **publication entière** en vigueur : une publication différée ou partielle ne se découpe pas par stand, le responsable voit donc ce que l'équipe a reçu. Un nom n'est jamais rendu pour un stand hors de son droit, même celui d'une personne qui y travaille aussi par ailleurs.
- Les réglages (`reglage_noms_responsable`, `reglage_noms_stand`) ne portent aucune donnée personnelle et reviennent au défaut sûr (horaires seuls) au vidage de l'édition et dans une édition dupliquée. Le périmètre d'un droit (`habilitation_stand`) suit `habilitation`, hors édition et hors export SQL ; le vidage ou la suppression de l'édition retire les droits de ses responsables.

## Les comptes des organisateurs

Les tables `compte` et `habilitation` gardent une **adresse e-mail**, un nom facultatif, les dates de création, de dernière connexion et de désactivation, les droits (rôle, édition, expiration) et, pour chaque désactivation ou retrait, l'**identifiant du compte** auteur. Un compte **local** garde en plus un **hachage bcrypt** (jamais le mot de passe) et sa date de choix ; les liens d'invitation ou de réinitialisation (`compte_jeton`, 72 h ou 1 h, un seul par compte, supprimé à l'usage) et les défis de connexion (`compte_defi`, dix minutes, avec le hachage du code reçu) ne sont stockés que hachés, et les lignes périmées partent à l'écriture suivante. Les mails du lien et du code passent par le relais SMTP de l'instance (sous-traitant déjà déclaré). Ce sont les données des **personnes qui administrent l'instance**, pas celles des animateurs.

- **Effacement** : l'application ne supprime rien, un compte se désactive et un droit se retire, pour que le journal garde un sens. À la demande d'une personne ou à l'expiration de la durée ci-dessous, l'exploitant **pseudonymise** la ligne par une opération SQL, jamais un `DELETE` : l'adresse devient `efface-<id>@invalide`, le nom est vidé, `mot_de_passe_hash` et `mot_de_passe_le` passent à `NULL`, les lignes de `compte_jeton` et `compte_defi` du compte sont supprimées. La ligne, ses droits datés et les références du journal restent, sans désigner personne.
- **Conservation** : un compte actif est gardé tant qu'il sert ; un compte désactivé l'est **deux ans** après sa désactivation (le temps de répondre à « qui avait accès ? » pour une saison), puis pseudonymisé.
- Tables de l'instance, hors édition, **absentes de l'export SQL** : une restauration ne transporte pas les comptes (restaurer ailleurs ouvrirait l'instance à des inconnus). L'historique des actions les désigne par **identifiant de compte**, jamais par adresse ni par nom.

## Les journaux : connexions et actions

- **Journal des connexions administrateur** (`journal_connexion`) : pour chaque tentative sur le formulaire (réussie, échouée, ou le verrouillage qu'elle déclenche), **l'horodatage et l'adresse IP du client**, rien d'autre (ni mot de passe, ni identifiant saisis). Table de l'instance, hors édition, à **la purge de l'historique des actions** (`JOURNAL_RETENTION`), absente de l'export SQL.
- **Historique des actions** (`journal_action`) : qui a fait quoi. Il ne stocke **ni nom, ni adresse, ni date de naissance** (un identifiant d'animateur au plus, l'identité étant jointe à la lecture) et **aucune valeur de champ** : une modification laisse les *noms* des champs qui ont bougé (« nom, email »), jamais ce qu'ils sont devenus. Il porte **une purge propre**, `JOURNAL_RETENTION`, quatre-vingt-dix jours par défaut, chaque nuit, et cascade avec son édition.
- **Les sorties de données** y sont tracées, ce qui permet de répondre, pendant toute la rétention, à « qui a sorti la liste des animateurs, mineurs compris, et quand ? » : chaque export de l'administration (PDF, archives, CSV nominatifs, référentiels, scénario YAML, dump de la base, refus compris) et chaque téléchargement de son planning (PDF ou ICS) par un animateur depuis son espace laisse une ligne : l'action, la date, l'auteur, le code HTTP et, pour un téléchargement d'espace, l'identifiant de l'animateur ; pour les archives, les noms des référentiels ou des parties emportés ; jamais le contenu. Les lignes voyagent aussi dans les sauvegardes de nuit (`BACKUP_RETENTION`) et dans tout dump exporté, qui les gardent à leur rythme.
- **L'export CSV du journal** (*Historique*, administrateur seulement) est une sortie de données qui échappe à la purge : l'historique des actions de l'édition et le journal des connexions peuvent être sortis par période, sans valeur, sans nom, sans jeton, les adresses de connexion tronquées (dernier octet d'une IPv4, 80 derniers bits d'une IPv6). L'export est lui-même une ligne de l'historique (la période, jamais le contenu). La durée de conservation du fichier, chez celui qui le garde, est à consigner au registre : l'application ne la borne plus.
- **L'auteur** : côté administration c'est « Administration » (l'application n'a qu'un compte, elle ne dit pas laquelle des personnes qui le partagent a téléchargé). L'animateur n'est **auteur** que si l'appel l'a prouvé (session ouverte par le code e-mail) ; une demande de code, un code erroné ou une écriture sans session sont inscrits au nom d'`ANONYME`, l'animateur restant **cible**. Un téléchargement d'espace **refusé avant toute preuve d'identité** (lien inconnu, code jamais saisi) n'écrit **rien** : détenir le lien ne prouve rien, et une lecture que n'importe qui peut répéter ne doit pas remplir la table.
- Échappent à la trace, avec leur motif dans `CatalogueActions`, les fichiers d'exemple et **l'abonnement au calendrier** (l'agenda le relit seul toutes les quelques heures : du bruit, pas une trace).

## L'import CSV des animateurs

Le tableur porte des noms, des dates de naissance (donc l'information qui désigne les **mineurs**) et souvent des adresses e-mail. L'application reçoit le fichier dans le corps de la requête, le lit en mémoire et ne l'écrit **jamais sur disque** (`service/backup/` reste le seul endroit où elle écrit) ni ne le conserve entre la prévisualisation et l'écriture. Elle ne garantit pas le **fichier source**, qui reste sur le poste de l'organisateur, dans sa messagerie et ses sauvegardes : consignez cette copie, avec la consigne de la supprimer après import.

## Ce que garde le navigateur

Le navigateur de l'organisateur est un lieu de stockage de plus, hors de la base et des sauvegardes.

- **Journal des bulles d'information** : 200 entrées dans le `localStorage` du profil, cloisonnées par édition, consultables depuis le fil d'alertes de l'accueil et **effacées au bouton *Se déconnecter*** (toutes éditions, et dans les autres onglets ouverts, prévenus de la déconnexion). Le message affiché à l'écran reste nominatif ; ce que le journal en garde **nomme un animateur par son identifiant seul**, titre comme message, jamais par nom, prénom ou date de naissance (l'absence marquée et le siège pourvu sur l'écran Aujourd'hui, les avertissements de saisie) ; la phrase qui dit qu'une personne est **mineure** (qui, en nommant le jour de ses 18 ans, permettrait de recalculer sa date de naissance) est **affichée sans être journalisée**. Limite : une session qui expire sans déconnexion laisse le journal en place jusqu'à la prochaine déconnexion ou au bouton du fil d'alertes.
- **Repère de dernière visite** : l'instant de la dernière ouverture de l'écran Échanges, une date par édition, sans aucune donnée de personne.
- **Adresse de retour après une session expirée** : la page de connexion reçoit l'adresse quittée dans la sienne (`/login?retour=…`), pour y ramener après reconnexion. Elle n'est écrite dans aucun stockage, mais reste dans l'historique du navigateur comme toute adresse, avec une éventuelle recherche par nom (`q=`). La durée restante de la session est lue du serveur et n'est pas conservée.
- **Notifications de l'espace (expérimentales)** : sur le téléphone d'un animateur qui les a activées, le navigateur garde son **abonnement** (l'adresse de son service de push et deux clés, hors de la base) et l'**autorisation** donnée au site, et l'application y enregistre un **service worker** (`/sw.js`, sans cache, sans hors-ligne). Désactiver les notifications dans l'espace retire l'abonnement du navigateur et du serveur ; l'autorisation se retire dans les réglages du navigateur. Côté serveur, l'adresse de l'appareil est chiffrée et part avec la fiche ([ce qui s'efface tout seul](conservation-des-donnees.md#ce-qui-sefface-tout-seul)).
- **Brouillons de formulaires** : la fiche animateur, la fiche stand, la consigne et l'ajustement manuel enregistrent, une seconde après la dernière frappe, ce qui n'est pas encore enregistré. Le brouillon d'une **fiche animateur** (identité, date de naissance, adresse) et celui d'un **ajustement manuel** (les animateurs qu'il nomme, sa raison en texte libre) ne sont écrits que dans le **`sessionStorage`**, qui meurt avec l'onglet ; ceux du stand et de la consigne, sans donnée personnelle, vont dans le `localStorage`. « Recharger », après l'enregistrement d'une autre session sur la même fiche, garde le brouillon pour la réouverture. Chaque brouillon est cloisonné par édition et par fiche (un au plus), **effacé** à l'enregistrement, à « Ignorer », à l'abandon confirmé et au bouton *Se déconnecter* (tous les brouillons, toutes éditions), et purgé **au-delà de 24 h** à l'ouverture de l'interface. La déconnexion est **annoncée aux autres onglets** (canal de diffusion, ou à défaut un événement de stockage sur une clé sans donnée) pour qu'ils effacent leurs brouillons de fiche animateur et d'ajustement. Aucun brouillon n'est envoyé au serveur, journalisé, exporté ni exposé au MCP. Limites : un onglet resté ouvert, session expirée comprise, garde la fiche jusqu'à la prochaine déconnexion ou purge des 24 h ; un navigateur sans aucun des deux mécanismes de diffusion ne purge que l'onglet qui se déconnecte.

## Les copies avant vidage

Avant chaque vidage (réinitialisation, import de scénario, restauration d'une sauvegarde), l'édition est recopiée dans `sauvegarde_avant_vidage` ([décision 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)) : **un export YAML** de l'édition (nom, prénom, date de naissance, adresse et téléphone de chaque animateur compris), son planning (sièges et verrous, par identifiants) en dernière section ([décision 0112](repo:docs/decisions/0112-la-copie-avant-vidage-est-un-export-yaml-avec-son-plan.md)). C'est une donnée personnelle au sens du RGPD, comme le scénario exporté, qui se restaure par l'import normal.

- **Conservation** : une copie par vidage (sauf état identique à la précédente), **aussi longtemps que l'édition**. La seule purge est la suppression de l'édition (cascade sur `edition_id`), donc la purge annuelle du [journal des purges](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations) : consignez la durée de l'édition. Un administrateur peut en supprimer une (`DELETE /api/planning/sauvegardes-avant-vidage/{id}`, journalisé).
- **Accès** : ni export SQL ni MCP ; seul un administrateur en liste, télécharge, restaure ou supprime une, par l'API. Le fichier téléchargé est un export complet, à garder comme la base. Téléchargement, restauration et suppression sont journalisés ; la simple liste (dates et origines, aucune donnée de personne) ne l'est pas.
- **Limite** : une fiche supprimée reste dans les copies prises avant sa suppression, et en restaurer une la fait revenir.

## L'effacement demandé par un animateur

Sur une édition encore active, il n'y a pas de procédure outillée : supprimez sa fiche à la main, **puis chaque copie avant vidage de son édition qui la porte** (`DELETE /api/planning/sauvegardes-avant-vidage/{id}` ; le plus simple est de supprimer toutes celles prises avant la suppression de la fiche). Une demande d'effacement ne se refuse pas au motif que l'événement n'est pas terminé.

## La duplication d'une édition

Dupliquer recopie les personnes, ce qui est voulu pour l'édition « plan canicule » créée en cours de festival, qui garde son équipe. Pour préparer 2027 depuis 2026 c'est l'inverse : cela recopierait noms, dates de naissance et courriels de personnes non réinscrites et ferait démarrer une nouvelle durée de conservation sur des données que rien ne justifie plus. La duplication accepte donc `avecAnimateurs=false` : la structure passe, les personnes restent, avec leurs compétences, indisponibilités, souhaits et ajustements manuels. Rien n'oblige à choisir ce mode : c'est une case à cocher, pas un garde-fou.

## Le calcul déporté envoie un problème pseudonymisé

Quand l'instance résout sur une machine louée ([`exploitation.md`](exploitation.md), « Résoudre sur une autre machine »), le problème quitte l'application le temps du calcul. **Ne partent jamais** : nom, prénom, adresse électronique, téléphone, jetons, textes libres. **Partent** : compétences, souhaits et jours d'indisponibilité de chaque animateur, sous un **identifiant tiré au hasard à chaque résolution**, et une date de naissance **de substitution** de la même tranche d'âge (moins de 16 ans, 16-17 ans, majeur), la date réelle seulement pour qui franchit 16 ou 18 ans pendant l'événement, la règle changeant alors de réponse.

Cela reste une donnée personnelle : la table de correspondance, gardée dans la base le temps du calcul, permet de rattacher les disponibilités à une personne. Consignez l'hébergeur de la machine comme **sous-traitant ultérieur**, la région choisie, et le fait que la machine ne garde rien sur disque et est détruite après usage. Un worker installé sur le site même ne change rien au registre.

## Le rapport de conformité nomme les personnes planifiées

Le rapport de l'inspection du travail (onglet *Conformité* du Diagnostic) liste, par nom, les heures, les plafonds applicables, les écarts aux règles légales et le statut de mineur de chaque personne planifiée, sans date de naissance, adresse ni coordonnées. Il n'est lisible que des administrateurs et des comptes titulaires d'un droit `RH` sur l'édition ; **chaque consultation et chaque export est écrit dans le journal des actions** (`CONFORMITE_CONSULTEE`, `EXPORT_CONFORMITE_PDF`, `EXPORT_CONFORMITE_CSV`), à la purge de ce journal. Le PDF et le CSV téléchargés relèvent de la conservation de l'organisation qui les produit ; le MCP ne les expose jamais.

## Le contact d'urgence et le représentant légal : un tiers, une table à part

Un animateur (ou son représentant légal) peut déposer le nom et le téléphone de la personne à prévenir en cas de malaise et, pour un mineur, de son représentant légal. Ce sont des **données d'un tiers qui n'a rien demandé** : la politique de confidentialité l'annonce, avec sa finalité (la sécurité des personnes pendant l'événement).

| Question | Réponse |
| --- | --- |
| Où ça vit | Table `animateur_contact`, à part de la fiche : l'animateur est lu par le scénario, les exports, le MCP et l'espace des collègues, et rien de tout cela ne doit en porter une ligne |
| Qui lit | Les administrateurs et le droit `RH` de l'édition ; l'animateur lit et modifie les siens dans son espace (*En cas d'urgence*) |
| Jamais dans | Scénario YAML, CSV et PDF d'export, ICS, archive, mails, MCP, espace d'un collègue, responsable de stand, liste des fiches |
| Journal | Chaque lecture et modification par l'organisation (`CONTACTS_CONSULTES`, `CONTACTS_MODIFIES`) et par l'animateur (`CONTACTS_MODIFIES_PAR_ANIMATEUR`) : des identifiants, jamais une valeur |
| Mineur sans représentant | Facultatif : un avertissement à la saisie (par identifiant, absent du journal des notifications du navigateur) et une ligne dans le rapport de conformité |
| Conservation | La fiche supprimée emporte ses contacts (cascade), comme la purge de l'édition. Une **duplication d'édition ne les recopie pas**. Un import de scénario garde les contacts des fiches qu'il conserve et emporte ceux des fiches qu'il retire ; une réinitialisation les efface tous et sa restauration ne les ramène pas (absents du scénario sauvegardé) |
| Sauvegarde | La sauvegarde nocturne `pg_dump` les contient, jamais téléchargeable. L'export SQL de l'outillage de test ne les emporte pas (`DELIBERATELY_NOT_DUMPED`) |
