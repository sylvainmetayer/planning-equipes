# Préparer la réponse à une atteinte aux données

> **En bref**
>
> - Vous décidez dès maintenant qui vous appelez et sous quel délai en cas d'atteinte aux données.
> - Il vous faut une personne nommée et un suppléant, jamais une adresse générique, avec un numéro de téléphone.
> - À retenir : le sous-traitant ne notifie jamais la CNIL, il alerte le responsable de traitement sans délai injustifié ; les 72 heures du responsable de traitement courent à partir du moment où vous l'avez prévenu.

Décidez maintenant qui vous appelez et sous quel délai : cela coûte dix minutes, et l'improviser un dimanche de festival coûte la relation.

Le sous-traitant ne notifie **jamais la CNIL** : il alerte le responsable de traitement **sans délai injustifié**, et c'est celui-ci qui décide de notifier. Ses 72 heures courent **à partir du moment où l'hébergeur l'a prévenu** : tout retard pris ici est pris sur son délai, d'où un engagement chiffré.

## Ce qui compte comme atteinte

Toute atteinte à la **confidentialité**, à l'**intégrité** ou à la **disponibilité** des données, accidentelle ou non, se notifie.

| Cas | Ce qu'il faut savoir avant d'appeler |
| --- | --- |
| Dump égaré : sauvegarde en clair, envoyée par un canal non maîtrisé, oubliée sur une machine cédée | Ce qu'il contenait ; un dump est **complet** : noms, dates de naissance de mineurs, adresses, jetons d'espace ([`exploitation.md`](exploitation.md)) |
| Accès non autorisé à l'administration | Depuis quand, ce qui a été consulté ou modifié, et si le mot de passe a servi ailleurs |
| Fuite de jetons d'espace, d'abonnement au calendrier ou d'affichage mural | Les jetons voyagent **dans le chemin de l'URL** : des journaux de reverse proxy partagés, indexés ou transmis sont une atteinte ([ce qui reste à la charge du reverse proxy](securite.md#ce-qui-reste-à-la-charge-du-reverse-proxy)). Un jeton d'abonnement fuité est **exploitable sans second facteur** et apparaît dans ces journaux à chaque synchronisation d'un agenda, bien plus souvent que l'autre |
| Base ou sauvegarde perdue sans copie | Atteinte à la **disponibilité**, à notifier même sans accès d'un tiers |
| Planning individuel envoyé à la mauvaise adresse | Atteinte à sa mesure, et le cas le plus fréquent |

N'en sont **pas** : une panne sans perte de données (incident d'exploitation, « Savoir que ça tourne » d'[`exploitation.md`](exploitation.md)) et un animateur qui voit le planning d'un collègue par une fonction prévue pour cela ([consultation des postes d'un collègue](securite-limites-de-debit.md#consultation-des-postes-dun-collègue)).

## Le délai qu'on s'engage à tenir

| Étape | Engagement |
| --- | --- |
| Alerter le contact client | **Dans les 24 heures** suivant la prise de connaissance, même sans diagnostic complet : le premier appel dit ce qu'on sait, pas ce qu'on a compris |
| Premier écrit qualifiant les faits | Dans les 48 heures |
| Compte rendu final | Une fois l'investigation close, sans échéance préalable |

L'art. 33.4 autorise une information **par phases** : attendre d'avoir tout compris est la seule faute vraiment coûteuse.

## Qui on appelle

Une personne nommée et un suppléant, jamais une adresse générique (un `contact@` n'est lu par personne un dimanche), nommés dans la [convention de sous-traitance](rgpd.md#signer-la-convention-de-sous-traitance) et reportés au [registre](rgpd.md#remplir-une-entrée-du-registre) avec un numéro de téléphone : l'incident peut être précisément celui qui empêche l'e-mail d'arriver.

## Ce que contient l'alerte

L'art. 33.3 fixe le contenu, que le responsable reprendra tel quel pour la CNIL :

- la nature de l'atteinte, et les **catégories et le nombre approximatif** de personnes et d'enregistrements concernés (l'effectif des éditions touchées, lisible dans l'application) ;
- les conséquences probables ;
- les mesures prises ou proposées, y compris pour en atténuer les effets ;
- le point de contact côté hébergeur.

## Le journal des atteintes

L'art. 33.5 impose de **documenter toute atteinte, y compris celle qu'on ne notifie pas**. Ce journal vit avec le registre et le [journal des purges](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations) :

| Colonne | Contenu |
| --- | --- |
| Découverte | Date et heure de la **prise de connaissance**, pas de la survenue : c'est elle qui déclenche les délais |
| Faits | Ce qui s'est passé, et par quel canal on l'a appris (sonde, suivi d'erreurs, signalement d'un animateur) |
| Périmètre | Éditions et catégories de données touchées, volume approximatif |
| Qualification | Atteinte ou non, **et pourquoi**, y compris quand la réponse est non |
| Notification | Qui a été prévenu, quand, par quel moyen |
| Suites | Mesures correctives, et ce qu'elles changent aux mesures de sécurité déclarées au registre |

## Ce qui manque pour tenir cet engagement

Un délai de 24 heures suppose de **savoir** qu'il s'est passé quelque chose. Sans `SENTRY_DSN` renseigné ni sonde externe, une instance peut être tombée, ou pire, sans que personne ne l'apprenne avant le lundi (« Savoir que ça tourne », [`exploitation.md`](exploitation.md)).
