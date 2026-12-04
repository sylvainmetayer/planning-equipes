# Tenir le registre RGPD de votre instance

> **En bref**
>
> - Vous tenez les obligations de l'hébergeur de l'instance d'une autre organisation : convention de sous-traitance (art. 28), registre des traitements (art. 30), procédure de notification d'atteinte (art. 33).
> - Il vous faut un écrit signé avec votre client avant la première mise en production, même pour un hébergement gratuit.
> - À retenir : l'exemption des organismes de moins de 250 salariés ne joue pas ; ne recopiez pas un modèle de DPA générique, partez de celui de la CNIL pour les petites structures.

Si vous hébergez l'instance d'une autre organisation que la vôtre, trois obligations naissent au premier hébergement, même gratuit : une convention de sous-traitance (art. 28), un registre des traitements (art. 30) et une procédure de notification d'atteinte (art. 33, [son guide](rgpd-atteinte-aux-donnees.md)). La convention se signe avant la mise en production, le registre se tient, la procédure se décide **avant** d'en avoir besoin. [Ce que l'instance conserve et n'efface pas](rgpd-limites-a-consigner.md) se consigne au registre tel quel.

> **Ce n'est pas un avis juridique.** La qualification exacte du responsable de traitement dans une association et la portée de l'engagement d'assistance méritent un regard de juriste.

Le durcissement est dans [`securite.md`](securite.md), l'exploitation dans [`exploitation.md`](exploitation.md).

## Qui est quoi

