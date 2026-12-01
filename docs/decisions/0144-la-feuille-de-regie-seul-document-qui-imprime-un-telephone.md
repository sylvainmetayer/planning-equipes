# 0144 — La feuille de régie : le seul document qui imprime un téléphone

- **Statut** : accepté
- **Date** : décembre 2026
- **Portée** : exports PDF, journal des actions, RGPD
- **Prolonge** : [0099](0099-le-lecteur-voit-sans-rien-ecrire.md) (le lecteur ne sort rien de nominatif), [0095](0095-le-responsable-de-stand-lit-son-stand.md) (jamais de téléphone pour le responsable), [0143](0143-l-organisateur-lit-le-contact-d-urgence-d-une-personne.md) (ce que l'organisateur lit d'une personne, à la demande et journalisé)

## Contexte

Le numéro de téléphone d'un animateur sert à appeler un remplaçant le jour J.
Il s'affiche sur la fiche, sur l'écran Aujourd'hui et, pour une ligne à
appeler, sur l'écran Diffuser, à l'organisateur et à l'administrateur
seulement. La règle tenue jusqu'ici : **aucun export ne le porte** (planning
PDF, ICS, CSV, archive, MCP). Mais si le réseau du site tombe, l'écran
Aujourd'hui ne répond plus, et le planning imprimé existe sans les numéros :
personne ne peut appeler qui que ce soit.

## Décision

Une **exception, limitée à un seul document** : la feuille de régie.

1. **Un document, une journée, à la demande** : `GET /api/jour-j/feuille-de-regie`,
   un PDF A4 listant, stand par stand, les horaires, qui tient chaque siège et
   son numéro, les sièges vides étant écrits « à pourvoir ». Il lit le plan en
   place, comme l'écran Aujourd'hui qu'il remplace, jamais le plan publié.
2. **Réservé à l'organisateur et à l'administrateur** : `@NotForLecteur`, donc
   refusé au compte en lecture seule ; le responsable de stand n'atteint pas la
   route. Réponse en `Cache-Control: no-store`.
3. **Journalisé** : chaque téléchargement écrit `EXPORT_FEUILLE_REGIE`, et un
   refus aussi (le filtre de réponse l'enregistre).
4. **Marqué comme tel** : sur chaque page, « Données personnelles — à détruire
   après l'événement », avec la date et l'heure d'édition dans le fuseau de
   l'instance.
5. **Nulle part ailleurs** : ni l'archive de fin d'événement, ni un export
   groupé, ni le MCP, ni un autre PDF. `PlanningPdfContenuTest` continue de
   refuser le numéro dans tous les autres documents.

## Alternatives écartées

- **Un mode hors ligne** de l'écran Aujourd'hui : un cache de données
  personnelles dans le navigateur, bien plus difficile à borner et à détruire
  qu'un papier.
- **Les numéros dans le planning global** : le document se diffuse, il serait
  alors imprimé et laissé partout.
- **Un export libre de n'importe quelle vue** : élargit l'exception au lieu de
  la limiter.

## Conséquences

- Le papier est une copie hors de toute conservation de l'application : sa
  garde et sa destruction reviennent à l'organisateur. La page RGPD de
  l'installation le consigne, avec qui peut l'éditer.
- Ajouter un second document portant un téléphone demande une nouvelle décision.
