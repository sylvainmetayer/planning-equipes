# Publier votre déclaration d'accessibilité

> **En bref**
>
> - Vous publiez la déclaration d'accessibilité de votre instance à `/declaration-accessibilite`, depuis les quatre clés de `LEGAL_ACCESSIBILITE`.
> - Il vous faut savoir si votre organisation est soumise à l'obligation (article 47 de la loi n° 2005-102), jusqu'où l'instance a été auditée et quand.
> - À retenir : l'obligation pèse sur l'organisation qui déploie l'application, pas sur le projet ; ce qui n'est pas renseigné s'affiche « non renseigné ».

Si votre organisation est soumise à l'obligation d'accessibilité numérique, renseignez les quatre clés de `LEGAL_ACCESSIBILITE` : l'application publie alors sa déclaration à `/declaration-accessibilite`, liée depuis le pied de page, le tiroir et le menu légal de l'espace animateur.

## Renseigner la déclaration

L'article 47 de la loi n° 2005-102 impose une déclaration aux organismes publics et aux entreprises au-dessus d'un seuil de chiffre d'affaires. **L'obligation pèse sur l'organisation qui déploie l'application**, pas sur le projet : elle seule sait jusqu'où son instance a été auditée, quand, et où recevoir un signalement. La page affiche ce que le déploiement configure et dit « non renseigné » pour le reste.

| Clé de `LEGAL_ACCESSIBILITE` | Contenu |
| --- | --- |
| `etat` | `totale`, `partielle` ou `non` ; toute autre valeur se lit comme non renseignée |
| `date-audit` | la date de l'audit sur lequel repose l'état |
| `contenus` | les contenus non accessibles, et pourquoi ; un saut de ligne fait un paragraphe |
| `signalement` | où signaler un défaut ; vide, l'adresse de contact des mentions légales (clé `contact` de `LEGAL_MENTIONS`) |

## Le référentiel et le périmètre

Le référentiel est le **RGAA 4.1**, qui transpose les critères A et AA des WCAG 2.1. Trois périmètres :

