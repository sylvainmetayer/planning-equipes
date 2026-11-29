---
ordre: 80
---

### Le contrat de l'API dit ce qui peut être nul

L'application ne répond pas autrement qu'en 4.x : c'est sa description, `/q/openapi` et [`openapi.json`](repo:docs/schema/openapi.json), qui devient exacte sur deux points, la présence d'un champ et la valeur `null`.

- **Avant (4.x)** : le contrat déclarait presque tous les champs facultatifs et aucun `null`. Un client généré depuis lui recevait pourtant des `null` dans des champs annoncés comme une chaîne, un nombre ou un objet (une date pas encore renseignée, le code d'un emplacement, le courriel d'un animateur), et un outil de validation des réponses les signalait comme des écarts.
- **Après (5.0)** : un champ d'une réponse est déclaré `required` quand il est toujours écrit, et son type admet `null` (`"type": ["string", "null"]`, ou `anyOf` avec `{"type": "null"}` pour un objet) quand il peut l'être. Un champ que le serveur omet au lieu de l'écrire à `null` reste facultatif et porte `x-absent-when-null`. Dans un corps de requête, `required` garde son sens : le serveur refuse la requête sans ce champ.
- **Ce que vous faites** : si vous générez un client depuis le contrat, régénérez-le et recompilez ce qui le lit. Les champs devenus obligatoires se lisent sans test de présence ; ceux qui admettent `null` demandent le test que le type, jusque-là, ne réclamait pas. Si vous appelez l'API sans client généré, vous n'avez rien à changer.
