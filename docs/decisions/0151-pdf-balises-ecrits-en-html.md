# 0151 — Les PDF balisés sont écrits en HTML

- **Statut** : accepté
- **Date** : décembre 2026
- **Portée** : `service/export/` (le planning individuel d'abord, puis les autres PDF), `templates/pdf/`, les polices embarquées

## Contexte

Un lecteur d'écran ne lit un PDF par ses titres, ses tableaux et ses liens que
si le fichier est **balisé** : un arbre de structure qui dit ce qu'est chaque
morceau de la page, et dans quel ordre le lire. La norme PDF/UA-1 en fixe les
exigences : tout le contenu balisé ou marqué comme décoratif, polices
embarquées, liens et images décrits.

Les PDF sont écrits avec OpenPDF. Elle sait baliser, mais seulement à la
main : chaque morceau marqué un par un sur le canevas. Ce qu'écrit
`Document.add`, la façon dont tous les documents sont mis en page, échappe à
toute balise. Un tableau ainsi ajouté tombe dans une balise d'un seul bloc,
sans ses cellules. Un paragraphe s'écrit dans une autre couche de la page,
hors de toute balise. Un prototype balisé à la main passe la norme, mais il
faudrait réécrire chaque document en dessin direct, et une balise oubliée ne
se voit pas à l'œil.

## Décision

Un PDF balisé s'écrit en **gabarit HTML** sous `templates/pdf/`, rendu par
openhtmltopdf (LGPL, sur Apache PDFBox) en mode PDF/UA. La structure se lit
dans le HTML : un `<h2>` est un titre, un `<th scope="row">` un en-tête de
ligne, un `<img alt>` une figure décrite. `HtmlPdf` fait le rendu.

- Le gabarit ne décide rien : le générateur Java lui passe chaque phrase et
  chaque chiffre déjà écrits, comme un mail reçoit les siens.
- Les polices sont embarquées : Liberation Sans, de mêmes métriques que la
  Helvetica des anciens documents, sous licence SIL Open Font, livrée à côté des
  fichiers. Une police standard non embarquée est interdite par la norme.
- Un tableau ne sert qu'à des données. La mise en page passe par des blocs, sinon
  un lecteur d'écran annonce un tableau là où il n'y en a pas.
- Pas d'espacement de lettres sur un texte : le lecteur de Firefox le lit
  lettre par lettre.
- Le pied de page est de la pagination, marqué comme décoratif : la date du plan
  que le lecteur doit entendre est écrite sous le nom.

Le planning individuel est le premier document écrit ainsi. Les autres suivent
un par un, chacun sur le même modèle. OpenPDF reste pour eux tant qu'ils n'ont
pas basculé.

## Ce qui a été écarté

- **OpenPDF balisé à la main** : aucune dépendance de plus, mais une
  réécriture aussi lourde, et une structure qui tient à la vigilance de chacun.
- **iText 9** : il balise par son API de mise en page, mais c'est une dépendance
  bien plus lourde, sous AGPL, qui pèse sur qui réutilise le code.

## Conséquences

- Une dépendance de plus, openhtmltopdf et PDFBox, et trois fichiers de police
  dans l'image.
- Le gabarit est du XHTML : un élément vide se ferme (`<br/>`), une espace
  insécable s'écrit `&#160;`. Le CSS est celui d'openhtmltopdf : CSS 2.1 et
  pages imprimées, sans flex ni grid.
- Un document balisé se vérifie par ce qu'un lecteur d'écran en lit : les tests
  lisent son arbre de structure (`ReadingOrder`), pas la géométrie de la page.
  La norme entière se vérifie avec veraPDF, hors de la suite.
