// Using the planning once computed: the review pass, the day-of mode, the
// views to read it by, and the keyboard shortcuts.
//
// One theme of the organisers' guide; `aide-content.ts` assembles the
// themes in reading order. Built lazily, never at module scope: `$localize`
// only resolves once `main.ts` has loaded the translation catalog.

import { buildRaccourcisNavigation } from '../../../core/keyboard-shortcuts';
import { HelpSection } from '../help-section';
import {
  lienSolve,
  lienAjustements,
  lienConsignes,
  lienFragilite,
  lienPauses,
  lienVerrouillages,
  lienVersions,
} from './liens';

export function buildOperationsSections(): HelpSection[] {
  return [
    {
      id: 'relecture',
      icon: 'fact_check',
      title: $localize`:@@aide.relecture.title:Relire le planning avant de publier`,
      summary: $localize`:@@aide.relecture.summary:Dire où en est chaque journée : à relire, relue ou figée.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.relecture.intro:Entre le premier planning qui tient et l'envoi aux animateurs, il y a une relecture : on ouvre les journées une par une, on regarde, on corrige. Sur douze journées, on finit par se demander « où en étais-je ? ». Sur la page Planning, le bouton d'état de la barre de relecture (« À relire », « Relue le… » ou « Figée ») ouvre le contrôle de la journée : choisissez « Relue » puis « Enregistrer l'état » pour enregistrer votre passage, avec la date et un commentaire si vous en laissez un. Le sélecteur de jour marque ensuite les journées relues ou figées, et l'onglet Calculer dit « 3 journées sur 12 », dès qu'un plan existe.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.relecture.journeeEntiere:L'état porte toujours sur la journée entière. Les filtres de la page changent ce que vous regardez, pas ce que vous enregistrez. Pour relire stand par stand, filtrez, parcourez, puis marquez la journée relue une fois le tour fait.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.relecture.verrou:« Relue » ne verrouille pas la journée : elle dit qu'un humain a relu, et laisse le calcul améliorer le reste. « Figée » pose un verrou de journée, visible dans Règles du planning, onglet Verrouillages : le calcul ne touche plus à aucun de ses sièges, et le choix demande une confirmation. Passer à « Figée » garde le commentaire de relecture.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.relecture.prerequis:La barre de relecture, sous le sélecteur de jour, compte en un seul chiffre ce qu'il faut regarder, sièges vides et pauses sans relais, et ce chiffre mène aux Problèmes du Diagnostic. Avant de relire, le contrôle de la journée affiche aussi les écarts aux règles obligatoires et les sièges reposant sur quelqu'un d'irremplaçable : les chiffres des onglets Problèmes et Fragilité du Diagnostic, filtrés sur la date. Aucun ne bloque : si vous savez pourquoi un siège reste vide, marquez la journée relue et écrivez-le dans le commentaire.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.relecture.resolution:Un calcul qui déplace un siège d'une journée relue retire cette relecture, et le récapitulatif le dit : personne n'a relu ce que le calcul vient d'écrire. Une journée figée garde la sienne, puisque rien n'a pu y bouger. Au moment de publier, le panneau de diffusion rappelle combien de journées non relues partiraient.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.relecture.changements:Ce qui a bougé ne se lit plus sur la page Planning. Depuis la dernière publication, c'est le tableau de Diffuser › Envoyer : une ligne par personne, avec les changements dans les phrases mêmes du courriel de publication, et « Ce qui change le » pour ne garder qu'un jour. Depuis le dernier calcul, c'est le résultat de l'onglet Calculer, qui dit ce que le calcul vient de réécrire : celui qui a réellement remplacé le planning enregistré, un calcul interrompu ou refusé ne déplaçant pas ce repère. Une personne gardée sur son stand avec des horaires rognés se lit « horaires modifiés », pas retirée puis nouvelle.`,
        },
      ],
      links: [
        { route: '/journee', label: $localize`:@@nav.link.journee:Planning` },
        { route: '/publication', label: $localize`:@@nav.link.diffuser:Diffuser` },
        lienVerrouillages(),
      ],
    },
    {
      id: 'consignes',
      icon: 'gavel',
      title: $localize`:@@aide.consignes.title:Consignes (arrêté, canicule)`,
      summary: $localize`:@@aide.consignes.summary:Fermer tous les stands sur une bande horaire de quelques jours, par décision, et rouvrir sur des fenêtres de compensation, sans rien détruire.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.consignes.intro:Un arrêté préfectoral tombe la veille au soir : de midi à 18 heures, plus personne dehors, pendant trois jours d'un événement qui en dure dix. Puis il est prolongé, puis levé. L'onglet Consignes de la page Règles du planning tient ce geste en une ligne par date : la bande fermée, le motif (obligatoire ; il est imprimé partout où la journée est dite modifiée) et les stands rouverts en compensation, le soir ou le matin.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.consignes.demain:« Fermer des stands demain », sur l'onglet Calculer et sur Aujourd'hui, ouvre le formulaire sur le lendemain. Pas sur aujourd'hui : une journée commencée garde la consigne qui l'a gouvernée.`,
        },
        {
          kind: 'steps',
          items: [
            $localize`:@@aide.consignes.etape.poser:Poser : choisissez un préréglage (« Plan canicule » : bande, motif, fenêtres par défaut) ou saisissez librement, puis les dates. Seuls les jours à venir de la grille sont proposés : une journée commencée garde pour toujours la consigne qui l'a gouvernée.`,
            $localize`:@@aide.consignes.etape.stands:Les stands sont lus pour la première date et la bande : ceux qui perdent des minutes arrivent pré-cochés avec les fenêtres par défaut et l'effectif hérité, c'est-à-dire le plus fort effectif perdu dans la bande. Un stand qui a posé des horaires datés ce jour-là est écarté, avec la raison, mais reste cochable. Chaque fenêtre porte son effectif (laissé vide, il est hérité) : un stand peut rouvrir à 2 le matin et à 7 le soir. Filtrez par nom, typologie, lieu ou premium ; « Appliquer à la sélection » règle d'un coup les fenêtres, ou l'effectif de toutes les fenêtres, des stands cochés affichés.`,
            $localize`:@@aide.consignes.etape.apercu:« Aperçu » dit, date par date, ce que l'écriture ferait : sièges et minutes avant et après, créneaux à ajouter ou à retirer, vacations sans siège, stands entrants et sortants, mineurs concernés, verrous et ajustements touchés, animateurs assis dans la bande, et si la validation de relecture sera retirée. « Enregistrer » envoie exactement la même demande.`,
            $localize`:@@aide.consignes.etape.modifier:Modifier remplace la consigne d'une date en place, Prolonger reprend sa bande, son motif et ses ouvertures sur d'autres dates, Lever la retire des dates choisies, et les créneaux qu'elle avait ajoutés partent avec leurs sièges. Les trois gestes sont prévisualisés, et refusés sur une date déjà commencée.`,
            $localize`:@@aide.consignes.etape.resolution:Le planning suit ensuite le chemin ordinaire : un calcul incrémental replace les gens sur les créneaux qui restent et sur ceux ajoutés, puis la publication annonce les journées aux horaires modifiés. L'espace animateur, le jour J et le PDF individuel affichent le motif sous la date, y compris pour la personne dont la bande a vidé toute la journée : elle lit « Repos » et la raison.`,
          ],
        },
        {
          kind: 'callout',
          title: $localize`:@@aide.consignes.callout.title:Rien n'est détruit`,
          text: $localize`:@@aide.consignes.callout.text:La bande ferme tous les stands, sans exception, au-dessus de leurs règles et de leurs exceptions datées. Elle ne ferme que cela : un stand non coché garde ses horaires hors bande. Les créneaux nominaux gardent leur identifiant, leurs sièges et leurs verrous ; les vacations de la bande deviennent simplement sans siège. Les créneaux manquants pour couvrir une fenêtre sont ajoutés et marqués « ajouté par consigne » ; les gabarits ignorent ces dates, affichées « sous consigne » plutôt qu'en écart. Les statistiques comptent les heures réellement travaillées, et une version emporte les consignes en vigueur à sa capture.`,
        },
        {
          kind: 'definitions',
          items: [
            {
              term: $localize`:@@aide.consignes.term.soirBloque:Le soir reste à moitié vide : la coupure repas`,
              text: $localize`:@@aide.consignes.def.soirBloque:Une fenêtre du soir derrière un après-midi raccourci (18 h-22 h derrière un 14 h-20 h devenu 18 h-20 h) demande deux personnes par siège tant que la coupure repas du soir (19 h-21 h) interdit d'enchaîner 18 h-20 h puis 20 h-22 h. Cela se règle dans la consigne elle-même, section « Fenêtres repas ce jour-là » : alignez la fenêtre du soir sur la compensation (18 h-22 h) en donnant la raison (les équipes ont mangé pendant la fermeture). Elle ne vaut que sur ces dates et part avec la consigne ; les paramètres de l'édition ne bougent pas. Puis relancez le calcul. L'autre levier est de rouvrir moins de stands le soir. Le repos quotidien de onze heures n'est pas en cause.`,
            },
            {
              term: $localize`:@@aide.consignes.term.relancer:Relancer après une consigne : verrouiller, puis tout recalculer`,
              text: $localize`:@@aide.consignes.def.relancer:Posez un verrou « journée » sur chaque journée à préserver, puis lancez un calcul complet : il repart du plan en place et ne touche qu'aux journées libres. Évitez ici la replanification incrémentale : elle garde tout siège dont le titulaire est encore disponible, y compris, après une levée, un après-midi redevenu 14 h-20 h à côté d'un autre siège, et elle n'échange que très lentement des sièges quand une soirée saturée en laisse un vide.`,
            },
          ],
        },
      ],
      links: [
        lienConsignes(),
        { route: '/journee', label: $localize`:@@nav.link.journee:Planning` },
        lienSolve(),
      ],
    },
    {
      id: 'alerte-meteo',
      icon: 'thunderstorm',
      title: $localize`:@@aide.meteo.title:Alerte météo`,
      summary: $localize`:@@aide.meteo.summary:Chaque matin, la prévision des lieux de l'événement ; un seuil franchi suggère un préréglage de consigne, que rien n'applique sans vous.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.meteo.intro:Paramètres, onglet Édition, carte « Alerte météo » : cochez « Surveiller la météo pour cette édition », puis réglez l'horizon (1 à 14 jours, 5 par défaut), les seuils de chaleur (33 °C par défaut) et de rafales (60 km/h), l'orage, et pour chaque phénomène le préréglage de consigne à suggérer. Chaque matin, à 6 h sauf réglage de l'exploitant, l'application lit chez Open-Meteo la prévision des lieux géolocalisés des stands ouverts, pour l'édition active seulement : une édition inactive, ou dont l'alerte est éteinte, n'interroge rien. Dupliquer une édition recopie ces réglages, alerte éteinte.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.meteo.alerte:Un seuil franchi lève une alerte : sur l'accueil, dans le fil d'alertes et de messages, par courriel à l'administration et par webhook. Elle nomme la date, le phénomène et le préréglage suggéré, ou la consigne déjà posée ce jour-là. « Préparer la consigne » ouvre l'onglet Consignes sur le formulaire rempli à cette date avec ce préréglage : rien n'est posé avant que vous ayez relu les stands et cliqué « Enregistrer ». Une alerte sur aujourd'hui dit la prévision, sans suggestion ni lien : une journée commencée ne prend plus de consigne. Une même prévision ne sonne qu'une fois, et de nouveau seulement si elle s'aggrave (deux degrés, dix km/h de plus, la grêle avec l'orage).`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.meteo.etat:La carte dit l'état de la dernière lecture : prévisions lues, « hors prévision » quand aucune date de l'événement ne tombe dans les seize jours qu'Open-Meteo prévoit réellement (une date simulée lointaine, par exemple), aucun lieu à interroger faute de lieu géolocalisé, ou service injoignable depuis une date ; la lecture reprend alors le lendemain, et un seul courriel d'avertissement part au deuxième jour d'échec. « Tester maintenant » interroge tout de suite avec les seuils de l'édition et affiche, jour par jour, les maxima et les seuils franchis, sans lever d'alerte. Données météo : Open-Meteo.com (CC BY 4.0).`,
        },
      ],
      links: [
        {
          route: '/parametres',
          queryParams: { onglet: 'edition' },
          fragment: 'meteo',
          label: $localize`:@@aide.lien.parametresMeteo:Paramètres › Alerte météo`,
        },
        lienConsignes(),
        {
          route: '/',
          fragment: 'a-traiter',
          label: $localize`:@@aide.lien.aTraiter:Accueil — À traiter aujourd'hui`,
        },
      ],
    },
    {
      id: 'jour-j',
      icon: 'emergency',
      title: $localize`:@@aide.aujourdhui.title:Aujourd'hui (jour J)`,
      summary: $localize`:@@aide.aujourdhui.summary:Le jour même : trouver qui manque, le marquer absent, le remplacer (créneau en cours compris) et prévenir les personnes concernées, sans relancer de calcul.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.aujourdhui.intro:Tous les autres écrans travaillent en amont. Celui-ci est pensé pour le jour même, debout dans l'allée, sur un téléphone. En tête s'affichent la date et l'heure du serveur, puis la recherche d'une personne, le numéro du jour, les stands ouverts et les vacations restantes, et des compteurs qui mènent chacun là où l'on s'en occupe : absents, sièges vides nouveaux et connus, échanges à arbitrer, personnes à prévenir, consigne du jour ; ceux qui sont à zéro tiennent en une phrase, « Rien à signaler ». En bas, « Afficher sur la TV » crée un lien d'affichage mural et montre son QR code ; « Fermer des stands demain » ouvre une consigne préremplie.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.aujourdhui.recherche:Le champ « Chercher une personne » trouve quelqu'un par son nom, son prénom ou son identifiant dès deux lettres, accents ignorés, avec son numéro de téléphone s'il est sur la fiche. « Marquer absent » le déclare indisponible sur les créneaux restants de la journée, et sur ceux-là seulement ; le même geste existe sur un siège, depuis le panneau Siège de la Journée.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.aujourdhui.enCours:Le créneau en cours se répare. Quelqu'un manque à 9 h sur 9 h-12 h et on le constate à 9 h 20 : son siège est coupé à 9 h 20. Ce qu'il a tenu reste à son nom (l'historique garde qui a tenu 9 h-9 h 20), et le reste du créneau devient une place à pourvoir, « Remplacer sur le reste du créneau ». Une place restée vide depuis le début du créneau n'est pas coupée : la personne qu'on y place la tient à partir de maintenant, et les minutes écoulées restent à personne. Seul un siège déjà terminé ne se modifie plus.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.aujourdhui.nouveau:« Nouveau depuis ce matin » réunit ce qui a changé depuis la publication : les sièges qu'une absence a ouverts, les empêchements signalés depuis les espaces et les alertes de l'affichage mural (la vacation qui commence dans la demi-heure avec un siège vide, la pause sans relais dans l'heure). « Places vides connues », estompées, sont les trous du planning tel qu'il a été publié ; « Qui peut tenir ce siège ? » y cherche aussi un remplaçant.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.journee:La journée commence à son premier créneau, pas à minuit. Une soirée qui se prolonge après minuit reste donc la même journée, et à une heure du matin l'écran affiche encore celle de la veille tant que son dernier créneau tourne. Quand plus rien ne tourne, l'écran le dit et n'invente pas de journée.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.refus:L'absence est appliquée en entier ou pas du tout. Elle est refusée, sans rien écrire, si l'un des sièges à libérer est verrouillé. Une absence est un jour entier : elle ajoute le jour aux indisponibilités de la fiche, quel que soit le créneau d'où elle part.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.suggestions:Pour chaque siège ouvert, l'assistant propose les remplaçants viables, du meilleur au moins bon, et n'en propose aucun qui casserait une règle obligatoire. Il évalue d'abord les vingt candidats éligibles les plus susceptibles d'être libres (personne de service à cette heure, puis personne qui travaille ce jour-là, puis le moins d'heures travaillées) et affiche toujours combien il en a évalués, pour qu'une liste écourtée ne se lise pas comme « il n'y a personne d'autre ». Si aucun ne convient, « Chercher plus loin » évalue les suivants, cent à la fois, jusqu'à trouver quelqu'un ou avoir essayé tous les candidats éligibles ; l'écran dit alors que personne ne peut tenir ce siège sans enfreindre une règle obligatoire. Appliquer une suggestion réaffecte ce seul siège.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.aujourdhui.horsJour:Hors du jour même, pour un siège encore à venir, la page Planning fait les mêmes gestes un par un : son panneau du siège simule un changement (un remplacement, un déplacement, un placement) avant de l'appliquer, libère, et marque absent sur ce créneau. Aujourd'hui reste l'écran de l'absence du jour, qui libère d'un coup tous les sièges restants de la personne.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.signalements:Un animateur peut signaler depuis son espace qu'il ne pourra pas venir, sur une journée ou sur un siège, même foire et collecte fermées ; vous en êtes prévenu par e-mail. Le signalement ne change rien au planning : « Empêchements signalés » les liste, du jour affiché à la fin de l'événement, avec le motif choisi : raison personnelle, transport ou autre, jamais un texte libre. « Marquer absent et remplacer » fait le geste du jour J sur la journée ou sur le seul créneau du siège, puis cherche les remplaçants ; « Classer » le range sans rien toucher. Tant que vous n'avez rien décidé, l'animateur peut l'annuler.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.signalementsSuite:L'animateur reçoit un e-mail quand vous tranchez : pris en compte, il n'est plus attendu ; classé, son planning ne change pas. Une organisation qui ne veut pas de ce geste l'éteint dans Paramètres › Édition, carte « Guichets » : le bouton disparaît des espaces, et les signalements déjà reçus ne s'affichent plus, ici comme dans les espaces, jusqu'à ce qu'on le rallume.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.aujourdhui.prevenir:Après un remplacement, l'écran dit combien de personnes ont un planning différent de celui qu'elles ont reçu, et « Prévenir les N personnes » leur envoie leur planning à jour, à elles seulement et après confirmation. C'est la publication ciblée de l'écran Diffuser : la version envoyée y est tracée comme les autres.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.trace:Chaque absence marquée est un ajustement manuel enregistré, avec sa raison, son auteur et son horodatage : elle se retrouve le lendemain sur l'onglet Ajustements des Règles du planning. Elle s'annule créneau par créneau ou d'un bloc, mais les sièges déjà réaffectés ne reviennent pas d'eux-mêmes.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.jourJ.mock.instance:Cet écran ne parle que d'aujourd'hui, ce qui le rend difficile à découvrir hors période. En développement, ou sur un serveur de démonstration ou de recette qui l'autorise, la carte « Date et heure simulées » de Paramètres, onglet Instance, pose la date et l'heure que le serveur considère comme maintenant ; un sablier apparaît alors dans la barre du haut et ramène au champ pour la modifier, et « Revenir à l'horloge de la machine » la lève. L'espace animateur suit la même horloge. Sur une instance de production, le réglage n'existe pas.`,
        },
      ],
      links: [
        { route: '/aujourdhui', label: $localize`:@@nav.link.aujourdhui:Aujourd'hui` },
        lienAjustements(),
        lienVerrouillages(),
      ],
    },
    {
      id: 'affichage-mural',
      icon: 'tv',
      title: $localize`:@@aide.mural.title:Affichage mural`,
      summary: $localize`:@@aide.mural.summary:Un écran pour la TV de la salle de contrôle : qui tient quel stand maintenant et ensuite, mis à jour chaque minute, sans session d'administration.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.mural.intro:Paramètres, onglet « Affichage mural » : donnez un libellé au lien (« TV PC sécurité »), choisissez au besoin les lieux à afficher (une TV par zone), puis créez-le. L'adresse n'est montrée qu'une fois : copiez-la ou scannez le QR code avec l'appareil qui pilote la TV. Perdue, elle ne se retrouve pas : créez un autre lien et révoquez l'ancien.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.mural.ecranAligne:L'écran regroupe les stands ouverts à cet instant par lieu. Chaque tuile montre la vacation en cours et la suivante, avec les noms : un siège libre depuis ce matin en rouge, un trou déjà connu à la publication estompé. Les stands fermés à cet instant ne prennent pas de tuile : une ligne les réunit par heure de réouverture. En bas, ce qui est nouveau, la vacation qui commence dans la demi-heure avec un siège vide, la pause sans relais dans l'heure et la consigne du jour, calculés comme sur l'écran Aujourd'hui. Les tuiles sont mesurées à l'écran, et quand tout ne tient pas, les pages tournent toutes les quinze secondes.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.mural.donneesAligne:C'est le planning enregistré qui s'affiche, pas celui envoyé aux animateurs : un remplacement fait depuis Aujourd'hui apparaît à la minute suivante, sans republier. Quand des plannings diffèrent de ce qui a été envoyé, l'écran le dit, avec le nombre de personnes concernées ; sinon il n'en dit rien. L'heure est celle du serveur, jamais celle de la TV. Si le réseau tombe, l'écran garde ce qu'il montrait et indique depuis quand il est hors ligne.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.mural.nomsDesambigues:Par défaut, l'écran montre le prénom et l'initiale du nom : tout le monde le voit dans la pièce. Deux personnes du jour qui se liraient pareil gagnent une deuxième lettre, puis le nom entier. Le nom complet pour tous est une option du lien, à choisir à sa création. Ni téléphone, ni âge, ni motif d'absence n'y figurent jamais.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.mural.securiteTableau:Le lien n'ouvre que cet écran, pour cette édition, en lecture seule. La liste des liens donne la date du dernier accès ; révoquer un lien coupe l'écran à sa lecture suivante, et supprimer l'édition emporte ses liens. Il ne répond que pour l'édition active : désactivée, l'écran affiche « Lien inconnu, révoqué, ou édition terminée ». Pour une affiche de la journée entière, ajoutez ?impression=1 à l'adresse et imprimez la page, qui devient un tableau des stands et des vacations. Sans lien, passez par « Imprimer » sur la page Planning, derrière votre session.`,
        },
      ],
      links: [
        {
          route: '/parametres',
          queryParams: { onglet: 'mural' },
          label: $localize`:@@aide.link.affichageMural:Paramètres › Affichage mural`,
        },
        { route: '/aujourdhui', label: $localize`:@@nav.link.aujourdhui:Aujourd'hui` },
      ],
    },
    {
      id: 'realise',
      icon: 'balance',
      title: $localize`:@@aide.realise.title:Réalisé vs planifié`,
      summary: $localize`:@@aide.realise.summary:Pendant et après l'événement, l'écart entre le planning publié et ce qui a été tenu, stand par stand et journée par journée.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.realise.reference:Chaque journée écoulée, une fois son dernier créneau terminé (vacation de nuit comprise), est comparée au planning publié en vigueur au début de cette journée, c'est-à-dire à l'ouverture de son premier créneau : une republication faite avant cette ouverture compte pour la journée, une republication en cours d'événement change la référence des journées suivantes, jamais celle des journées passées. Une journée pas encore terminée et les jours à venir ne sont pas comptés : il n'y a pas d'écart sur ce qui n'a pas encore eu lieu. Tant que rien n'a été publié, l'écran dit qu'il n'y a rien à comparer. Une journée commencée avant toute publication est comparée à la première publication faite après, et l'écran la signale : elle reste affichée, mais n'entre dans aucun total ni dans la mesure transmise à l'édition suivante, car cette publication contient déjà les changements de la journée, qui s'y liraient comme tenus.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.realise.declare:Le réalisé est déclaré : c'est le planning tel que l'outil l'a enregistré, absences marquées sur l'écran Aujourd'hui et remplacements compris, et un calcul ne peut plus réécrire le passé. Ce n'est pas un pointage de présence. Si l'instance laisse le passé modifiable, l'écran prévient que le réalisé n'est plus garanti.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.realise.compteurs:Pour chaque case : les sièges publiés ; les absences, c'est-à-dire les titulaires publiés marqués absents sur leur créneau ; les remplacements, sièges tenus par quelqu'un d'autre que la personne publiée ; les sièges restés vides, et les heures qu'ils ont coûtées. Un siège coupé en cours de vacation par une absence compte comme une absence : repris pour la suite, comme un remplacement ; laissé vide, comme un siège resté vide, dont seules les heures non tenues sont perdues. Une personne passée d'un créneau à un autre du même stand laisse son siège publié vide et en occupe un nouveau. Un siège retiré par une consigne, ou dont le créneau a été supprimé après la publication, est compté « retiré », jamais comme une absence. Un échange publié avant la journée n'est pas un écart. Une vacation de nuit appartient à la journée où elle commence.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.realise.detail:Une case ouvre la liste de ses vacations qui ont changé, avec les noms : ils ne s'affichent qu'ici. Les totaux par typologie comptent un stand à plusieurs typologies dans chacune. L'export CSV ne contient que les stands, les jours et les compteurs, aucune personne, et il est inscrit à l'historique des actions.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.realise.historique:Une fois le dernier créneau d'une édition passé, sa mesure est calculée puis gardée par typologie, une fois pour toutes, à la première lecture de l'écran, à celle des Versions de l'édition suivante ou à la suppression de l'édition : une correction faite après coup ne la modifie plus. Elle est conservée même si l'édition est supprimée. L'édition suivante, celle dont l'événement commence après, la retrouve sous le tableau de Versions du plan et, pour information seulement, dans une colonne de l'onglet Besoin du Diagnostic : aucun calcul ne la reprend. Une publication remplacée qui était en vigueur au début d'une journée écoulée ne peut plus être supprimée de Versions du plan : la supprimer réécrirait l'écart de cette journée.`,
        },
      ],
      links: [
        {
          route: '/mesures',
          label: $localize`:@@nav.link.mesures:Mesures d'édition`,
        },
        { route: '/aujourdhui', label: $localize`:@@nav.link.aujourdhui:Aujourd'hui` },
        lienVersions(),
      ],
    },
    {
      id: 'consulter',
      icon: 'calendar_month',
      title: $localize`:@@aide.views.title:Consulter le planning`,
      summary: $localize`:@@aide.views.summary:Chaque vue répond à une question différente ; choisir la bonne fait gagner du temps.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.views.intro:Toutes ces vues lisent le planning enregistré ; aucune ne lance de calcul. Tant qu'aucun calcul n'a tourné, elles le disent au lieu de rester vides.`,
        },
        {
          kind: 'definitions',
          items: [
            {
              term: $localize`:@@aide.views.term.planning:La page Planning`,
              text: $localize`:@@aide.views.def.planning:Le planning d'abord : le titre sur une ligne, puis le jour, les filtres et le rendu. Le jour se choisit sur un mini-mois dépliable, chaque case marquée de ses sièges vides, de sa relecture, de son verrou et de sa consigne ; « aujourd'hui » y est la date du serveur, jamais celle de votre ordinateur. Les filtres Stand et Animateur se tapent : deux lettres suffisent. Dessous, la barre de relecture et la consigne du jour, en une ligne chacune. « Imprimer » ouvre la journée entière mise en page pour le papier, celle de l'affichage mural, sans lien à créer ; « Afficher sur la TV », dans le menu « Plus », mène à Paramètres, onglet Affichage mural, où se crée le lien de la télévision et son QR code. Quatre vues : « Jour » (le rail, ou le tableau), « Stand » et « Personne » (tout l'événement lu stand par stand ou personne par personne) et « Carte » ; les filtres Stand, Animateur, Lieu et Typologie suivent d'une vue à l'autre. Le mois, le graphe des lieux, les Heures, l'Équité, les Jours de repos, la Heatmap et la Répartition des heures, autrefois des écrans à part, sont là. La comparaison de deux jours est retirée ; la lecture par typologie est celle de l'onglet Typologies de la page Stands, et les pauses se lisent dans les Problèmes du Diagnostic.`,
            },
            {
              term: $localize`:@@aide.views.term.day:Tableau de la journée`,
              text: $localize`:@@aide.views.def.day:Mode « Tableau » de la vue Jour (choisi à côté de « Jour », dans l'adresse : mode=tableau) : une journée en tableau sur toute la largeur : un stand par ligne, son lieu sous son nom, un créneau par colonne, un nom par étiquette et chaque siège vide en rouge. Un stand fermé sur un créneau le dit en gris, et une ouverture partielle donne simplement ses heures. Le nom d'un stand mène à sa fiche. C'est là qu'on corrige à la main : un clic sur un nom ou sur un « siège libre » ouvre à droite le panneau du siège (voir Panneau Siège ci-dessous), qui explique le siège et porte tous les gestes. « Déplacer vers… » y est toujours proposé : choisissez le siège libre où aller ou la personne avec qui échanger ; le serveur simule le geste et le refuse, en nommant la règle, s'il cassait une règle obligatoire, et un siège verrouillé ne bouge pas.`,
            },
            {
              term: $localize`:@@aide.views.term.railJour:Rail de la journée`,
              text: $localize`:@@aide.views.def.railJour:Mode « Rail » de la vue Jour, celui qui s'ouvre par défaut : la même journée vue par personne : une ligne par animateur, les vacations placées dans le temps. Les trous, les amplitudes et les enchaînements sautent aux yeux, et les lignes vides disent qui reste mobilisable ; celles marquées « indisponible » disent de ne pas solliciter la personne. Un clic sur une vacation ouvre le panneau de son siège. Au clavier, Espace sur une ligne l'ouvre sur sa vacation (sur la suivante si on appuie de nouveau). En pied, « Pourvus / besoin » donne heure par heure les sièges tenus sur les sièges ouverts, au plus fort de l'heure, comme le rapport de besoin les compte ; cette ligne suit le filtre Stand et ignore le filtre Animateur, et une heure sans siège ouvert reste vide.`,
            },
            {
              term: $localize`:@@aide.views.term.carteJour:Carte de la journée`,
              text: $localize`:@@aide.views.def.carteJour:La même journée sur la carte des lieux : un curseur temporel, et chaque lieu coloré selon ce qui s'y passe à cet instant : ouvert et pourvu, ouvert avec des sièges vides, ou ouvert sans personne. Les stands sans lieu géolocalisé sont listés à côté de la carte. Chaque pastille porte le nombre de personnes présentes, suivi des sièges prévus, et grandit avec l'effectif ; le survol détaille la répartition par stand. Sous la carte, la grille « Charge par lieu » croise chaque lieu avec les tranches de la journée (une tranche commence ou finit dès qu'une place s'ouvre ou se ferme) et donne dans chaque case présents / places, la dernière ligne faisant le total sur le site ; les stands sans lieu y ont leur ligne. Un clic ou Entrée sur une case place le curseur sur cette tranche. « Tout l'événement » passe à une colonne par jour, chaque case donnant le pic de la journée. Une personne en pause relayée reste comptée sur son stand ; un siège vide, ou libéré par une absence du jour J, ne compte personne.`,
            },
            {
              term: $localize`:@@aide.views.term.parStand:Stand`,
              text: $localize`:@@aide.views.def.parStand:La vue « Stand » de la page Planning : une ligne par stand, une colonne par journée (celles de la semaine du jour choisi ; « Ce jour » n'en garde qu'une, « Tout l'événement » les montre toutes, en couleur seule), et dans chaque case les personnes qui tiennent ses sièges. C'est la feuille qu'on tient d'habitude dans un tableur, avec ce qu'un tableur ne calcule pas. La case est colorée selon sa couverture : pourvue, partielle, vide en rouge ; un stand fermé ce jour-là est grisé et hachuré, ce qui n'est pas un manque. « Noms », « Compteurs » (2/2) ou « Couverture » (la couleur seule) choisissent ce que dit la case. À droite, les sièges à pourvoir, les pourvus, la part des heures-sièges tenue et les heures à pourvoir ; en pied, pour chaque journée, les sièges pourvus sur les sièges à pourvoir. Un clic ou Entrée sur une case ouvre le panneau du siège sur ce stand ce jour-là — son premier siège vide, sinon son premier siège) ; le nom du stand mène à sa fiche, et les flèches parcourent la grille.`,
            },
            {
              term: $localize`:@@aide.views.term.parPersonne:Personne`,
              text: $localize`:@@aide.views.def.parPersonne:La vue « Personne » : une ligne par animateur, une colonne par journée (la semaine du jour choisi, ce jour seul ou tout l'événement en couleur seule, comme par stand), et dans chaque case chaque siège de la journée, ses heures au-dessus de son stand, la case colorée selon ce que fait la personne (elle travaille, se repose ou était indisponible) ; un liseré marque une journée qui court jusqu'en soirée, et une case rouge une affectation posée sur une journée déclarée indisponible. Ce que chacun a reçu sur tout l'événement (heures, équité, paie) se lit dans le Diagnostic, onglet Charge. Il n'y a qu'une soirée dans l'application : l'heure réglée dans les paramètres légaux, que la légende rappelle. « Frise » dessine une barre proportionnelle par personne, qui tient un événement d'un mois sur un écran. Un clic sur une case ouvre le panneau du siège sur le premier siège de la personne ce jour-là ; son nom mène à sa fiche, dont la section « Charge et équité » lit ses indicateurs l'un sous l'autre à côté d'un radar qui a un axe par indicateur : heures, soirées, week-ends, sièges pénibles, souhaits satisfaits, et au choix jours fériés, appréciations, jours travaillés, plus longue série. Chaque axe va du minimum de l'édition, au centre, à son maximum, au bord ; le polygone plein est la personne, le pointillé la médiane, la zone grisée l'étendue. Plus loin veut dire plus chargé, sauf sur les axes marqués « ↑ mieux ». Un axe où tout le monde a la même valeur est dessiné au centre et dit « aucune dispersion ». « Comparer avec… » pose une seconde personne sur le même radar, pour arbitrer entre deux.`,
            },
            {
              term: $localize`:@@aide.views.term.repartitionHeures:Stand, Répartition des heures`,
              text: $localize`:@@aide.views.def.repartitionHeures:Le second rendu de « Stand » : ce qui pèse dans l'édition, en une image. Chaque rectangle est un stand, sa surface les heures-sièges à pourvoir sur la période, sièges pourvus et vides confondus, comptées sur la fenêtre réelle du siège : la pause d'une personne ne réduit pas le besoin de son stand. Sa couleur dit la part de ces heures réellement tenue, sur des seuils propres : critique sous 80 %, rayé en plus d'être rouge, partiel jusqu'à 99 %, pourvu à 100 %. La grille, elle, ne dit vide qu'une case que personne ne tient. Les stands se regroupent par lieu, ou par typologie : un stand qui propose plusieurs typologies est rangé une seule fois, sous leur combinaison (« Ambiance + Stratégie »), pour que les surfaces s'additionnent au total de l'édition. Quand un groupe écrase les autres, les plus petits se rangent sous « Autres ». Le filtre Lieu de la page s'y applique. Un clic agrandit un groupe, le fil d'Ariane ramène en arrière, et un clic sur un stand ouvre sa journée. Le tableau replié sous l'image donne les mêmes chiffres, stands à 0 h compris. Le sur-effectif n'y apparaît pas : le planning ne crée aucun siège au-delà du besoin.`,
            },
            {
              term: $localize`:@@aide.views.term.diagnostic:Diagnostic`,
              text: $localize`:@@aide.views.def.diagnostic:Ce qui bloque, ce qui manque, ce qui est fragile, en trois onglets : Problèmes, Besoin en animateurs et Risques, qui empile la Fragilité, « À former » et la Tension. Sous Problèmes, chaque carte dit où la règle mord (les trois stands ou jours les plus touchés, chacun ouvrant la page Planning sur ce stand et ce créneau, panneau du siège ouvert), qui elle vise (chaque nom ouvre sa fiche), puis les gestes qui la corrigent, dans l'ordre utile : « Qui peut tenir ce siège ? » s'ouvre sur place, et son « Placer » remplit le siège sans quitter le Diagnostic ; « Saisir la compétence » ouvre la grille filtrée sur la typologie ; « Ouvrir la fiche du stand » mène à son effectif et à ses drapeaux ; « Régler le plafond » ouvre la ligne de la règle. « Baisser l'importance » vient toujours en dernier, et disparaît quand l'importance est déjà au plus bas : ce n'est pas un geste qui corrige. La lecture du score reste en tête, en phrases, et ses chiffres sont au survol. Sous les cartes, « Où se concentrent les écarts » croise les écarts avec les journées, les stands ou les personnes, filtré sur la règle choisie par « Où se concentrent ces écarts ».`,
            },
            {
              term: $localize`:@@aide.views.term.tension:Tension`,
              text: $localize`:@@aide.views.def.tensionOnglet:Section de l'onglet Risques du Diagnostic, quand un planning est enregistré : journée croisée avec la tranche horaire, et dans chaque case les personnes réellement libres moins les sièges restés vides, croisées avec la fragilité. Une colonne par heure de début de la grille : un soir qui finit à 22 h en semaine et à minuit le samedi reste une seule colonne. La couleur suit le signe de la marge (rouge en dessous de zéro, vert au-dessus) et le cadre dit la gravité : double pour critique (des sièges vides que personne ne peut tenir, un siège qu'aucun autre ne pourrait reprendre, un stand sans spécialiste), épais pour élevée, pointillé pour surveillée. Une case peut donc être verte et critique : du monde à revendre, mais une personne irremplaçable. Le badge « 2 ⚠ » compte les sièges fragiles ; une case ouvre le panneau du siège de sa tranche sur la page Planning, et la pire tranche de chaque journée donne ses raisons. Une tranche déjà commencée est grisée.`,
            },
            {
              term: $localize`:@@aide.views.term.fiche:Fiche animateur`,
              text: $localize`:@@aide.views.def.fiche:Tout ce qu'on sait d'une personne sur une page, et tout ce qu'on fait pour elle depuis cette page. En tête, les gestes : « Copier le lien d'espace », « Envoyer son planning » (le même e-mail que la publication, pour elle seule, après confirmation), « Relancer », le PDF et l'ICS de son planning et « Modifier la fiche ». Précédent et suivant parcourent la liste de la page Animateurs telle que vous l'aviez filtrée et triée. Les huit sections se replient, et les trois premières sont ouvertes. Après l'identité et le contact viennent les disponibilités, sur une frise des jours. Un clic sur un jour, puis « Indisponible ce jour », écrit le jour dans ses indisponibilités et, si le planning enregistré la place ce jour-là, libère ses sièges de ce jour dans le même geste (un siège déjà commencé reste tel quel ; un siège verrouillé aussi, et la fiche le nomme avec le lien « Gérer les verrous »). Chaque siège libéré propose « Qui peut tenir ce siège ? », et « Annuler l'absence » rend le jour disponible sans rendre les sièges. Suivent le planning jour par jour (amplitude, vacations, coupures, pauses et trajets), avec « Verrouiller tout son planning » ou « Déverrouiller tout son planning », chaque vacation menant à la page Planning, son siège ouvert ; « Où la placer », les sièges vides du dernier planning enregistré où elle respecte les règles obligatoires, du plus favorable au moins favorable (règles obligatoires, puis qualité, puis préférences), chacun s'ouvrant dans la page Planning (la liste est bornée et dit quand elle est tronquée) ; la charge et l'équité, avec sa ligne de « Par personne », l'écart à la médiane et le radar, sur lequel « Comparer avec… » pose une seconde personne ; les compétences et souhaits, modifiables sur place ; la fragilité, avec « Verrouiller » et « Former » sur chaque siège fragile ; enfin les échanges et le suivi : publication, accusé, demandes, ajustements, verrous. Les chiffres sont ceux des écrans spécialisés, jamais recalculés. Tout nom d'animateur de l'application mène ici.`,
            },
            {
              term: $localize`:@@aide.views.term.hours:Besoin en animateurs`,
              text: $localize`:@@aide.views.def.hoursBesoin:L'onglet Besoin du Diagnostic : l'estimation du nombre minimum d'animateurs à recruter. Les heures de chacun, elles, sont dans l'onglet Charge. L'estimation se calcule avant tout calcul, à partir des seuls stands et créneaux, comme la plus grande de plusieurs bornes : le pic de sièges simultanés, ce pic prolongé de la pause légale, la charge de la semaine la plus lourde, la coupure repas et la rotation sur les jours. Chacune est un plancher prouvé, jamais une cible, et chacune mène à l'écran qui la change : les horaires des stands du jour le plus chargé, la ligne de la règle dans Règles du planning. Chaque journée du tableau porte sa marge avant calcul (les disponibles moins les sièges, sur sa tranche la plus serrée) et le lien vers les horaires des stands de ce jour ; la grille complète, tranche par tranche, se déplie dessous. Elle se lit aussi typologie par typologie : une typologie dont le minimum dépasse le nombre d'animateurs qui la déclarent est le goulot, avec « Saisir la compétence ». Une fois les animateurs saisis, la faisabilité se vérifie sur l'onglet Calculer.`,
            },
            {
              term: $localize`:@@aide.views.term.fragilite:Fragilité du planning`,
              text: $localize`:@@aide.views.def.fragiliteGestes:Première section de l'onglet Risques : qui est irremplaçable. Pour chaque personne, l'écran donne les créneaux qui passeraient sous l'effectif minimum si elle se désiste et, dans la colonne décisive, ceux que personne d'autre ne pourrait reprendre ce jour-là. Trois gestes suivent : « Verrouiller » garde tout son planning tel quel au prochain calcul, « Qui peut remplacer » ouvre le panneau du siège qu'elle laisserait le plus difficile à tenir, « Former » ouvre la grille des compétences sur les typologies de ses stands. Son nom mène à sa fiche. La seconde vue liste les stands tenus par une seule personne compétente, ce qui désigne où recruter ou former. Les polyvalents y sont comptés à part, en renforts.`,
            },
            {
              term: $localize`:@@aide.views.term.besoinLectures:Planning par typologie et volumétrie`,
              text: $localize`:@@aide.views.def.besoinLectures:Deux sections de l'onglet Besoin, sous les chiffres du besoin. « Le planning, typologie par typologie » lit le planning enregistré par typologie de jeu : sièges, heures, compétents, compétents jamais affectés, affectés sans la compétence ; chaque chiffre mène à l'écran où l'on agit. « Volumétrie du problème », repliée, donne la taille du problème que le prochain calcul reçoit : animateurs, sièges, créneaux, ajustements manuels, heures à pourvoir face aux heures offertes. La faisabilité, elle, se lit dans l'onglet Problèmes.`,
            },
            {
              term: $localize`:@@aide.views.term.charge:Charge`,
              text: $localize`:@@aide.views.def.charge:L'onglet Charge du Diagnostic : ce que chaque animateur a reçu sur tout l'événement, une ligne par personne, chaque colonne triable d'un clic sur son titre. Les heures et leur écart à la médiane, les heures par semaine (au-delà de 35 h, le plafond d'un mineur, ou de 48 h, le plafond légal de tous, la semaine est signalée), la soirée, le week-end, les jours fériés, le dimanche et « Nuit (paie) » ; les sièges et les sièges exigeants, les stands, typologies et lieux distincts, les souhaits et appréciations satisfaits, les jours travaillés, les jours de repos et la plus longue série. Les colonnes où tout le monde est à zéro sont masquées tant que « Colonnes toujours vides » n'est pas cochée ; « Seulement sans jour de repos » ne garde que les personnes qui n'en ont aucun. Les heures se lisent au choix sur le plan publié, celui que les animateurs ont reçu, ou sur le plan enregistré ; l'écran dit lequel et de quand. « Heures pour la paie (CSV) » et « Équité (CSV) » exportent les deux fichiers de toujours. Le nom d'une personne mène à sa fiche et à son radar.`,
            },
            {
              term: $localize`:@@aide.views.term.repasPauses:Repas et pauses`,
              text: $localize`:@@aide.views.def.repasPauses:L'onglet Repas et pauses du Diagnostic : où tombent les pauses et les repas d'une journée, lus sur le planning enregistré, jamais recalculés. Choisissez le jour : les pauses légales, stand par stand, disent qui s'arrête au plus tard à quelle heure et qui relaie (une pause sans relais est un écart à une règle obligatoire, avec « Ouvrir le siège » pour chercher qui peut venir) ; la coupure repas due à qui travaille de part et d'autre d'une fenêtre de repas dit si la journée lui laisse une place ; l'intendance compte les personnes qui mangent, heure par heure et lieu par lieu (les mineurs entre parenthèses), et tout l'événement s'exporte en CSV ; les enchaînements serrés listent les trajets entre deux sièges qui laissent trop peu de temps, ceux qui ne tiennent pas d'abord. Le placement préféré de la coupure repas se règle dans Paramètres, onglet Organisation ; la règle « Coupure repas » et son importance, dans Règles du planning.`,
            },
            {
              term: $localize`:@@aide.views.term.former:À former`,
              text: $localize`:@@aide.views.def.formerSection:Section de l'onglet Risques, entre la Fragilité et la Tension : qui former, typologie par typologie. Une typologie y figure quand le besoin la dit en manque, ou quand la Fragilité y trouve un stand tenu par un seul spécialiste ou aucun ; les chiffres sont ceux de ces deux lectures, jamais recalculés. Chaque typologie mène à la grille des compétences filtrée sur elle. Les candidats sont les débutants et les autonomes de la typologie, classés par jours en tension où ils sont disponibles, puis souhait, puis niveau ; un référent, un polyvalent ou quelqu'un sans la compétence n'y figure jamais. Une typologie sans candidat relève du recrutement. Sans planning persisté, seul le besoin parle. La section s'exporte en CSV.`,
            },
            {
              term: $localize`:@@aide.views.term.banc:Panneau Siège`,
              text: $localize`:@@aide.views.def.banc:Le panneau qui s'ouvre à droite de la page Planning au clic sur une case : un nom ou un siège libre du tableau, une vacation du rail, le bouton « Siège » d'un stand de la carte. Il dit le stand, le créneau, qui tient le siège et les verrous qui le tiennent, puis ses gestes. « Remplacer » (« Pourvoir » sur un siège vide) propose les remplaçants viables, cherchés sur le planning enregistré avec les règles de l'édition, chacun avec son effet sur le score ; la recherche est ouverte aussi au lecteur. « Affecter » écrit aussitôt ce changement et dit ce qu'il a coûté ; « Aperçu » montre d'abord l'avant et l'après : le score avant et après, ce que le changement règle et ce qu'il abîme sur ce siège. Sur un siège tenu, « Vers un autre siège… » choisit plutôt un siège où déplacer la personne, libre ou à échanger ; un aperçu dit « Refusé » en nommant la règle obligatoire qu'un changement casserait. « Affecter » et « Appliquer » écrivent ce changement, avec les contrôles de toujours : il attend la fin d'un calcul, ne touche ni un siège verrouillé ni un créneau commencé, et seulement si la personne affichée tient encore le siège ; sur un siège vide, tant que « La garder au prochain calcul » reste cochée, la personne placée est verrouillée sur ce créneau. « Voir tout le banc » ouvre l'ancien banc de touche, limité à ce siège : qui n'est de service nulle part à ce moment, et ce qui empêcherait chacun de le tenir (toutes les raisons, pas seulement la première) ; sur un siège vide, « Placer » y affecte directement une personne, ni une personne qu'un verrou tient hors de ce créneau, ni sur un créneau déjà commencé. Sur un siège tenu, « Expliquer » nomme les règles en défaut dans les mots de Règles du planning ; à côté restent « Libérer », « Marquer absent », « Verrouiller » ou « Déverrouiller », et « Ouvrir sa fiche ». « Libérer » demande confirmation et, tant que « La tenir à l'écart de ce créneau au prochain calcul » reste cochée, verrouille la personne hors de ce créneau : sans cela, « Corriger le reste » pourrait l'y remettre aussitôt. Après un geste, le panneau dit ce qui reste à faire : « Non publié : Prévenir » mène à la publication, et « Corriger le reste » lance un calcul incrémental quand le geste a laissé un siège vide. Échap ou la croix le referment. Le panneau se retrouve depuis la palette en tapant « banc ».`,
            },
            {
              term: $localize`:@@aide.views.term.versions:Versions du plan`,
              text: $localize`:@@aide.views.def.versions:Les calculs terminés et les versions de l'édition dans un seul tableau, du plus récent au plus ancien, le résultat de chacun en phrases : les règles obligatoires tenues ou non, les sièges pourvus. Une version dit son origine : enregistrée à la main, prise automatiquement avant un calcul, ou publiée. Elle se restaure, se compare avec le plan en place ou se supprime depuis sa ligne ; cochez deux lignes (ou une ligne et « Plan en place », en tête du tableau), puis « Comparer » : l'écran Comparer deux versions s'ouvre, la plus ancienne des deux en référence, sur le score, la couverture, l'équité et les écarts aux règles, avec le sens de chaque différence écrit en toutes lettres. Il prévient quand les deux plans n'ont pas la même taille ou ont été calculés sous des poids différents. « Toutes les éditions » ajoute au tableau les versions des autres éditions, pour comparer une variante à l'édition nominale ; celles-là ne se restaurent et ne se suppriment que depuis leur édition. L'adresse garde la paire comparée, et la vue « Éditions » du même écran compare le référentiel de deux éditions. Une ligne de calcul n'a pas de plan à elle : ce qu'elle a produit est le plan en place jusqu'au calcul suivant, dont la version prise avant le calcul le garde. Rien n'y est nominatif.`,
            },
          ],
        },
      ],
      links: [
        { route: '/journee', label: $localize`:@@nav.link.journee:Planning` },
        {
          route: '/journee',
          queryParams: { vue: 'stand' },
          label: $localize`:@@aide.link.parStand:Planning, par stand`,
        },
        {
          route: '/journee',
          queryParams: { vue: 'personne' },
          label: $localize`:@@aide.link.parPersonne:Planning, par personne`,
        },
        { route: '/diagnostic', label: $localize`:@@nav.link.diagnostic:Diagnostic` },
        {
          route: '/diagnostic',
          queryParams: { onglet: 'charge' },
          label: $localize`:@@diagnostic.onglet.charge:Charge`,
        },
        {
          route: '/diagnostic',
          queryParams: { onglet: 'repas-pauses' },
          label: $localize`:@@diagnostic.onglet.repasPauses:Repas et pauses`,
        },
        {
          route: '/diagnostic',
          queryParams: { onglet: 'risques', section: 'tension' },
          label: $localize`:@@diagnostic.onglet.tension:Tension`,
        },
        {
          route: '/journee',
          queryParams: { vue: 'jour', mode: 'rail' },
          label: $localize`:@@aide.link.railJour:Rail de la journée`,
        },
        {
          route: '/journee',
          queryParams: { vue: 'carte' },
          label: $localize`:@@aide.link.carteJour:Carte de la journée`,
        },
        lienFragilite(),
        lienPauses(),
        { route: '/publication', label: $localize`:@@nav.link.diffuser:Diffuser` },
        {
          route: '/diagnostic',
          queryParams: { onglet: 'risques', section: 'former' },
          label: $localize`:@@aide.link.former:À former`,
        },
        { route: '/journee', label: $localize`:@@aide.link.siege:Panneau Siège (Planning)` },
        lienVersions(),
      ],
    },
    {
      id: 'raccourcis-clavier',
      icon: 'keyboard',
      title: $localize`:@@aide.shortcuts.title:Raccourcis clavier`,
      summary: $localize`:@@aide.shortcuts.summary:Se déplacer d'un écran à l'autre et retrouver un animateur sans lâcher le clavier.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.intro:Ctrl+K, ou « Rechercher » dans la barre du haut, ouvre la palette de commandes : une seule zone de saisie qui mène à n'importe quelle page et qui cherche aussi dans les données (un animateur, un stand, un créneau). Elle lance aussi trois actions, « nouvel animateur », « lancer le calcul » et « publier » : chacune ouvre le bouton de sa page, avec ses confirmations. Les flèches parcourent la liste, Entrée ouvre, Échap referme. C'est le point d'entrée à retenir ; les autres raccourcis ne sont que des abrégés.`,
        },
        {
          kind: 'definitions',
          items: [
            {
              term: $localize`:@@aide.shortcuts.term.palette:Ctrl+K`,
              text: $localize`:@@aide.shortcuts.def.palette:Ouvre et referme la palette de commandes.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.help:?`,
              text: $localize`:@@aide.shortcuts.def.help:Affiche la liste complète des raccourcis, sans quitter l'écran en cours.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.filter:/`,
              text: $localize`:@@aide.shortcuts.def.filter:Place le curseur dans le filtre de la page, quand elle en a un.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.submit:Ctrl+Entrée`,
              text: $localize`:@@aide.shortcuts.def.submit:Valide le formulaire en cours, comme un clic sur son bouton d'enregistrement. Sur une saisie incomplète, dit ce qui manque et place le curseur sur le premier champ à compléter.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.escape:Échap`,
              text: $localize`:@@aide.shortcuts.def.escape:Ferme la fenêtre ouverte et rend le focus à l'endroit d'où elle a été ouverte.`,
            },
          ],
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.onglets:La palette connaît aussi les onglets et les vues des pages : « problèmes » ou « mural » ouvrent directement le bon onglet ; « banc » mène à la page Planning, dont le panneau du siège a repris le banc de touche. Sans rien taper, elle liste le menu dans son ordre.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.go:Pour aller directement sur un écran, tapez « g » puis une lettre de son nom, l'initiale le plus souvent : « g » puis « a » pour Aujourd'hui, « g » puis « p » pour le planning, « g » puis « n » pour les animateurs, dont l'initiale est prise. « g » « g » ramène à l'accueil. Les pages sans lettre restent atteignables par la palette.`,
        },
        {
          kind: 'definitions',
          items: buildRaccourcisNavigation().map((raccourci) => ({
            term: `g ${raccourci.touche}`,
            text: raccourci.label,
          })),
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.menu.neuf:Le menu latéral est le même pour tout le monde et tient en neuf entrées : Accueil, Préparer, Fichiers, Planning, Diagnostic, Règles, Diffuser, Aujourd'hui, Administrer. Préparer, Diffuser et Administrer se déplient sur leurs pages ; un écran qui répond à une variante de la même question est un onglet de sa page, que la palette trouve aussi. Débogage, sous Administrer, n'est proposé qu'à l'administrateur. Les pages légales et les Nouveautés sont en pied de menu. Après une mise à jour, « nouveautés » s'allume à côté d'Aide et une pastille marque le lien du pied de menu, jusqu'à l'ouverture de la page.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.tables:Les tableaux de données de référence se parcourent aussi au clavier. Le chemin le plus court : « / » place le curseur dans le filtre, tapez de quoi réduire la liste, puis Flèche bas saute sur la première ligne.`,
        },
        {
          kind: 'definitions',
          items: [
            {
              term: $localize`:@@aide.shortcuts.term.rowEnter:Flèche bas depuis le filtre`,
              text: $localize`:@@aide.shortcuts.def.rowEnter:Entre dans le tableau sans compter les tabulations : le focus saute sur la ligne courante. Un clic sur une ligne la focalise de la même façon.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.rowMove:Flèches haut et bas`,
              text: $localize`:@@aide.shortcuts.def.rowMove:Passent d'une ligne à l'autre ; Début et Fin sautent à la première et à la dernière. Le focus suit la ligne, pas son rang : changer le tri ne le fait pas sauter ailleurs.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.rowOpen:Entrée`,
              text: $localize`:@@aide.shortcuts.def.rowOpen:Ouvre la ligne focalisée : sa fiche, ou directement son formulaire sur les créneaux. Sans effet tant qu'un calcul est en cours.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.rowSelect:Espace`,
              text: $localize`:@@aide.shortcuts.def.rowSelect:Coche ou décoche la ligne focalisée, et fait apparaître la barre d'actions groupées.`,
            },
          ],
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.planning:Dans le Planning, « < » et « > » changent de jour. Le rail et le tableau du jour sont chacun un seul arrêt de tabulation : les flèches y circulent, Entrée ou Espace ouvre le siège dans son panneau, Échap le referme. Partout ailleurs, Entrée ouvre et Espace coche, là où il y a quelque chose à cocher.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.grille:La grille de saisie des « Compétences » se remplit comme un tableur : les flèches passent d'une case à l'autre, Entrée descend, et deux gestes évitent de retaper ce qui se répète. Rien n'est enregistré avant « Enregistrer » : une reprise de trop s'annule avec le reste des modifications.`,
        },
        {
          kind: 'definitions',
          items: [
            {
              term: $localize`:@@aide.shortcuts.term.gridRow:Ctrl+D`,
              text: $localize`:@@aide.shortcuts.def.gridRow:Reprend dans la ligne courante ce que dit celle du dessus, colonne par colonne. « Celle du dessus » est celle que l'écran montre au-dessus : filtrez la grille, et c'est la ligne voisine à l'écran qui est reprise. La flèche en tête de ligne fait la même chose à la souris.`,
            },
            {
              term: $localize`:@@aide.shortcuts.term.gridColumn:Ctrl+Maj+Bas`,
              text: $localize`:@@aide.shortcuts.def.gridColumn:Applique la case courante à toutes les lignes affichées de sa colonne, et à elles seules : les autres colonnes de ces lignes ne bougent pas. La double flèche en tête de colonne fait la même chose à la souris, en partant de la case active ou, à défaut, de la première ligne.`,
            },
          ],
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.guard:Aucun raccourci à une touche ne se déclenche pendant que vous saisissez du texte : tant que le curseur est dans un champ, « g », « / » et « ? » restent des caractères ordinaires.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.shortcuts.disable.instance:Si vous dictez à la voix, ou qu'une touche vous échappe, désactivez les raccourcis à une touche : une case dans la liste des raccourcis (« ? ») et dans Paramètres, onglet Instance. Le réglage vaut pour ce navigateur ; Ctrl+K, le menu et les adresses restent.`,
        },
      ],
      links: [
        { route: '/animateurs', label: $localize`:@@nav.link.animateurs:Animateurs` },
        { route: '/journee', label: $localize`:@@nav.link.journee:Planning` },
      ],
    },
  ];
}
