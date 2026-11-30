// Getting started: the whole cycle of an edition, from the first record to
// the acknowledged schedule.
//
// One theme of the organisers' guide; `aide-content.ts` assembles the
// themes in reading order. Built lazily, never at module scope: `$localize`
// only resolves once `main.ts` has loaded the translation catalog.

import { HelpSection } from '../help-section';
import { guide } from './ecrans';
import { lienSolve, lienDisponibilites } from './liens';

export function buildGettingStartedSections(): HelpSection[] {
  return [
    {
      id: 'prise-en-main',
      icon: 'rocket_launch',
      title: $localize`:@@aide.start.title:Prise en main`,
      summary: $localize`:@@aide.start.summary:Le cycle complet d'une édition : collecter, construire, résoudre, publier, suivre.`,
      blocks: [
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.intro:L'application place vos animateurs sur des postes. Un poste, c'est une place à tenir sur un stand pendant un créneau. Le solveur n'en crée aucun : il choisit qui occupe ceux que vos stands et vos créneaux décrivent déjà. Tout se joue donc dans la saisie.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.classeur:Par rapport à un tableur, l'application vérifie le cadre légal en continu et rejoue un changement tardif sans tout refaire. Elle date aussi le planning diffusé, et sait donc qui a reçu quelle version.`,
        },
        {
          kind: 'steps',
          items: [
            $localize`:@@aide.start.step1:Choisir ou créer l'édition. Rien ne circule d'une édition à l'autre. Seule l'édition active publie, écrit aux animateurs et ouvre leur espace : activez-la sur la page Éditions avant d'ouvrir la collecte.`,
            $localize`:@@aide.start.step2.fichiers:Saisir les référentiels dans l'ordre du menu Préparer : typologies, lieux et stands, puis le calendrier (c'est là que l'édition prend ses dates), puis les animateurs. Les animateurs s'importent aussi depuis un fichier CSV ou un collage de tableur, par le bouton « Importer » de leur écran ou par la page Fichiers ; un scénario YAML remplace l'étape entière et reprend tout le reste (typologies, lieux, stands et leurs horaires, créneaux).`,
            $localize`:@@aide.start.step3:Ouvrir la collecte des disponibilités, case « prévenir » cochée : chacun reçoit le lien de son espace et y déclare ses absences et ses souhaits. Les fiches animateurs et les créneaux doivent donc déjà exister.`,
            $localize`:@@aide.start.step4:Appliquer ou refuser les déclarations reçues, puis fermer la collecte.`,
            $localize`:@@aide.start.step5:Vérifier les ouvertures des stands, puis le besoin en animateurs. Ces deux écrans répondent avant tout calcul.`,
            $localize`:@@aide.start.step6:Si vos journées ne sont décrites que par une amplitude d'ouverture, générer le découpage en vacations. Avec des gabarits, la grille est déjà prête.`,
            $localize`:@@aide.start.step7:Lancer une résolution courte, lire l'onglet Problèmes du Diagnostic, corriger, puis relancer sur une durée longue. Ne changez qu'une chose à la fois entre deux essais.`,
            $localize`:@@aide.start.step8:Publier : seules les personnes dont l'emploi du temps a changé reçoivent un message. C'est aussi le seul moment où les agendas abonnés bougent.`,
            $localize`:@@aide.start.step9:Suivre les accusés de réception sur la page Animateurs : les envois de nuit de l'édition active relancent une fois les silencieux, et « Relancer » le fait à la main.`,
            $localize`:@@aide.start.step10:Vérifier que la foire au planning est ouverte (elle l'est par défaut), puis la fermer quand le planning ne doit plus bouger. Le jour même, l'écran Aujourd'hui prend le relais.`,
          ],
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.demo:Pour découvrir l'application sans rien saisir, chargez un exemple : page Fichiers, onglet Importer, carte « Exemples ». « Fête du jeu de Pierrefeuille », en tête de liste, est l'exemple des guides et de la démo : quatorze jours, vingt-cinq stands, soixante-douze animateurs. Il arrive dans une édition à son nom, sans toucher la vôtre.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.guichets:Les guichets sont les seuls endroits où un animateur écrit quelque chose : la collecte des disponibilités (et le covoiturage, qui la suit) avant la construction, la foire au planning après la publication. Ils s'ouvrent et se ferment à la main, tous sur la page Paramètres, onglet Édition. Chacun accepte aussi une période datée, mais c'est l'interrupteur qui décide. La collecte reste fermée tant que vous ne l'ouvrez pas ; la foire est ouverte par défaut.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.menu.neuf:Le menu tient en neuf entrées, dans l'ordre du cycle : Accueil, Préparer (stands, calendrier, animateurs), Fichiers, Planning (avec son onglet Calculer), Diagnostic, Règles, Diffuser (avec les Échanges), Aujourd'hui et Administrer (avec les Éditions). « Voir le planning », sur l'accueil et sur l'onglet Calculer, ouvre la journée du jour.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.accueil.phases:La page d'accueil change selon la phase de l'édition. Pendant la préparation, elle reprend ces étapes en checklist : chaque ligne dit où vous en êtes, avec le chiffre qui compte et un lien vers l'écran qui fait avancer. La dernière résolution s'y lit en phrases, et la phase de l'édition y est rappelée, avec ses boutons pour la changer. Du premier au dernier jour de l'événement, la première ligne est celle du jour (« Aujourd'hui — J5 · stands ouverts · places vides · absents · échanges à arbitrer ») et ouvre l'écran Aujourd'hui ; « Afficher sur la TV » mène à l'affichage mural, et la checklist se déplie à la demande. Une fois l'événement passé, l'archive vient en tête. Sur une édition vide, un bloc « Démarrer » vient en tête : importer un fichier, saisir à la main, repartir d'une autre édition (s'il en existe une) ou charger un exemple.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.avertissements:Une saisie douteuse mais tenable est enregistrée avec un avertissement à lire, jamais refusée en silence. Un refus, lui, s'affiche en rouge et n'écrit rien.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.aTraiter.accueil:En tête de page, l'encadré « À traiter aujourd'hui » liste ce qui attend une décision : déclarations de disponibilité à appliquer, demandes d'échange à arbitrer (en alerte au-delà de l'ancienneté réglée dans les paramètres de notifications), journées pas encore relues dans la semaine qui vient, personnes silencieuses depuis la publication et jamais relancées, données modifiées depuis la dernière résolution, personnes à prévenir. S'y ajoute ce qui n'a pas pu partir, tant que la cause demeure : un rappel de la veille à une fiche toujours sans adresse, une relance (de la nuit ou à la main) à quelqu'un toujours silencieux, une sauvegarde de nuit en échec, un planning publié ou renvoyé dont l'envoi a échoué. Chaque ligne ouvre son écran avec le filtre déjà appliqué. Dessous, un seul fil réunit les alertes du plan (dont celles des envois de nuit, nommément), les anomalies de la « Cohérence du référentiel » et l'historique des messages de l'application, trié du plus grave au plus récent : bloquants, puis à vérifier, puis messages. Un filtre par type, gardé dans l'adresse, le restreint ; seuls les messages se marquent comme lus ou s'effacent, et le fil les garde repliés derrière un bouton « Messages (n) » dont le choix est retenu par le navigateur. La cloche de la barre du haut mène à cet encadré. « Aujourd'hui » est celui du serveur, la date simulée quand elle est posée.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.coherence.fusion:Un avertissement fermé se retrouve sur l'accueil : sa ligne « Cohérence du référentiel » rejoue tous les contrôles sur l'ensemble de ce qui est saisi (animateurs, créneaux, stands et ouvertures, ajustements manuels, besoin en animateurs). Elle compte les anomalies, et « Voir dans le fil » ouvre le fil d'alertes et de messages sur ce type : une ligne par sujet, avec sa gravité et le lien vers la fiche qui la corrige, les anomalies identiques étant réunies en une seule ligne avec leur compte (« 16 jours : rien entre 12:00 et 13:00 »). Un créneau devenu hors ouverture parce qu'un stand a changé ensuite s'y voit, alors qu'aucun message ne l'a signalé à l'enregistrement du stand.`,
        },
        {
          kind: 'paragraph',
          text: $localize`:@@aide.start.theme:En haut à droite, un bouton fait tourner l'affichage entre automatique, clair et sombre. « Automatique » suit le réglage de votre appareil ; un choix explicite garde l'affichage sur ce navigateur.`,
        },
      ],
      links: [
        { route: '/editions', label: $localize`:@@nav.link.editions:Éditions` },
        {
          route: '/fichiers',
          queryParams: { cible: 'exemples' },
          label: $localize`:@@aide.lien.exemples:Fichiers — Exemples`,
        },
        {
          route: '/fichiers',
          queryParams: { cible: 'animateurs' },
          label: $localize`:@@nav.tab.importAnimateurs:Importer des animateurs`,
        },
        lienDisponibilites(),
        { route: '/', label: $localize`:@@nav.link.accueil:État de l'édition` },
        lienSolve(),
        { route: '/echanges', label: $localize`:@@nav.link.echanges:Échanges` },
        { route: '/parametres', label: $localize`:@@nav.link.parametres:Paramètres` },
        guide(
          $localize`:@@aide.ecran.guide.decouvrir:https://planning.sylvain.dev/docs/regles/decouvrir-en-dix-minutes/`,
          $localize`:@@demo.decouvrir:Découvrir en dix minutes`,
        ),
      ],
    },
    {
      id: 'mots-de-l-application',
      icon: 'menu_book',
      title: $localize`:@@aide.mots.title:Les mots de l'application`,
      summary: $localize`:@@aide.mots.summary:Chaque mot des écrans, défini en une phrase.`,
      blocks: [
        {
          kind: 'definitions',
          items: [
            {
              term: $localize`:@@aide.mots.edition.terme:Édition`,
              text: $localize`:@@aide.mots.edition.def:Une occurrence de l'événement (« Année 2026 ») avec ses stands, son équipe et son planning ; les éditions ne se mélangent jamais.`,
            },
            {
              term: $localize`:@@aide.mots.phase.terme:Phase`,
              text: $localize`:@@aide.mots.phase.def:L'étape où en est l'édition (En préparation, Prêt à calculer, Publiée, Terminée), qui décide ce qui est figé.`,
            },
            {
              term: $localize`:@@aide.mots.fige.terme:Figé`,
              text: $localize`:@@aide.mots.fige.def:Se dit d'un référentiel que la phase bloque : ses stands, créneaux, typologies ou lieux ne se modifient plus tant qu'on ne le débloque pas.`,
            },
            {
              term: $localize`:@@aide.mots.typologie.terme:Typologie`,
              text: $localize`:@@aide.mots.typologie.def:Une famille de jeux ou d'activités : un stand en propose, un animateur en maîtrise.`,
            },
            {
              term: $localize`:@@aide.mots.polyvalent.terme:Polyvalent`,
              text: $localize`:@@aide.mots.polyvalent.def:Un animateur qui détient la typologie polyvalente : il peut tenir n'importe quel stand, en renfort.`,
            },
            {
              term: $localize`:@@aide.mots.lieu.terme:Lieu`,
              text: $localize`:@@aide.mots.lieu.def:L'endroit, placé sur la carte, où se tient un stand.`,
            },
            {
              term: $localize`:@@aide.mots.creneau.terme:Créneau, vacation`,
              text: $localize`:@@aide.mots.creneau.def:Un créneau est une tranche horaire d'une journée ; une vacation est une tranche de travail réelle d'une personne sur un stand.`,
            },
            {
              term: $localize`:@@aide.mots.gabarit.terme:Gabarit`,
              text: $localize`:@@aide.mots.gabarit.def:Le modèle des créneaux d'une journée type, posé sur des dates du calendrier pour générer leurs créneaux.`,
            },
            {
              term: $localize`:@@aide.mots.siege.terme:Siège`,
              text: $localize`:@@aide.mots.siege.def:Une personne à trouver pour un stand sur un créneau : un stand qui demande trois animateurs a trois sièges.`,
            },
            {
              term: $localize`:@@aide.mots.calcul.terme:Calcul`,
              text: $localize`:@@aide.mots.calcul.def:La recherche automatique du planning, lancée depuis Planning, onglet Calculer.`,
            },
            {
              term: $localize`:@@aide.mots.recalcul.terme:Recalcul partiel`,
              text: $localize`:@@aide.mots.recalcul.def:Un calcul qui garde le planning en place et ne refait que ce qu'un changement a cassé : « Corriger après un changement ».`,
            },
            {
              term: $localize`:@@aide.mots.obligatoire.terme:Règle obligatoire`,
              text: $localize`:@@aide.mots.obligatoire.def:Une règle que le planning ne peut jamais enfreindre (règles légales, mineurs, indisponibilités) ; les autres sont des préférences, que le calcul respecte au mieux.`,
            },
            {
              term: $localize`:@@aide.mots.ecart.terme:Écart`,
              text: $localize`:@@aide.mots.ecart.def:Une fois où le planning ne respecte pas une règle ; le Diagnostic les compte règle par règle.`,
            },
            {
              term: $localize`:@@aide.mots.score.terme:Score`,
              text: $localize`:@@aide.mots.score.def:Le bilan d'un planning en trois niveaux (les règles obligatoires, les sièges vides, puis la qualité), que l'application traduit toujours en phrases.`,
            },
            {
              term: $localize`:@@aide.mots.plancher.terme:Plancher`,
              text: $localize`:@@aide.mots.plancher.def:La part d'une règle qu'aucun calcul ne peut améliorer, parce qu'une donnée manque.`,
            },
            {
              term: $localize`:@@aide.mots.verrou.terme:Verrou`,
              text: $localize`:@@aide.mots.verrou.def:Ce qu'un calcul a placé pour une personne, un stand ou une journée, et qu'aucun calcul suivant ne touchera plus ; ils se listent dans Règles du planning, onglet Verrouillages.`,
            },
            {
              term: $localize`:@@aide.mots.relue.terme:Relue, figée`,
              text: $localize`:@@aide.mots.relue.def:L'état d'une journée après relecture : « Relue » quand vous l'avez vérifiée, « Figée » quand vous l'avez aussi verrouillée, ce qui pose un verrou de journée.`,
            },
            {
              term: $localize`:@@aide.mots.ajustement.terme:Ajustement manuel`,
              text: $localize`:@@aide.mots.ajustement.def:Une exception posée à la main sur qui travaille avec qui : deux personnes à séparer, une paire à rapprocher, un groupe qui arrive ensemble.`,
            },
            {
              term: $localize`:@@aide.mots.consigne.terme:Consigne`,
              text: $localize`:@@aide.mots.consigne.def:Une fermeture imposée de l'extérieur (un arrêté, une canicule), appliquée à tous les stands pour une date.`,
            },
            {
              term: $localize`:@@aide.mots.version.terme:Version`,
              text: $localize`:@@aide.mots.version.def:Une copie du planning mise de côté (à la main, avant un calcul ou à la publication), qu'on peut remettre en place.`,
            },
          ],
        },
      ],
      links: [{ route: '/', label: $localize`:@@nav.link.accueil:État de l'édition` }],
    },
  ];
}
