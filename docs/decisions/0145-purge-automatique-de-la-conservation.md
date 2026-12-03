# 0145 — La conservation s'applique d'elle-même, sur demande de l'opérateur, et rien sans préavis

- **Statut** : accepté, implémenté
- **Date** : décembre 2026
- **Portée** : éditions, comptes, tâche de nuit, journal de conservation, carte « Prêt pour l'événement »
- **Remplace** : [0016](0016-purge-manuelle-avant-automatisation.md) (la purge manuelle d'abord, l'automatisation quand plusieurs instances tournent)
- **Prolonge** : [0001](0001-cloisonnement-par-edition.md) (tout est partitionné par édition), [0072](0072-une-seule-edition-active.md) (l'édition active)

## Contexte

[0016](0016-purge-manuelle-avant-automatisation.md) avait posé la condition de
l'automatisation : une tâche planifiée, un journal de ce qui est purgé, un test
qui prouve que la suppression d'une édition n'oublie aucune table. Il avait
aussi écrit pourquoi attendre : une suppression automatique est irréversible,
et le premier bug ne se rattrape pas.

Ce qui a changé n'est pas le nombre d'instances mais l'engagement : la durée de
conservation annoncée dans la politique de confidentialité n'est tenue par
personne tant qu'un humain n'exécute pas la procédure, et les comptes des
organisateurs (adresse, nom) n'étaient dans aucune politique du tout.

## Décision

**Deux durées, vides par défaut, et vide veut dire que rien n'est supprimé.**
`EDITION_RETENTION` (une édition entière, depuis son dernier créneau) et
`ACCOUNT_RETENTION` (un compte désactivé, depuis sa désactivation), en jours
ISO 8601, de `P30D` à `P3650D`, démarrage refusé hors de ces bornes.
`LEGAL_CONSERVATION` (aujourd'hui la clé `conservation` de `LEGAL_MENTIONS`)
reste du texte libre : c'est ce que la politique affiche, ce ne sont pas les
durées que la machine lit. Une montée de version n'efface donc jamais une
édition par surprise, et la carte « Prêt pour l'événement » dit que les durées
ne sont pas renseignées.

**La purge supprime l'édition entière, par le chemin du bouton *Supprimer*.**
`EditionService.delete` : tout ce que ce chemin nettoie déjà (droits retirés,
portée des clés d'API, copies avant vidage, liens) part avec, et ses refus sont
respectés (un calcul en cours, la dernière édition) — l'édition est laissée au
passage suivant, jamais forcée. L'échéance se lit sur le dernier créneau, car
les dates d'une édition sont dérivées, jamais stockées : une édition sans
créneau n'a pas de date, elle n'est jamais purgée, seulement signalée.
**L'édition active n'est jamais purgée**, quelles que soient ses dates, ni une édition encore en préparation (la copie de l'an dernier, jamais activée) : seulement signalée, comme une édition sans créneau.

**Jamais sans préavis.** Trente jours avant l'échéance, la carte annonce
l'édition et le jour de sa purge, et un courriel part une fois aux
administrateurs (une notification de `service/notification/`, le nom de
l'édition, aucune personne). L'envoi se réserve en base avant d'écrire, comme
tous les envois planifiés, jamais lu puis écrit ; un envoi en échec rend la
réservation, pour que les trente jours ne courent qu'une fois l'avis parti.
Sans adresse d'administration, la carte est le seul avis et la réservation reste. La purge tombe au plus tard
des deux : l'échéance, ou trente jours après le premier avis. Une durée posée
d'un coup sur d'anciennes éditions les annonce donc d'abord ; aucune n'est
supprimée le soir où l'on règle la variable.

**Les comptes se pseudonymisent, ne se suppriment pas.** Un compte désactivé,
après `ACCOUNT_RETENTION`, subit ce que la procédure manuelle décrivait :
adresse en `efface-<id>@invalide`, nom vidé, hachage et date du mot de passe à
`NULL`, liens, défis et second facteur supprimés (et le sujet du fournisseur de connexion, qui
désigne la personne aussi sûrement que l'adresse). La ligne, ses droits datés
et les références du journal restent, pour que « qui avait accès ? » garde un
sens. Un compte actif n'est jamais touché.

**Le journal de conservation est une table de l'instance.** `journal_conservation` :
une nature, une date, un nombre d'objets (au total et table par table, en JSON),
l'identifiant de l'objet, et le compte qui a agi quand c'est une personne.
Jamais un nom ni une adresse. Sans `edition_id` ni clé vers `edition`, pour que
la ligne qui dit « l'édition E3 a été purgée » survive à E3 ; hors de l'export
SQL, hors de toute purge (elle ne contient aucune donnée personnelle). La colonne
de nature n'a pas de CHECK : les demandes d'accès et d'effacement d'une personne
y écriront leurs propres natures sans migration. L'administrateur la lit en
lecture seule dans Paramètres, onglet Instance, à côté de la carte de
disponibilité, sans écran ni entrée de menu de plus.

**Une seule tâche, celle de nuit.** La conservation s'accroche au réveil horaire
des envois automatiques, qui purge déjà l'historique pour toute l'instance. Un
cinquième `@Scheduled` n'apporterait rien : le passage est idempotent par
construction (l'avis se réserve, une édition purgée n'est plus là), il sert
l'instance et non l'édition active, et chaque moitié est au mieux et isolée —
un échec se journalise, le passage suivant recommence, les envois continuent.
Sur une instance de démonstration, les deux variables sont forcées vides.

**L'inventaire de ce que porte une édition est établi une fois, par le schéma.**
Un test lit le catalogue de la base : toute table qui porte `edition_id` doit
partir en cascade depuis `edition` (directement ou par la ligne parente), être
supprimée par le service juste après (la portée des clés d'API) ou survivre à
dessein avec sa raison écrite (la mesure du réalisé, sans aucune personne ; les
droits retirés des comptes, datés). Une table neuve qui n'est rien de cela fait
échouer le test, nommée. Il s'accorde avec la liste des tables partitionnées de
l'analyse du SQL, et supprime pour de bon une édition issue d'un scénario livré
pour chercher une ligne restée derrière. Le futur inventaire par personne se
branche au même endroit.

## Ce que ça coûte, et ce qui reste

- **La purge ne prend pas de dump.** [0016](0016-purge-manuelle-avant-automatisation.md)
  exigeait que la suppression automatique ne se fasse pas sans sauvegarde
  préalable ; l'application n'écrit pas sur disque hors de la sauvegarde de
  nuit, dont la rotation fait sortir l'état d'avant en quelques jours. Le
  préavis de trente jours est la réponse : il laisse à l'opérateur le temps de
  sortir un dump de la rotation et de télécharger l'archive de fin
  d'événement, et le courriel le lui dit. Une instance qui ne veut pas de ce
  risque laisse la variable vide et garde la procédure manuelle.
- Les livraisons de webhooks et l'historique gardent leurs échéances propres ;
  `mesure_edition` survit à l'édition, c'est son objet.
- L'effacement demandé par une personne sur une édition encore active reste
  un geste à part, qui s'écrira dans le même journal.