| Rôle | Qui | Pourquoi |
| --- | --- | --- |
| Responsable de traitement | L'organisateur | Employeur ou donneur d'ordre des personnes planifiées, il décide des finalités et des moyens. Ce sont **ses** informations qui remplissent les variables `LEGAL_*` ([mentions légales](mentions-legales.md)) |
| Sous-traitant | Celui qui héberge l'instance | Il traite des données personnelles **pour le compte** du responsable, sans décider de la finalité |
| Sous-traitants ultérieurs | Hébergeur d'infrastructure, relais SMTP, Bugsink, Cloudflare | Chacun n'existe que si la brique correspondante tourne (voir [le gabarit d'entrée](rgpd.md#remplir-une-entrée-du-registre)) |

L'analyse RGPD des services que l'application utilise (relais SMTP, suivi d'erreurs) est dans [`observabilite.md`](observabilite.md#rgpd) ; ce qui suit traite le rôle de l'hébergeur vis-à-vis de son client.

## Signer la convention de sous-traitance

Avant la première mise en production, même pour un hébergement gratuit, vous signez avec votre client un écrit à contenu imposé par l'art. 28 (pas un contrat commercial : deux pages suffisent pour un intégrateur seul et une association). Un document autonome suffit ; le jour où des conditions générales de vente existent, il en devient l'annexe.

| Point imposé par l'art. 28.3 | Ce qu'il contient ici |
| --- | --- |
| Objet, durée, nature et finalité | Hébergement et exploitation d'un outil de planification d'équipes, pour la durée de la mise à disposition |
| Catégories de données et de personnes | Le socle du [gabarit d'entrée](rgpd.md#remplir-une-entrée-du-registre), dont des **mineurs** : ce mot justifie les mesures renforcées |
| Obligations du sous-traitant | N'agir que sur instruction documentée, confidentialité des personnes autorisées, mesures de sécurité, **pas de sous-traitance ultérieure sans autorisation** : nommez dans l'écrit les briques de la liste des sous-traitants ultérieurs |
| Sort des données en fin de contrat | Restitution ou suppression, **au choix du responsable**, à trancher explicitement. Restitution par l'export SQL ([exports et archives](../comprendre/exports-et-archives.md)), suppression par la [purge manuelle](conservation-des-donnees.md#la-purge-manuelle) |
| Assistance | Aide aux demandes d'exercice de droits (l'écran *Demande d'une personne*, [sa procédure](rgpd-limites-a-consigner.md)), et **notification d'atteinte sans délai** : la clause et le délai engagé se recopient de [la procédure d'atteinte](rgpd-atteinte-aux-donnees.md) |
| Audit | Mise à disposition du registre de l'instance et de la description de son durcissement ([Exposer l'instance sur Internet](securite.md)) |

Ne recopiez pas un modèle de DPA générique : ils sont écrits pour des prestataires SaaS multi-clients et promettent ce qu'un intégrateur seul ne tient pas (astreinte, audit sur site, sous-traitants certifiés), et une obligation signée sans être tenue est un engagement opposable. Partez du modèle de la CNIL pour les petites structures.

## Tenir le registre des traitements (art. 30)

L'exemption des organismes de moins de 250 salariés **ne joue pas** pour un traitement régulier, et héberger un planning d'animateurs en est un. Le registre à tenir est celui du **sous-traitant** (art. 30.2), à cinq rubriques :

1. l'identité et les coordonnées de l'hébergeur et de **chaque** responsable de traitement pour lequel il agit ;
2. les catégories de traitements réalisés pour chacun ;
3. les transferts hors UE, le cas échéant ;
4. les sous-traitants ultérieurs ;
5. une description générale des mesures de sécurité.

Catégories de données et durées ne sont pas exigées d'un sous-traitant ; le [gabarit d'entrée](rgpd.md#remplir-une-entrée-du-registre) les garde (modèle de la CNIL), et il sert de fiche de reprise quand quelqu'un d'autre récupère l'instance. Le registre nomme des clients : tenez-le hors dépôt, dans un tableur ou un document versionné, avec **une entrée par instance hébergée**.

## Remplir une entrée du registre

Le socle est **identique pour toutes les instances** (même application, même modèle, mêmes mesures) ; seul le bloc variable se remplit par client, **en même temps que le `.env.prod`**.

### Le socle commun

| Rubrique | Contenu |
| --- | --- |
| Catégories de personnes | Animateurs, **dont des mineurs** ; encadrants et managers |
| Catégories de données | Nom, prénom, **date de naissance** (jamais lue par le compte en lecture seule, qui lit seulement si la personne est mineure au premier jour de l'événement), adresse électronique (facultative, jamais lue par le compte en lecture seule), **téléphone (facultatif, pour appeler un remplaçant le jour J, ou une personne qui n'a pas répondu à son planning ; seuls l'administrateur et l'organisateur le lisent (fiche, Aujourd'hui, lignes à appeler de Diffuser), jamais le compte en lecture seule, et aucun export de la liste ne le contient, la feuille de régie du jour J mise à part ([limites à consigner](rgpd-limites-a-consigner.md)) ; l'animateur le corrige lui-même dans son espace, et l'historique ne garde que le nom du champ)**, compétences, souhaits d'affectation, jours d'indisponibilité, **deux jetons d'accès** (espace animateur et abonnement au calendrier), **liens d'affichage mural** (jeton haché, libellé, dernier accès), affectations et échanges, **déclarations de disponibilités, dont un commentaire libre**, **demandes de covoiturage** (coéquipiers nommés), instantanés de planning, sessions et journaux d'accès, **historique des actions** (identifiants et noms de champs, sans valeurs), **résultat de chaque courriel à un animateur** (parti ou en échec, et pourquoi, sans adresse ni contenu ; ni le journal ni le suivi d'erreurs ne reçoivent l'adresse qu'un refus du relais citerait), **contact d'urgence et représentant légal** (nom et téléphone, facultatifs : données d'un tiers), **téléphone et adresse de contact publiés par l'organisation à ses animateurs, par édition** (souvent le numéro personnel d'un coordinateur : une donnée personnelle de l'encadrement, montrée à tous les animateurs de l'édition) |
| Traitements réalisés | Hébergement, planification et résolution, **affichage du planning du jour sur un écran de la salle de contrôle** (prénom et initiale par défaut), **import d'un fichier d'animateurs** (traité en mémoire, jamais conservé), envoi d'e-mails (codes d'accès, plannings individuels, échanges, **rappels et relances de nuit**) **et enregistrement de leur résultat**, sauvegarde, **journalisation des actions d'administration**, purge |
| Destinataires | L'organisateur via l'administration ; l'animateur via son espace **et l'application d'agenda à laquelle il communique son adresse d'abonnement** ; les autres animateurs pour la part visible du planning ([`securite.md`](securite.md)) ; **toute personne devant un écran d'affichage mural** ; le relais SMTP |
| Mesures de sécurité | TLS et HSTS ; en-têtes CSP et `Referrer-Policy` (**les jetons voyagent dans l'URL**) ; chiffrement des sessions ; limitation de débit sur les codes d'espace et verrouillage du formulaire de connexion ; origine injoignable autrement que par le reverse proxy ; sauvegarde nocturne `pg_dump` en rotation dans un volume dédié, dont l'**externalisation chiffrée hors machine reste à la charge de l'exploitant** ([sauvegarde et restauration](sauvegarde-et-restauration.md)) |

### Le bloc variable, par instance

| Rubrique | Où le lire |
| --- | --- |
| Responsable de traitement et contact | clés `responsable-traitement` et `contact` de `LEGAL_MENTIONS` |
| Base légale déclarée | clé `base-legale` de `LEGAL_MENTIONS` |
| Durée de conservation annoncée | clé `conservation` de `LEGAL_MENTIONS` ; voir [la limite de conservation](rgpd-limites-a-consigner.md#la-purge-automatique) |
| Hébergeur d'infrastructure | clé `hebergeur` de `LEGAL_MENTIONS` |
| Relais SMTP | `MAIL_HOST` |
| Suivi d'erreurs | `SENTRY_DSN` renseigné ⇒ Bugsink, hébergement UE, **pas de transfert à déclarer** |
| Mesure d'audience | `CLOUDFLARE_WEB_ANALYTICS_TOKEN` renseigné ⇒ **transfert hors UE à déclarer**. Le défaut est vide : ne rien poser suffit à l'éteindre (le profil `%prod` portait autrefois le token de l'éditeur, voir [`observabilite.md`](observabilite.md)) |
| Vérification des mises à jour | Sur une version taguée, le navigateur de l'**administrateur connecté** demande à `api.github.com` s'il existe une release plus récente ([`versioning.md`](versioning.md)). Aucune donnée d'animateur ne part : seule l'adresse IP de l'administrateur atteint GitHub Inc. (États-Unis), l'espace animateur ne le fait jamais. Rien à déclarer au registre, mais la politique de confidentialité le dit, puisqu'aucune variable vide ne l'éteint. Pour l'éteindre, retirez `https://api.github.com` de `connect-src` dans `CSP` ([les en-têtes du navigateur](securite-navigateur.md#réglage)) |
| Webhooks sortants | Paramètres › Instance ⇒ Slack, Discord, Telegram, un pont Matrix ou un outil d'automatisation reçoivent les événements. **Aucune donnée personnelle** : des comptes et des identifiants techniques, jamais un nom, une adresse, une date de naissance ni un jeton (`WebhookFormatsTest` le vérifie pour chaque événement et format). Compromis assumé : les événements d'absence et de remplacement donnent une date et un siège, sans nom ni motif ; dans une très petite équipe, cette date peut suffire à reconnaître la personne, ne les cochez que pour un canal que vous maîtrisez. Livraisons gardées 30 jours, hors de l'export SQL |
| Notifications push de l'espace (expérimentales) | **Sous-traitants techniques** : le service de push du navigateur de la personne (Google, Apple, Mozilla ou Microsoft) reçoit un message **chiffré de bout en bout** (RFC 8291) qu'il ne peut pas lire, et sait seulement **qu'une notification a été envoyée à cet appareil**, à quelle heure, et l'adresse IP du serveur. Rien n'est envoyé sans l'activation explicite de la personne ; sans paire VAPID, aucun appel ([les variables](variables-environnement.md)). Le texte d'une notification ne nomme personne et ne dit rien d'un mineur. L'adresse de l'appareil est **chiffrée au repos**, ne sort dans aucun export ni dump, et part avec la fiche ; à consigner dans le registre avec ces services |
| Service météo (`METEO_URL`) | Destinataire technique, **sans donnée personnelle** : chaque matin, les coordonnées arrondies (0,01°) des lieux et des dates partent vers Open-Meteo avec l'adresse IP du serveur, jamais d'un navigateur. `METEO_ENABLED=false` l'éteint |
| Contact de notification et son suppléant | Nommés dans la convention ([qui on appelle](rgpd-atteinte-aux-donnees.md#qui-on-appelle)) : **une personne, pas une adresse générique** |
| Dates | Début et fin de l'hébergement |

## Tenir le journal des purges et des restaurations

La purge automatique écrit elle-même son journal ([journal de conservation](conservation-des-donnees.md#le-journal-de-conservation)) : reportez-en les lignes au registre ; les demandes d'une personne (export, anonymisation, suppression) y inscrivent aussi une ligne par édition, sans nom. La [purge manuelle](conservation-des-donnees.md#la-purge-manuelle), elle, se termine par « noter la date et le périmètre dans le registre » : une ligne par opération, dans le même document que le registre.

| Colonne | Contenu |
| --- | --- |
| Date | Date de l'opération |
| Nature | Purge de conservation, suppression sur demande, ou restauration |
| Périmètre | Édition supprimée, ou fiche animateur ; la suppression est en cascade sur les tables portant `edition_id` |
| Dump archivé | Référence de la sauvegarde chiffrée prise avant l'opération |
| Vérification | Espace animateur **et adresse d'abonnement** d'un jeton supprimé répondant bien `404` |

Une purge manuelle sans écrit ne prouve rien : seul un journal, celui de l'application ou le vôtre, rend tenable la durée annoncée par la clé `conservation`.

## Le rythme de tenue

| Quand | Quoi |
| --- | --- |
| Avant chaque première mise en production | Convention signée des deux côtés, puis création de l'entrée de registre |
| À chaque changement de brique tierce | Mise à jour des sous-traitants ultérieurs et des transferts : un changement de variable d'environnement est un changement de registre |
| À chaque purge ou restauration | Une ligne dans le journal des purges |
| À chaque atteinte, notifiée ou non | Une ligne dans le [journal des atteintes](rgpd-atteinte-aux-donnees.md#qui-on-appelle) ; l'art. 33.5 ne distingue pas |
| Une fois par an, après l'événement | Relecture de toutes les entrées, avec la purge |
| En fin d'hébergement | Sort des données tranché et exécuté, date portée au registre |
