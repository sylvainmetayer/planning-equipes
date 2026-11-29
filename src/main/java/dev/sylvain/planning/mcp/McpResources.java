package dev.sylvain.planning.mcp;

import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.ConstraintCatalog.ConstraintDefinition;
import io.quarkiverse.mcp.server.Resource;
import io.quarkiverse.mcp.server.TextResourceContents;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.stream.Collectors;

/**
 * The two pieces of context an assistant cannot deduce from the tools: what
 * the solver actually optimises, and what the words mean — « publié » and
 * « résolu » among them, which name two different plannings.
 *
 * <p>Resources rather than tools because they are read before the work, not
 * during it — a client attaches them once and every later call is better
 * informed, where a tool has to be guessed at and called.</p>
 *
 * <p>The constraint catalogue is <b>generated from
 * {@link ConstraintCatalog}</b>, not shipped as a copy of
 * {@code site/src/docs/comprendre/pourquoi-ces-regles.md}: it is the very list the solver runs, so it
 * cannot describe rules the solver does not apply, nor miss one added last
 * week. The vocabulary is the one place a text is written by hand — it
 * summarises {@code site/src/docs/comprendre/modele-des-donnees.md} for a reader who will never see the Java
 * model.</p>
 */
@ApplicationScoped
public class McpResources {

    @Resource(
            uri = "planning://contraintes",
            name = "catalogue-contraintes",
            description = "Le catalogue des contraintes du solveur : niveau, catégorie et ce que chacune "
                    + "cherche à obtenir. Généré depuis le code du solveur, donc toujours à jour.",
            mimeType = "text/markdown")
    TextResourceContents catalogueContraintes() {
        String tableau = ConstraintCatalog.definitions().stream()
                .sorted((premiere, seconde) -> premiere.niveau().compareTo(seconde.niveau()))
                .map(McpResources::ligne)
                .collect(Collectors.joining("\n"));
        return TextResourceContents.create("planning://contraintes", """
                # Contraintes du solveur

                Trois niveaux, du plus contraignant au moins contraignant. Une contrainte HARD non tenue
                rend le planning **infaisable** : aucun compromis ne la rachète, et c'est le seul
                niveau qui doit atteindre zéro. MEDIUM et SOFT s'échangent entre eux — le solveur y
                cherche le meilleur compromis, pas la perfection.

                Chaque contrainte peut être désactivée ou pondérée pour une édition, sans toucher aux
                autres (`modifier_contrainte`, `actif` ou `poids`). Le niveau d'une règle
                d'organisation se choisit par édition (`modifier_contrainte`, `niveau` : obligatoire,
                ou préférence forte, normale ou légère) ; la colonne Niveau ci-dessous
                est celui que le catalogue livre. Une règle légale reste toujours obligatoire.

                | Contrainte | Niveau | Catégorie | Ce qu'elle cherche |
                | --- | --- | --- | --- |
                %s
                """.formatted(tableau));
    }

