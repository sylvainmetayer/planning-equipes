---
ordre: 100
---

### Les paramètres de l'édition en quatre sections

- **Après (4.0)** : quatre sections, `legal`, `organisation` (les anciens « qualité »), `notifications` et `calcul` (l'ancien « solveur », réduit au mail de fin de résolution, avec le budget de l'instance en lecture seule). L'API les sert sous `GET /api/parametres` et `GET`/`PUT /api/parametres/<section>`, qui refuse en 400 un champ étranger à la section. Chaque section porte `modifieLe`, que le `PUT` renvoie : une section écrite depuis répond `409` (`MODIFICATION_CONCURRENTE`) ; sans `modifieLe`, rien n'est contrôlé (migration `V150`, une colonne par table). Deux outils MCP les remplacent : `consulter_parametres` et `modifier_parametres` (argument `section`). Un scénario les range sous `parametres:` (`legal` et `organisation` ; les notifications n'en font pas partie, comme avant).
- **Ce que vous faites** : rien pour vos données ni vos fichiers : les scénarios v1 et v2 sont convertis à la lecture. Les anciennes racines d'API répondent comme alias obsolètes (`deprecated` dans l'OpenAPI) pendant toute la 4.x : elles ignorent un champ inconnu, renvoient `modifieLe` sans le contrôler (le dernier qui écrit gagne) et disparaissent en 5.0. Pour les anciens outils MCP, voir [les anciens noms d'outils](../comprendre/mcp-outils.md#anciens-noms-doutils).

À l'écran, *Paramètres* a un onglet par section (*Notifications*, puis *Légal*, *Organisation* et *Calcul* derrière « Réglages avancés »). Trois adresses changent, chacune redirige : `/regles?onglet=calcul` devient `/parametres?onglet=calcul`, `/parametres?onglet=emails` (et l'ancre `#emails` de l'onglet *Édition*) devient `/parametres?onglet=notifications`, `/parametres?onglet=legaux` devient `/parametres?onglet=legal`. Les onglets *Légal* et *Qualité* de *Règles du planning* ont fusionné en un onglet *Règles* à trois blocs, que leurs anciennes adresses ouvrent encore. Mettez vos favoris à jour.
