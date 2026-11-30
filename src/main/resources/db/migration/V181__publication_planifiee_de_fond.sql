-- Un envoi de fond (la publication d'une instance qui limite la cadence des mails) est une
-- ligne de cette table, mais pas un envoi planifié : elle naît « en cours », ne remplace pas
-- l'envoi en attente et ne se lit jamais comme « Prévenir plus tard ».
ALTER TABLE publication_planifiee ADD COLUMN fond BOOLEAN NOT NULL DEFAULT FALSE;
