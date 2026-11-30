# 0141 — Des sauvegardes chiffrées en flux, par une clé dédiée, lisibles hors de l'application

- **Statut** : accepté, implémenté
- **Date** : décembre 2026
- **Portée** : `service/backup/`, `scripts/restaurer.sh`
- **Prolonge** : [0015](0015-sauvegarde-par-pg-dump-restauration-hors-application.md)

## Contexte

Le `pg_dump` de nuit porte les noms, les dates de naissance de mineurs et les
adresses de toute l'instance, et il restait écrit en clair dans `BACKUP_DIR` :
le chiffrement au repos était laissé à l'hébergeur. La restauration est hors de
l'application (décision 0015) : tout format choisi doit pouvoir se relire sans
elle, le jour où elle ne démarre plus.

## Décision

- **Une clé dédiée, `BACKUP_ENCRYPTION_KEY`** (32 octets en base64), distincte
  de `INSTANCE_SECRET_KEY`. Les deux n'ont pas la même vie : celle de l'instance
  se change avec les secrets qu'elle protège, celle des sauvegardes doit rester
  lisible aussi longtemps qu'une copie qu'elle protège est gardée, et la
  confier à qui restaure n'ouvre pas les secrets de l'instance. Absente, rien
  ne change (dumps en clair, un avertissement au démarrage) ; mal formée, le
  démarrage est refusé, jamais ignorée en silence.
- **Un format maison, avec le JDK seul** : AES-256-GCM par blocs de 64 Kio, en
  flux, en-tête versionné de 16 octets (`PLBK`, version, taille de bloc, 7
  octets aléatoires). Le nonce d'un bloc porte son rang et un octet « dernier
  bloc », les données authentifiées sont l'en-tête : un fichier tronqué,
  réordonné ou prolongé est refusé, une clé fausse aussi, et la mémoire reste
  bornée par un bloc (hôte de 2 Go). Le format est décrit octet par octet dans
  la page de sauvegarde, avec un déchiffreur de quinze lignes en Python.
- **Jamais de copie en clair sur le disque** : avec la clé, `pg_dump` écrit sur
  sa sortie standard, chiffrée à la volée vers le fichier `.part`, puis déplacée
  sous son nom `.dump.enc` ; un échec supprime le fichier partiel. Sans la clé,
  le chemin d'avant (`--file`) est conservé tel quel.
- **Le déchiffrement est fait par le script de restauration, depuis l'image
  applicative** (`BackupCipher` en ligne de commande, le JDK seul, le point
  d'entrée de l'image remplacé comme pour lire le volume), avant tout arrêt de
  l'application : une clé fausse ou un fichier altéré s'arrête là, sans
  restauration à moitié faite. Une ancienne clé se donne pour une seule
  commande. Le dump de précaution du script est chiffré avec la même clé.
- La rotation compte les deux suffixes ; un fichier déposé à la main sous un
  autre nom n'est jamais touché. Un changement de clé ne rechiffre rien.
- La copie manuelle (« Sauvegarder maintenant ») suit la même règle : avec la clé
  elle s'écrit `planning-manuel.dump.enc`, sans clé `planning-manuel.dump`, et
  une nouvelle copie remplace la précédente quel que soit son suffixe, pour ne
  laisser aucune copie en clair à côté d'une copie chiffrée.

## Alternatives écartées

- **`age`** (ou GPG) : un format standard, mais un outil de plus dans l'image
  et chez l'exploitant, pour une chaîne que le JDK fait déjà.
- **`openssl enc`** : lisible partout, mais sans chiffrement authentifié (CBC
  ou CTR) ; ajouter un code d'authentification à part aurait fait de la
  restauration une recette en plusieurs commandes.
- **Réutiliser `INSTANCE_SECRET_KEY`** : une seule clé à garder, mais une perte
  ou une rotation de celle de l'instance rendrait les sauvegardes illisibles
  sans que rien le dise.

## Conséquences

Une clé perdue rend les sauvegardes chiffrées inutilisables, sans recours : la
documentation le dit en tête de la page et dans l'inventaire des variables. Le
chiffrement ne remplace pas la copie hors machine. Le fichier produit par
`pg_dump` sur sa sortie standard n'a pas d'index de données (il ne peut pas
revenir en arrière dans un tube) : `pg_restore` le lit en séquence, ce que fait
le script, mais la restauration en parallèle (`-j`) n'est pas possible.
