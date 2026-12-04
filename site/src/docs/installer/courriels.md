# Faire arriver vos e-mails

> **En bref**
>
> - Vous réglez le relais SMTP et le domaine d'envoi pour que codes d'accès, plannings et relances arrivent en boîte de réception.
> - Il vous faut un relais SMTP (`MAIL_HOST` et `MAIL_FROM` obligatoires) et la main sur le domaine (SPF, DKIM, DMARC).
> - À retenir : testez vers trois boîtes différentes, dont Gmail et Outlook, et vérifiez l'arrivée en boîte de réception, pas seulement le départ.

Vous réglez le relais SMTP et le domaine d'envoi de façon que les codes d'accès, les plannings et les relances arrivent en boîte de réception, puis vous apprenez à lire ce que l'application garde de chaque envoi.

## 1. Brancher le relais SMTP

Dans le `.env.prod` :

```properties
MAIL_HOST=smtp.example.org
MAIL_PORT=587
MAIL_USERNAME=...
MAIL_PASSWORD=...
MAIL_START_TLS=REQUIRED
MAIL_FROM=planning@<domaine>
```

`MAIL_HOST` et `MAIL_FROM` sont obligatoires. Le compose de production prend `587` et `REQUIRED` par défaut, là où l'application seule part sur un Mailpit local (`1025`, sans TLS). Renseignez aussi `MAIL_ADMIN` : c'est l'adresse qui reçoit les demandes d'échange, la fin de résolution si l'édition le demande, l'alerte météo et l'échec de la sauvegarde de nuit.

