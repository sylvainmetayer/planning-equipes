---
twin: installer/conservation-des-donnees
---

# Purge and retain data

You know what the application erases by itself, what it keeps until you delete it, and you set the purge that makes the period announced to staff members hold.

## What erases itself

The action history, the admin sign-in log and the outcome of e-mails to staff ([what is kept](courriels.md#4-lire-ce-qui-est-gardé-de-chaque-envoi)). `JOURNAL_RETENTION` (90 days by default, ISO 8601: `P30D`, `P1Y`) bounds the `journal_action`, `journal_connexion`, `envoi_mail` and `envoi_push` tables (the outcome of push notifications), which the night task purges. The devices subscribed to notifications are not purged by age: they leave with the person's fiche or with the edition, and are withdrawn in one gesture from the space. Outside the accepted bounds, one day minimum and ten years maximum, **the application refuses to start** rather than silently clamp the value, as with `BACKUP_RETENTION`: at `P0D`, every night would empty the whole history.

The *History* page reads it; nobody writes it by hand and nothing erases it at the click of a button. The *Export as CSV* button of the *History* page (administrator only, by period) **takes these lines out of the purge**: the file is not erased with them, and how long it is kept is up to you, to be recorded like the tables' period. Login addresses are truncated in it. Lengthening it is a choice to own: the table goes into every backup, and it is a processing recorded in the register ([what a host must keep](rgpd.md)).

## What the automatic purge deletes

The period of the `conservation` key of `LEGAL_MENTIONS` is shown in the privacy policy: two variables make it hold, **empty by default**, and empty means nothing is deleted (an upgrade never deletes an edition by surprise; the *Ready for the event* card of Settings, Instance tab, flags the periods not filled in). They are set in ISO 8601 days (`P1095D`, three years), from `P30D` to `P3650D`: outside these bounds, **the application refuses to start**. The night task of the automatic sends applies them, and never does on a demo instance.

| Variable | What it deletes | Recommended |
| --- | --- | --- |
| `EDITION_RETENTION` | a whole edition, once this period has elapsed since its **last timeslot** | three years, `P1095D` |
| `ACCOUNT_RETENTION` | the identity of a **deactivated** account (pseudonymised), once this period has elapsed since its deactivation | two years, `P730D` |

### Expired editions

The edition is deleted **through the path of the *Delete* button of the *Editions* screen**: staff, schedules, publications, copies before a wipe, access links and the scope of API keys go with it, and a test checks that the deletion forgets no table carrying its data. What survives is stated: the realised measure (`mesure_edition`, with no person in it, described below) and the rights of accounts that targeted the edition, withdrawn and dated. Four safeguards:

- **the active edition is never purged**, whatever its dates, nor one still in **preparation** (last year's copy, never activated: its dated timeslots are not an event's): only reported in the application log;
- **an edition with no timeslot has no date**: it is never purged, only reported in the application log;
- **never without notice**: thirty days ahead, the *Ready for the event* card announces the edition and the day of its purge, and an e-mail goes to the administrators (`MAIL_ADMIN`), with the edition's name and no person. The thirty days run only once the notice has gone out: a failed send is retried at the next pass. **With no `MAIL_ADMIN` address**, no e-mail can leave and the card is the only notice: fill it in before setting the period. A period set on old editions announces them first: the first purge falls thirty days after the first notice, never the same evening;
- **a refusal is respected**: an edition a computation still works on, or the last one left, is left for the next pass.

**The purge takes no dump before deleting.** The notice is there for that: during those thirty days, download the end-of-event archive and take a dump out of the rotation ([back up by hand](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main)), encrypted, off the machine. Lengthening `EDITION_RETENTION` before the deadline cancels the notice: a new message announces the new date.

### Deactivated accounts

The account's row is **pseudonymised**, never deleted, as [the limits to record](rgpd-limites-a-consigner.md#les-comptes-des-organisateurs) describe. An active account is never touched.

### The retention journal

Each operation of the task writes a line in `journal_conservation`: the **nature** (`EDITION_PURGEE`, `COMPTE_PSEUDONYMISE`, and for a person's requests `EXPORT_PERSONNE`, `ANONYMISATION_PERSONNE`, `SUPPRESSION_PERSONNE`), the date, the **number of objects** deleted (in total and per table) and the edition's identifier. **Never a name or an address.** The table belongs to the instance, with no `edition_id`: the line outlives the edition it describes, is not purged (it holds no personal data) and does not go into the SQL export. The administrator reads it in Settings, Instance tab, *Retention journal* card: it is what you carry over to the [register](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations).

## What stays until you delete it

As long as the variables are not set, **nothing in the code enforces the announced period**, and a written commitment that is not kept exposes more than no commitment: the purge is then done by hand, on a fixed date. What neither covers: erasure requested by a person (below), the 3.x archives, the copies before a wipe deleted separately. The reasoning is in [decision 0145](repo:docs/decisions/0145-purge-automatique-de-la-conservation.md), which replaces [0016](repo:docs/decisions/0016-purge-manuelle-avant-automatisation.md).

### The manual purge

Variables absent, once a year, after the event:

1. export a dump ([back up by hand](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main)) and archive it **encrypted**: it is the trace;
2. delete, from the *Editions* screen, the **editions** whose period has expired: the cascade on `edition_id` takes staff, schedules, snapshots and tokens with them;
3. check that the staff space of a deleted token answers `404`;
4. note the date and scope in the [purge log](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations).

### Erasure requested during an edition

A person who asks to be erased, or to know what the application holds of them, is handled on the *A person's request* screen (*Administer*, for administrators only), whatever the edition's phase: the choice between anonymising and deleting is yours, after a preview, and the copies before a wipe that carry them are deleted with them. The copies of another record are listed with `GET /api/planning/sauvegardes-avant-vidage` and deleted one by one with `DELETE /api/planning/sauvegardes-avant-vidage/{id}` (logged). The GDPR framing is in [the limits to record](rgpd-limites-a-consigner.md#les-copies-avant-vidage).

These copies are **never purged automatically** ([decision 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)): one per wipe, unless the state is identical to the previous one, kept until the edition is deleted, which the purge therefore covers. Each weighs a few hundred kilobytes to a megabyte; deleting those no longer needed is an administrator's act, through the same route.

### The 3.x carpool archive

The 4.0 migration had put the carpool requests rejected or cancelled in 3.x, free-text reason included, into `declaration_coequipier_avant_4_0` ([what it held](rgpd-limites-a-consigner.md#les-demandes-de-covoiturage)). **5.0 drops this table** on its first start (migration `V171`): nothing of it remains in the database, only in the backups taken before the upgrade, until they rotate out. Note the upgrade in the register as a purge.

### The 3.x publication-exclusion archive

The 4.0 migration had put into `exclusion_publication_avant_4_0` the people whose last publication send was a deferral: the identifier of the person, of the edition and of the published version, and the date, with no name or free text. Same regime: **5.0 drops this table** (migration `V171`), with the other 4.0 archives ([what 5.0 drops](passer-a-la-5-0.md)).

## The realised measure

No scheduled task computes it: the "Edition measures" screen does so on demand ([ADR 0092](repo:docs/decisions/0092-le-realise-se-calcule-a-la-demande.md)). The first read made once the last timeslot has ended, when something has been published, writes the measure into `mesure_edition` (kind `REALISE`): absences, replacements, empty seats and lost hours, by game category, with no person. The next edition reads it on its Versions screen and Needs tab, first computing that of every finished, published edition that has none; deleting an edition writes its own before erasing it.

The measure is **written once**: a correction made afterwards (an absence entered the next day) does not change it. It is not written, and the application log says so, while the frozen past is disabled (`PASSE_FIGE=false`). It **survives the deletion of the edition**, which is its purpose.

To **re-freeze** it after a correction that must count, there is no button: delete its rows, the next read rewrites them from the schedule as it stands.

```sql
DELETE FROM mesure_edition WHERE nature = 'REALISE' AND edition_id = '<id de l''édition>';
```

The id is read on the Editions screen. The deleted measure also disappears from the next edition's Versions screen until the read that rewrites it; an edition deleted in the meantime will never be re-frozen.