    @Resource(
            uri = "planning://vocabulaire",
            name = "vocabulaire-planning",
            description = "Le vocabulaire métier de l'application : stand, créneau, poste, vacation, "
                    + "journée type, typologie, édition. À lire avant de manipuler les outils.",
            mimeType = "text/markdown")
    TextResourceContents vocabulaire() {
        return TextResourceContents.create("planning://vocabulaire", """
                # Vocabulaire

                Les mots ci-dessous sont ceux du classeur de l'organisateur ; les outils MCP les
                reprennent tels quels.

                | Mot | Ce que c'est |
                | --- | --- |
                | **Animateur** | une personne à planifier. Sur MCP elle n'a **qu'un id** : ni nom, ni prénom, ni date de naissance ne sortent d'ici. Le statut majeur/mineur en est dérivé, parce que les contraintes légales en dépendent. |
                | **Stand** | un lieu d'activité à tenir. Il porte un effectif minimum et maximum, des typologies proposées, et ses heures d'ouverture — dont chaque fenêtre peut nommer son propre effectif (« 14:00-20:00@4 ») ; sans lui, c'est l'effectif minimum du stand. |
                | **Pause** | les vingt minutes dues dès six heures de travail d'affilée (trente à 4 h 30 pour un mineur). Le solveur ne la planifie pas : déclarée « prise sur le poste » dans les paramètres légaux, elle se prend par relais, et `consulter_repas_pauses` dit où elle tombe et qui peut relayer. |
                | **Typologie** | une catégorie de jeu. C'est un référentiel modifiable, pas une liste figée : les compétences des animateurs et les typologies proposées par les stands s'y réfèrent. |
                | **Emplacement** | l'endroit physique où un stand se trouve, utilisé pour limiter les déplacements. |
                | **Créneau** | une tranche horaire datée de la grille : **une vacation**, sur laquelle on affecte. Il n'y en a pas d'autre sorte — un évènement connaît ses horaires d'ouverture et les projette en vacations. |
                | **Vacation** | une tranche de travail d'un animateur. Faux ami : rien à voir avec des vacances. |
                | **Journée type** | un modèle de journée nommé (« Jour normal », « Nocturne ») et ses vacations, projeté sur les dates d'un calendrier. C'est par là qu'une grille se construit sans saisir chaque jour. |
                | **Poste** | un siège à pourvoir : un stand, un créneau, une place. C'est l'unité que le solveur affecte, et ce que comptent `consulter_besoin` (section `volumetrie`) et `consulter_planning` (vue `synthese`). |
                | **Édition** | un événement complet et son référentiel. Chaque outil qui travaille dans une édition exige l'argument `edition` (id ou nom, voir `lister_editions`). Une seule édition est **active** : elle seule publie, envoie des courriels et ouvre l'espace animateur. Un plan de repli est une **consigne datée** dans l'édition vivante, pas une autre édition. |
                | **Contrainte ad hoc** | une règle sur mesure posée **avant** le calcul pour rapprocher ou écarter des personnes (incompatibilité, affinité, arrivée groupée) ; « Ajustement manuel » à l'écran. Toute résolution l'honore, y compris en repartant de zéro. |
                | **Verrouillage** | une partie du planning que le solveur n'a plus le droit de déplacer : un geste **après** le calcul, qui conserve ce que la dernière résolution a produit sans rien dire de ce qui devrait s'y trouver. Pour imposer une affectation, on verrouille l'animateur sur son créneau une fois la place tenue ; aucune contrainte ad hoc ne force une place. |
                | **Version** | une copie datée d'un planning résolu (`creer_version`), qu'on peut comparer et restaurer : l'onglet Versions du Planning. |
                | **Publication** | l'envoi du planning aux animateurs concernés. Elle capture au passage un **instantané publié** : c'est lui que les animateurs lisent, pas le planning de travail. Résoudre ne prévient personne — `consulter_planning` date la dernière résolution, `consulter_publication` la dernière publication. |
                | **Déclaration de disponibilité** | ce qu'un animateur propose depuis son espace pendant la fenêtre de collecte. Elle n'entre dans le référentiel que si quelqu'un l'applique. |
                | **Demande d'échange** | une permutation de postes demandée par un animateur pendant la « foire ». Acceptée, elle est appliquée au planning résolu **et figée** par un verrouillage. |

                ## L'ordre dans lequel les choses se font

                1. le référentiel : emplacements, typologies, stands, animateurs ;
                2. la grille de créneaux : les journées types et leur calendrier, ou une règle récurrente,
                   ou la dérivation depuis les horaires des stands ;
                3. la vérification : `diagnostiquer_creneaux` (section `controle`),
                   `consulter_besoin` (sections `borne` et `faisabilite`) ;
                4. le calcul : `lancer_calcul`, puis le diagnostic `diagnostiquer_plan` (avec
                   `ecartsDurs`), et `consulter_repas_pauses` pour les relais à organiser ;
                5. la retouche : `verrouiller` ce qui est bon, `lancer_correction` pour le reste,
                   `simuler_affectation` puis `modifier_affectation` pour un siège isolé.
                6. la diffusion : `consulter_publication` puis `publier_planning` — et ensuite les demandes
                   d'échange, `analyser_impact_echange` avant de trancher.

                Les déclarations de disponibilité, elles, se traitent **avant** l'étape 3 : une
                déclaration non décidée n'est pas dans le référentiel que le solveur lira.

                ## Où cela se passe dans le menu

                Le menu a neuf entrées, dans l'ordre du cycle ; chaque invite suit l'une d'elles.

                | Entrée | Invites | Outils |
                | --- | --- | --- |
                | **Accueil** | `verifier_avant_resolution` | `consulter_edition` |
                | **Préparer** (Stands, Calendrier, Animateurs) | `saisir_les_horaires_des_stands`, `construire_la_grille_de_creneaux`, `ouvrir_collecte_et_foire`, `traiter_les_declarations_de_disponibilite`, `verifier_les_arrivees_groupees` | `lister_stands`, `diagnostiquer_creneaux`, `consulter_disponibilites` |
                | **Fichiers** | aucune : les imports et les exports se font à l'écran, sauf le scénario | `importer_scenario`, `diagnostiquer_scenario` |
                | **Planning** (Calculer, Versions) | `resoudre_sans_perdre_le_planning`, `relire_et_valider_les_journees`, `verrouiller_ce_qui_tient`, `reprendre_apres_un_changement_tardif` | `lancer_calcul`, `creer_version`, `consulter_planning` |
                | **Diagnostic** (Besoin, Risques, Charge, Repas et pauses) | `savoir_ou_recruter_ou_former`, `diagnostiquer_contraintes_dures`, `auditer_avant_diffusion` | `consulter_besoin`, `consulter_risques`, `consulter_charge`, `consulter_repas_pauses` |
                | **Règles** | `regler_les_regles`, `preparer_un_plan_de_repli` | `modifier_contrainte`, `appliquer_consigne` |
                | **Diffuser** (Échanges) | `publier_le_planning`, `suivre_les_confirmations`, `traiter_les_demandes_dechange` | `publier_planning`, `consulter_publication` |
                | **Aujourd'hui** | `tenir_le_jour_j` | `comparer_journee`, `modifier_affectation` |
                | **Administrer** (Éditions) | `demarrer_une_nouvelle_edition`, `figer_le_referentiel`, `tirer_le_bilan_de_l_evenement` | `creer_edition`, `modifier_phase_edition`, `comparer_realise_planifie` |
                """);
    }

    private static String ligne(ConstraintDefinition definition) {
        return "| `" + definition.name() + "` | " + definition.niveau().name() + " | " + definition.categorie() + " | "
                + definition.description() + " |";
    }
}
