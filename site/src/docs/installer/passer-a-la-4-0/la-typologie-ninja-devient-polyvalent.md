---
ordre: 110
---

### La typologie « ninja » devient « polyvalent »

- **Après** : elle s'appelle « polyvalent ». La migration `V140` renomme la colonne et son index et corrige les noms de champs du journal des actions. La règle `preserverBufferPolyvalents`, ses poids et son interrupteur ne changent pas. L'API, les exports YAML et CSV et les outils MCP disent `polyvalent`, les clés dérivées suivent (`polyvalentConfigure`, `typologiePolyvalenteDefinie`), les écrans disent « Typologie polyvalente ». Le drapeau `premium` des stands garde son nom.
- **Ce que vous faites** : rien pour vos données ni vos fichiers. Les anciens noms sont lus pendant toute la 4.x (clé JSON et YAML `ninja`, en-tête CSV `ninja`, signalé ligne par ligne au rapport d'import) et retirés en 5.0. Seuls les scripts qui *lisent* une clé `ninja` d'une réponse ou d'un export doivent changer.