| Périmètre | Public | Lu sur |
| --- | --- | --- |
| Espace animateur (6 écrans) | ~150 personnes extérieures à l'organisation, dont des **mineurs**, sans équipement connu | un téléphone, depuis un lien reçu par e-mail |
| Pages publiques (`/login`, mentions légales, confidentialité, CGU, déclaration d'accessibilité) | quiconque arrive sans être passé par le reste | tout support |
| Administration (une cinquantaine d'écrans) | l'équipe d'organisation | un poste de bureau |

L'espace animateur est le seul périmètre réellement grand public : il est traité en priorité et joué par les tests sur un viewport de téléphone.

## Ce qui a été audité

Un audit statique critère par critère a couvert tous les gabarits, complété de quatre mesures outillées (les règles d'accessibilité d'`angular-eslint`, un ratio de contraste sur les couleurs écrites par ce dépôt, un balayage structurel des gabarits, une sonde sur le comportement de `<mat-icon>`). Tous ses écarts ont été corrigés, et chacun est tenu par un des contrôles ci-dessous :

| Thématique RGAA | Écart relevé | Correction |
| --- | --- | --- |
| 1 — Images | `aria-label` d'icônes jamais restitués (`MatIcon` les masque) | `aria-hidden="false"` en dur |
| 3 — Couleurs | barre de marque à 3,24:1 ; accent de déploiement sans plafond en clair | bandeau `#007eb2` sous un texte blanc (4,54:1), le même en clair et en sombre ; clarté OKLCH bornée dans les deux schémas (`branding.spec.ts`) |
| 5 — Tableaux | `role="grid"` sans clavier, tables sans `caption`, `scope` absent | grille réelle ou tableau natif ; `caption` ; `scope` |
| 7 — Scripts | glisser-déposer sans équivalent clavier ; cellule du pivot inatteignable ; raccourcis mono-touche | dialogue « Déplacer … vers » ; tabindex itinérant ; interrupteur des raccourcis |
| 7.5 — Messages de statut | une trentaine d'erreurs et de verdicts inertes | `app-status-message` |
| 9 — Structuration | écrans sans `<h1>`, `mat-card-title` non-titres | un `<h1>` par écran |
| 12 — Navigation | espace animateur sans lien d'évitement ni reprise de focus | lien d'évitement et `<main>` refocalisé dans les deux coques |
| 13 — Consultation | nouvelles fenêtres non annoncées ; PDF non balisés ; pas de déclaration | directive `NewWindowLink` ; titre et langue des PDF, tous balisés (PDF/UA-1) ; page `/declaration-accessibilite` |

Conformes sans correction : les **formulaires** (thématique 11 : un `mat-label` par champ, erreurs en `mat-error`, `autocomplete` sur les données de l'utilisateur), l'absence de **cadres** et de **multimédia**, les **éléments obligatoires** (`<html lang>` réécrit avec le catalogue, un `<title>` par route), la **présentation** (aucun `user-scalable=no`, un seul `outline: none` compensé par un `:focus-visible`) et les **limites de temps** (aucune imposée).

## Ce qui empêche les écarts de revenir

| Contrôle | Où | Ce qu'il refuse |
| --- | --- | --- |
| 12 règles a11y d'`angular-eslint` | `npm run lint` | les huit familles de régressions que le linter de gabarit voit (clic sans clavier, `tabindex` positif, `autofocus`…) |
| `icon-labels-check` | job `frontend` | une icône porteuse d'information masquée, ou sans nom |
| `headings-check` | job `frontend` | un écran routé sans exactement un `<h1>`, un `<mat-card-title>` élément |
| `status-messages-check` | job `frontend` | une erreur ou un verdict dans un élément sans `role` |
| `table-headers-check` | job `frontend` | un `<th>` sans `scope` |
| `new-window-check` | job `frontend` | un lien `target="_blank"` qui ne l'annonce pas |
| `colour-tokens-check` | job `frontend` | une couleur écrite ailleurs que dans le fichier de jetons, une couleur sans sa paire clair/sombre, une paire texte/fond des jetons sous 4,5:1 dans l'un des deux schémas (bandeau compris) |
| `e2e/accessibilite.spec.ts` | job `e2e` de `tests.yml` | toute anomalie *serious* ou *critical* d'axe-core hors ligne de base, sur les écrans représentatifs (les six de l'espace animateur rejoués sur téléphone) ; un défilement horizontal à 320 px de large sur les pages publiques et l'espace animateur |

La spec axe mesure ce qu'aucun linter ne voit : le contraste une fois les thèmes appliqués, les régions, les noms accessibles calculés à l'exécution. Elle part d'une **ligne de base gelée** écran par écran (`LIGNE_DE_BASE`) qui ne peut que décroître : une règle d'axe-core qui ne remonte plus fait échouer la spec tant qu'elle n'est pas retirée de la liste.

## Ce qui reste ouvert

- **Aucun parcours n'a été joué sous lecteur d'écran** (NVDA, JAWS, VoiceOver) : ordre de lecture et verbosité ne sont couverts ni par l'audit statique ni par axe. Une déclaration de conformité demande un audit humain sur la grille complète.
- **Tous les PDF sont balisés** : le planning individuel (le livret et la feuille recto verso), le planning global, l'affichette de stand, la feuille de régie, le rapport de conformité et l'export des données d'une personne. Chacun est écrit en HTML puis rendu au format PDF/UA-1 : titres, tableaux avec en-têtes de colonne et de ligne, liens, texte de remplacement des images et ordre de lecture, polices embarquées. Tous passent le validateur veraPDF. Un lecteur d'écran parcourt le livret et l'affichette par leurs titres et leurs tableaux (essai fait sur l'arbre d'accessibilité que Firefox en tire, celui que lit Orca) ; pour les autres, l'ordre de lecture a été relu sur leur arbre de structure. Le pied de page (pagination, date d'édition) est marqué comme décoratif : un lecteur d'écran le saute.
- **Sous fournisseur d'identité (OIDC), la fin de session n'est pas annoncée** : sa durée est celle du fournisseur, que l'application ne connaît pas. Une session locale (compte de configuration, comptes de l'application) est annoncée **deux minutes avant sa fin** par un dialogue d'alerte qui la prolonge d'un geste ; la durée restante est lue du serveur par une route qui ne la prolonge pas. Dans les deux cas, la fin mène à `/login` avec l'adresse quittée, onglet et filtres compris, et la reconnexion y ramène ; les brouillons de la fiche animateur, de la fiche stand, de la création guidée d'un stand, de la consigne et de l'ajustement manuel restent proposés à la réouverture du formulaire ; les autres formulaires, plus courts (éditions groupées, réglages météo, série de créneaux, verrouillages), n'en ont pas.
- **Les couleurs sont mesurées deux à deux, pas en situation** : `colour-tokens-check` calcule le contraste des paires texte/fond que le fichier de jetons déclare, dans les deux schémas ; une page qui pose un texte sur un autre fond que celui de sa paire n'est mesurée que par axe, une fois le thème appliqué.