Les mails partent au nom de « <événement> – organisation » (`MAIL_FROM_NAME` pour en choisir un autre). Pour que « Répondre » atteigne une personne et non la boîte technique, renseignez `MAIL_REPLY_TO`. Le pied des mails adressés aux animateurs nomme l'événement et, si l'édition a un contact (Paramètres, carte « Contact de l'organisation »), dit qui prévenir quand l'adresse n'est plus la bonne.

## 2. Régler le domaine

Côté domaine, l'application n'y peut rien, et c'est pourtant ce qui décide si le message est accepté : SPF (autorisez le relais utilisé), DKIM (signez, et publiez la clé) et DMARC (au minimum une politique de surveillance, alignée sur le domaine de `MAIL_FROM`).

## 3. Tester avant la première diffusion

Envoyez un planning de test vers **trois boîtes différentes**, dont Gmail et Outlook, qui sont les plus stricts, et vérifiez qu'il arrive en boîte de réception, pas seulement qu'il part. La page *Débogage* (Ctrl+K, ou `/debug`, onglet *Vérifications*) propose « Envoyer un mail de test ».

Chaque mail part en **deux parties** : un texte brut et une version HTML aux couleurs du déploiement (clés `pdf-*` de `BRANDING_COLORS`, `BRANDING_ORGANISATION` au pied de page), identiques mot pour mot. Le logo (clé `pdf-logo` de `BRANDING_IMAGES`) est embarqué dans le message : aucune image n'est chargée depuis un serveur à l'ouverture, ce que les clients de messagerie bloquent et que les filtres antispam pénalisent. Avec `MAIL_MOCK=true`, rien ne part : les mails sont journalisés, et l'écran dit « simulé » pour qu'une recette ne passe pas pour une diffusion.

## 4. Lire ce qui est gardé de chaque envoi

Chaque courriel adressé à un animateur (planning publié ou renvoyé, code d'accès, invitation à déclarer, relances, rappel de la veille, échanges, covoiturage, absences) laisse **une ligne** dans la table `envoi_mail` : l'identifiant de la personne, le modèle du courriel, « parti » ou « en échec », la catégorie de l'échec et la date. Ni l'adresse, ni le contenu, ni la réponse du serveur de messagerie, qui cite volontiers l'adresse refusée. C'est ce que lisent la colonne *Accusé de réception* de la page Animateurs (« échec d'envoi » au lieu de « silencieux »), le filtre « Échec d'envoi » (`?envoi=echec`) et le signal de la fiche animateur.

| Catégorie | Ce que le relais a répondu | Ce que vous faites |
| --- | --- | --- |
| Serveur injoignable | rien : connexion refusée, nom inconnu, délai dépassé, TLS en échec | vérifier `MAIL_HOST`, `MAIL_PORT`, le réseau |
| Authentification | 530, 535, 5.7.8, et un 5.7.x qui parle d'authentification (« relaying denied, authentication required ») | vérifier `MAIL_USERNAME` et `MAIL_PASSWORD` |
| Adresse refusée | 5.1.x ; 550, 551, 553 quand aucun code étendu ne précise | corriger l'adresse de la fiche |
| Refus temporaire | tout 4xx, et la boîte pleine (552, 5.2.2) | rien : l'envoi suivant est autorisé |
| Autre | le reste : expéditeur ou relais refusés (550 ou 553 5.7.1), rejet pour spam, erreur avant l'envoi… | lire le journal du serveur, vérifier `MAIL_FROM` |

Un 550 ou un 553 ne veut pas toujours dire « adresse refusée » : avec un code étendu, seul un `5.1.x` vise le destinataire, et un `553 5.7.1 Sender address rejected` ou un `550 5.7.1 Relaying denied` vise l'application (un `MAIL_FROM` que le relais n'accepte pas, un relais qui n'autorise pas l'envoi).

**Une adresse refusée n'est plus relancée**, ni à la main ni la nuit, tant que la fiche n'a pas été modifiée depuis l'échec : le même courriel rencontrerait le même refus. N'importe quelle modification de la fiche lève la consigne et le signal (aucune empreinte de l'adresse n'est gardée) ; le passage suivant des envois automatiques relance alors la personne, et « Relancer maintenant » le peut aussitôt.

### Ce que « parti » veut dire

« Parti » signifie « remis au relais », pas « reçu » ni « lu ». Un relais authentifié accepte presque toujours le destinataire et renvoie le refus **plus tard**, par un avis de non-remise adressé à `MAIL_FROM` que personne ne relève aujourd'hui : la catégorie « adresse refusée » se verra rarement, l'écran montre surtout les pannes du relais.

### Combien de temps les lignes restent

Les lignes vivent aussi longtemps que l'historique des actions (`JOURNAL_RETENTION`, quatre-vingt-dix jours par défaut, voir [la conservation des données](conservation-des-donnees.md)) : la purge de nuit retire les plus anciennes, toutes éditions confondues, et elles disparaissent avec leur édition. Elles voyagent dans l'export SQL et ne sont pas recopiées quand on duplique une édition. Les rappels de la veille et les relances partent d'une tâche planifiée qui a ses propres règles : [les envois automatiques](envois-automatiques.md).

## 5. Limiter la cadence des envois

Certains relais plafonnent les envois à l'heure : une publication de cent cinquante mails peut dépasser le plafond, et la fin de la liste échoue. `MAIL_MAX_PER_MINUTE` pose une limite d'instance, en mails par minute ; `0`, la valeur par défaut, n'en pose aucune et rien ne change.

Choisissez la valeur en divisant le plafond de votre relais par soixante, avec de la marge : 500 mails par heure donnent au plus 8 par minute, 6 pour être tranquille. Les mails partent alors régulièrement, un toutes les `60 / valeur` secondes : cent cinquante mails à 6 par minute prennent vingt-cinq minutes.

Avec une limite, **la publication seule** part en tâche de fond : elle publie le plan tout de suite et répond « envoi lancé », l'onglet *Envoyer* de Diffuser montre la progression (« 63 / 150 ») et vous pouvez quitter l'écran. Pendant l'envoi, **toute autre publication est refusée**, y compris « Prévenir les N personnes » d'Aujourd'hui et d'Échanges : cent cinquante personnes à 10 par minute, c'est un quart d'heure d'attente, et c'est ce qui doit décider de votre limite. Un envoi planifié (« Prévenir plus tard ») n'est pas touché : il part à son heure pour les personnes qui restent à prévenir. Après un redémarrage, la progression ne compte que les personnes restantes (« 12 / 87 » et non « 63 / 150 »). Si l'application redémarre en route, elle reprend au démarrage là où elle en était, sans écrire deux fois à la même personne ; un envoi qui s'arrête sur une erreur est rendu : il reste à envoyer, et « Envoyer maintenant » ou le passage horaire le reprend. La publication planifiée suit la même cadence. Une valeur négative, comme une valeur qui n'est pas un nombre, empêche le démarrage avec une phrase qui le dit.

La limite ne s'applique pas, dans cette version, à la relance, à l'envoi individuel ni à l'invitation à déclarer : ils restent synchrones. Le code d'accès à l'espace, le mail de test et les mails de compte ne sont jamais ralentis. Les mails d'une publication sont comptés seuls : si ces autres envois partent juste après une grande publication, tenez compte du plafond de votre relais.
