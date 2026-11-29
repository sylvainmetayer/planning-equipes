# 0134 — Une clé de réponse est présente et non nulle, sauf déclaration

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : `api/PresentUnlessDeclared`, les types exposés par l'API, `docs/schema/openapi.json`, `NullabilityContractStructuralTest`, `testing/ContractNullabilityCheck`, `src/main/webui/scripts/check-api-types.js`

## Contexte

Le contrat OpenAPI publié ne disait pas ce qui peut être nul. SmallRye ne
déduit la présence et la nullabilité d'un champ que d'une annotation, et les
types exposés n'en portaient presque aucune : le serveur écrivait `null` dans
des champs déclarés non nullables, et un client généré depuis le contrat
plantait sur une date ou un texte facultatifs. Jackson n'omet rien par défaut :
une clé sans valeur est écrite à `null`.

## Décision

1. **Une clé de réponse est toujours écrite et porte une valeur.** Un filtre
   de build (`PresentUnlessDeclared`) rend `required` toute propriété d'un
   schéma qu'aucun corps de requête n'atteint. Seule l'exception s'annote.
2. **Un champ qui peut être nul le dit** : `@Schema(nullable = true)` sur le
   champ ou le composant du record.
3. **Une clé omise quand elle est nulle le dit aussi**, par l'extension
   `x-absent-when-null` : facultative, jamais nulle.
4. **Un schéma qu'une requête atteint garde un `required` qui parle de la
   requête** : ce que le serveur refuse s'il manque. Décrire ne doit jamais
   faire refuser une requête acceptée jusque-là ; aucun `@NotNull` n'est posé.
5. **Deux filets tiennent la règle.** Un test structurel refuse ce que le type
   Java trahit (un type boîte ou un `Optional` ni nullable ni argumenté, un
   primitif déclaré nullable). Un filtre posé sur chaque test qui démarre
   l'application fait échouer l'appel dont la réponse porte un `null`, ou
   oublie une clé, que le contrat interdit.
6. **Les types du frontend restent écrits à la main**, comparés au contrat sur
   ces deux faits.

## Conséquences

- Le contrat change pour qui génère un client : c'est une rupture, portée par
  la 5.0.
- Un type à la fois envoyé et reçu sous un seul schéma (une fiche de stand,
  d'animateur, de créneau) sous-déclare `required` en réponse : lâche, jamais
  faux.
- Un champ nullable n'est sûr que si un test le reçoit nul : le filet
  d'exécution ne voit que les réponses que la suite demande.

## Options écartées

- **Annoter chaque champ, présent ou nul** : plusieurs milliers d'annotations
  pour dire la règle générale, et autant d'occasions d'en oublier une.
- **Rendre nullable tout champ non requis par un filtre seul** : le contrat ne
  ment plus mais ne dit plus rien, un client devant traiter `null` partout.
- **Scinder les types lus et écrits en deux schémas** : exact, mais double
  chaque type du référentiel sur le fil et dans le frontend.
- **Générer les types du frontend depuis le contrat** : demande un outil de
  génération, donc une dépendance de plus.
