# 0143 — L'organisateur lit le contact d'urgence d'une personne à la fois

- **Statut** : accepté, implémenté
- **Date** : décembre 2026
- **Portée** : contacts d'urgence et représentants légaux, écran Aujourd'hui, fiche d'un animateur, journal des actions
- **Prolonge** : [0096](0096-le-droit-rh-lit-le-rapport-de-conformite.md) (qui réservait ces contacts au droit RH et aux administrateurs), [0072](0072-une-seule-edition-active.md) (seule l'édition active agit vers l'extérieur)

## Contexte

Un accident ou un malaise arrive pendant l'événement, à un mineur surtout. La
personne à prévenir est déjà dans l'application, mais seuls les administrateurs
et le droit RH la lisaient : l'organisateur qui tient la régie, téléphone en
main, n'y avait pas accès. La décision du 1er décembre 2026 lui ouvre la lecture,
sans ouvrir le reste.

## Décision

1. **L'organisateur lit le contact d'urgence, et le représentant légal d'un
   mineur, d'une personne à la fois**, à la demande : un bouton *Contact
   d'urgence* sur le résultat de recherche d'*Aujourd'hui* et sur la fiche, avec
   un lien d'appel. La finalité est la sécurité des personnes pendant
   l'événement, et elle seule.
2. **Jamais en liste.** La donnée n'est dans aucune réponse qui énumère des
   fiches, ni dans un export, l'écran mural, l'assistant (MCP), le compte en
   lecture seule ou le responsable de stand. La route est fermée au lecteur, et la
   réponse n'est jamais gardée par un navigateur ou un relais (`Cache-Control:
   no-store`, comme pour le responsable de stand).
3. **Dans l'édition active seulement** pour l'organisateur, comme tout ce qui
   part vers un téléphone ou l'extérieur (0072) : une édition inactive refuse en
   `409`, une édition où il n'a pas de droit lui reste fermée. L'administrateur
   garde toutes les éditions.
4. **Chaque lecture laisse une ligne au journal**, sur l'identifiant de la
   personne, jamais un nom ni un numéro. Comme pour toute action, une ligne qui
   ne peut pas s'écrire n'empêche pas la lecture : l'échec est consigné au
   journal technique.
5. **Le compte des mineurs sans contact d'urgence est un signal**, dans la carte
   *Prêt pour l'événement* : il n'impose aucune saisie, la personne restant libre
   de ne rien déposer.

## Limite à connaître

La base légale de cette lecture par l'organisateur (intérêt légitime ou intérêt
vital) n'est pas tranchée par ce document : elle reste à valider par le
responsable de traitement, qui la consigne à son registre.

## Alternatives écartées

- **Réserver la lecture aux administrateurs et au droit RH** : celui qui doit
  appeler n'est pas toujours l'un d'eux, et un accident ne se règle pas par un
  changement de droit.
- **Montrer le contact dans la liste des résultats** : la donnée d'un tiers se
  lit quand on en a besoin, pas parce qu'on cherche quelqu'un.
- **Rendre la saisie obligatoire pour un mineur** : le refus d'enregistrer
  bloquerait une personne pour une information qu'on ne maîtrise pas (0096).
