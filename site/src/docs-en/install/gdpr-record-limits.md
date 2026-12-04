---
twin: installer/rgpd-limites-a-consigner
---

# Record in the register what the instance keeps

> **In short**
>
> - You record in the register what the instance keeps, as it is, without claiming more.
> - You need your instance's GDPR register, to complete with the known limits.
> - To remember: the purge has four limits; the active edition is never purged, nor is an edition in preparation or without a timeslot, and the purge takes no dump before deleting.

Your register must describe the measures as they are, without claiming they are complete. The known limits are recorded first, then the broader processings (remote solve, compliance report, emergency contacts).

## The automatic purge

The announced retention period is enforced by the application as soon as you set `EDITION_RETENTION`: every night it deletes whole the editions whose last timeslot is older than that period, through the path of the *Delete* button of the *Editions* screen ([decision 0145](repo:docs/decisions/0145-purge-automatique-de-la-conservation.md), which replaces [0016](repo:docs/decisions/0016-purge-manuelle-avant-automatisation.md)). **Variable absent, nothing is purged**: an upgrade never deletes an edition by surprise, and the *Ready for the event* card says so. Record the measure as it is: "automatic purge at `EDITION_RETENTION`, thirty days' notice, recorded in the [retention journal](conservation-des-donnees.md#le-journal-de-conservation)", or, variable absent, "manual purge, on a fixed date, recorded in the [purge log](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations)".

Four limits remain to record: the active edition is never purged, whatever its dates; an edition still in preparation is not either (last year's copy, never activated); an edition with no timeslot has no date and is not either; the purge **takes no dump** before deleting (the thirty days' notice is there to archive, see [Purge and keep data](conservation-des-donnees.md)). A person who asks to be erased does not go through the purge: the *A person's request* screen handles it, whatever the edition's phase.

## Access tokens in the proxy logs

Access tokens travel in the URL path and land as they are in the reverse proxy's access logs, which must be purged or written without those paths (see [what remains the reverse proxy's responsibility](securite.md#ce-qui-reste-à-la-charge-du-reverse-proxy)).

## The calendar subscription

This is the most exposed point after the retention of editions: a permanent address that, on its own, serves the published schedule of a named person (their shifts, their stands, their teammates) to whoever holds it, with no second factor. **It is knowingly handed to a third party**: the provider of the staff member's calendar application (Google, Apple, Microsoft, a CalDAV server...), which fetches it several times a day and keeps the content under its own rules. That recipient is **not** a processor of the host: the person chooses it for their own purposes, so the subscription must remain an explicit gesture of theirs, never an automatic send.

- **What bounds it**: the token is distinct from the one of the space and opens **one document, read-only**; it has 122 bits of randomness; the person **revokes it themselves** from their space; it disappears with their record or edition; the content is only the **published** plan, nothing the person has not already received.
- **What does not bound it**: nothing expires, nothing counts accesses, nothing tells the owner from a third party who got hold of the address. A leaked address stays usable **until somebody replaces it**, and only the person concerned can notice. The space's replace button is therefore a security measure: record it as such and invite staff members to use it.

## The wall display

The screen shows names to anyone walking past: who holds which stand, now and next, for the current day.

- **What bounds it**: by default the **first name and the initial of the surname** (the full name is a choice of the organisation, link by link); no phone, address, age or reason for absence; the current day only, and the link's locations if it is restricted. The token opens only that reading, is **hashed** in the database, **revocable** from Settings, tied to an edition and purged with it. It travels neither in the SQL export nor in the end-of-event archive; audience measurement is not loaded on the screen and error tracking receives it masked.
- **What does not bound it**: the screen itself. An address photographed on the TV or read in an access log shows the same thing elsewhere until revoked; the date of last access in the list of links lets you notice it. If the screen is visible to the public, the instance's privacy policy must say so.

## The phone number

Optional, entered on the record or imported from a column of the staff file, it exists to call a replacement on the day. It is shown to the administrator and the organiser only, on the record, a seat's panel, the Today screen and the lines to call in Share; the read-only account and the reader key receive it empty in every response (the sweep of the reader right refuses a known number in each of them). **Nowhere else**: not on the wall display, in an individual PDF schedule, an ICS feed or a reference-data CSV, nor over MCP (the MCP confidentiality test refuses any view that carries it), **with one exception**: the *control sheet* ([decision 0144](repo:docs/decisions/0144-la-feuille-de-regie-seul-document-qui-imprime-un-telephone.md)), a one-day PDF that the administrator and the organiser print the evening before, to call a replacement if the site's network goes down. It is neither in the end-of-event archive nor in a bulk export, refused to the read-only account and to the stand lead, served uncached, and every download is written to the action journal. Each page carries "Personal data — destroy after the event" with the time of printing: the paper escapes any retention by the application, **keeping and destroying it falls to whoever printed it** — record it in the register and tell the organisers. It travels with the record wherever the record travels whole: SQL export, backups and the edition's YAML scenario, to be handled with the care of a dump. The e-mail address follows the same rule for the read-only account and the reader key, on the record as among the recipients of a publication; so does the date of birth: instead, they read whether the person is a minor on the event's first day (nothing while the edition has no timeslot), and the record's legal regime without the age.

## Backups, the SQL export and the end-of-event archive

- **Backups**: a full dump, minors and tokens included, exists permanently on the volume. The register must say so, and the entry is honest only if the encrypted off-site copy announced in the baseline really exists.
- **SQL export**: narrower (it leaves out space accesses and sessions, the journal and the clock), but it carries the declarations, the confirmations and the publication recipients, address included. The same care applies.
- **End-of-event archive** (Files, Archive tab): a single ZIP gathers the global schedule, the Fairness and Hours CSVs, the six reference datasets (staff included, with dates of birth and addresses), the edition's YAML scenario, the publication review and the individual schedules, minors included. Once downloaded it **escapes every retention of the application** (neither `JOURNAL_RETENTION` nor the [edition purge](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations)): keeping and deleting it falls to whoever holds it. It covers **the edition only** of the tab (never the SQL dump, which carries every edition), contains **no token** (neither the space's, nor a QR code, nor the subscription's; a test checks it), and its `LISEZMOI.txt` manifest recalls its content, the controller and the retention period declared (keys `responsable-traitement` and `conservation` of `LEGAL_MENTIONS`).

## Carpool requests

A request lives in `declaration_coequipier`: the ids of the teammates named and the status (pending or validated). When the organisation rejects it, or cancels the validated group arrival, it **deletes** it: only the action-log line remains, which keeps the id alone. The foreign key on the requester means that deleting their record deletes their requests.

**The 3.x archive.** 3.x kept a rejected or cancelled request in the database, with a **free-text reason written by the administrator for the staff member**. 4.0 had moved it, reason included, into `declaration_coequipier_avant_4_0`: a text about a person, typed by another, that the application no longer read, showed or exported. **5.0 drops the table** (migration `V171`): that text now exists only in the backups taken before the upgrade, until they rotate out ([purge and retain](conservation-des-donnees.md#larchive-du-covoiturage-3x)). Remove it from the record once those backups have expired.

## Availability declarations

A processed declaration, applied or refused, outlives its decision, so that the organisation can say *why* a record claims what it claims and the staff member rereads the answer in their space. It has **no purge of its own**: it disappears with its edition (cascade on `edition_id`), at the [edition purge](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations). Record **the edition's lifetime, no longer**.

The table carries no new data (dates, game-category ids, a free word: the categories of the record) and allows one pending proposal per person. The free word remains the sensitive point: it is the only field where somebody can write a health or family reason nobody asked for. It goes as is into the nightly dump **and into the file an administrator downloads from Settings**: same data, same purpose, but a second route that leaves the machine by hand. Record it **as a free-text datum**, handled with the instruction of the page [Back up and restore](sauvegarde-et-restauration.md): nothing there is requested, required or used beyond the decision it informs.

## Nightly automatic sends

The day-before reminder, the confirmation reminder and the availability-collection reminder leave from a scheduled task, with no human review, to the addresses of staff members, minors included. Three bounds are recorded as they stand:

- nothing leaves except from the **active edition**, explicitly designated by an administrator (every edition is born inactive, and its space, ICS feed and wall display are closed);
- the reminder says only what has **already been published**;
- the `notification_planifiee` log stores **neither name nor address**, only a staff id, joined at read time: a deleted record leaves an alert naming nobody. With no purge of its own, it disappears with its edition, at the edition purge.

## Absences, planning sends and the outcome of e-mails

- **Reported absence** (`signalement_absence`): a person will not be there on a given day or seat. **No free text**: the optional reason is a closed list (personal reason, transport, other), so that no health or family reason is written there. The e-mail to the organisation names the person, the day, the seat and the reason; the one answering the staff member carries only the day and the seat, to their own address. For "I will arrive late" the same report carries a duration chosen from a closed list (15, 30, 60 or 120 minutes): a declaration, never a real arrival time; the e-mail to the organisation names the person, the day, the seat and the duration, and the answer to the staff member is that of a filed absence. The row follows the record, the timeslot and the stand (cascade) and disappears with the edition.
- **Reported shortfall** (`signalement_manque`): a stand lead says someone is missing on a shift under way of their stand. The row holds only the stand and the shift, **no person, no text, no reason**, and does not say who is concerned: the organisation sees who holds the seats on the Today screen. No e-mail; the history keeps the action and the stand id. The row follows the stand (cascade) and disappears with the edition.
- **Seat note** (`note_siege`): a free line of 280 characters laid by the organisation on a seat of the plan, to pass on a piece of information ("she has the storeroom key"). **Free text, so a person may be named in it**: the screen warns that the whole organisation reads it. It leaves in no e-mail, espace, PDF, calendar, wall display or webhook, and the history keeps only the field name, never the text. It follows the seat's natural key (stand, day, hours), with no key to the stand: a vanished seat leaves it "orphaned", visible and deletable. It is in the SQL backup, absent from an edition duplication and from the scenario file, and disappears with the edition.
- **State of each planning send** (`envoi_planning`): per publication and per resend, one row per person (sent, failed, no address, deferred). **Dates and states only**: no content (already in `publication_destinataire`), no address, no error message from the mail server (it readily quotes the refused address), replaced by a short cause.
- **Outcome of each e-mail to a staff member** (`envoi_mail`: access code, invitation to declare, reminders, swaps, carpool, absences): **a staff id, the template name, "sent" or "failed", a short failure category, a date**, with no address, content or mail-server reply. This is **not read tracking**: no pixel, no tracked link, "sent" means handed to the relay. Any edit of the record lifts the ban on retrying a refused address: no fingerprint of the address is stored. The row has **the purge of the action history** (`JOURNAL_RETENTION`, every night) and cascades with its edition.

## The stand lead

The `RESPONSABLE_STAND` right adds a category of recipients of the published schedule, internal to the organisation and designated by the organiser; its **minimisation** is what makes it tenable.

- By default it reads **the hours and the open seats** of its stands, **with no name**. An administrator can add the **first and last name** of the staff scheduled (edition default, overridable stand by stand in both directions, with an optional opening date before which only the hours show). **Never** an address, phone, date of birth, age or minor status.
- The scope is bounded three times: the stands of its right, the **active edition** only, the **published** plan. That plan is the **whole publication** in force: a deferred or partial publication cannot be split by stand, so the stand lead sees what the team received. A name is never returned for a stand outside their right, even that of a person who also works there elsewhere.
- The settings (`reglage_noms_responsable`, `reglage_noms_stand`) carry no personal data and return to the safe default (hours only) when the edition is emptied and in a duplicated edition. A right's scope (`habilitation_stand`) follows `habilitation`, outside the edition and the SQL export; emptying or deleting the edition removes its stand leads' rights.

## Organiser accounts

The `compte` and `habilitation` tables keep an **e-mail address**, an optional name, the dates of creation, last sign-in and deactivation, the rights (role, edition, expiry) and, for each deactivation or removal, the **account id** of its author. A **local** account also keeps a **bcrypt hash** (never the password) and its date of choice; invitation or reset links (`compte_jeton`, 72 h or 1 h, one per account, deleted on use) and sign-in challenges (`compte_defi`, ten minutes, with the hash of the code received) are stored only hashed, and expired rows go at the next write. The link and code mails go through the instance's SMTP relay (a processor already declared). These are the data of the **people who administer the instance**, not of staff members.

- **Erasure**: the application deletes no account, an account is deactivated and a right is withdrawn, so that the log keeps its meaning. A row is **pseudonymised**, never deleted: the address becomes `efface-<id>@invalide`, the name is emptied, `mot_de_passe_hash`, `mot_de_passe_le` and the sign-in provider's subject become `NULL`, and the account's `compte_jeton`, `compte_defi`, `compte_totp` and `compte_totp_secours` rows are deleted. The row, its dated rights and the log references remain, naming nobody. The night task does it by itself when the period below expires; on a person's request, or variable absent, the operator does it with a SQL operation that writes the same thing.
- **Retention**: an active account is kept while it is used; a **deactivated** one is kept `ACCOUNT_RETENTION` after its deactivation (**two years**, `P730D`, is the recommended value: long enough to answer "who had access?" for a season), then pseudonymised. Variable absent, nothing is pseudonymised. Each pass is a line of the [retention journal](conservation-des-donnees.md#le-journal-de-conservation), with no address.
- Instance tables, outside the edition, **absent from the SQL export**: a restore does not carry accounts (restoring elsewhere would open the instance to strangers). The action history designates them by **account id**, never by address or name.

## The logs: sign-ins and actions

- **Admin sign-in log** (`journal_connexion`): for each attempt on the form (successful, failed, or the lockout it triggers), **the timestamp and the client's IP address**, nothing else (neither the password nor the identifier typed). An instance table, outside the edition, under **the purge of the action history** (`JOURNAL_RETENTION`), absent from the SQL export.
- **Action history** (`journal_action`): who did what. It stores **no name, address or date of birth** (a staff id at most, identity joined at read time) and **no field value**: an edit leaves the *names* of the fields that moved ("name, email"), never what they became. It has **a purge of its own**, `JOURNAL_RETENTION`, ninety days by default, every night, and cascades with its edition.
- **Data outputs** are traced in it, which answers, throughout the retention, "who took out the staff list, minors included, and when?": each admin export (PDF, archives, named CSVs, reference data, YAML scenario, database dump, refusals included) and each download of their schedule (PDF or ICS) by a staff member from their space leaves a line: the action, the date, the author, the HTTP code and, for a space download, the staff id; for archives, the names of the datasets or parts carried; never the content. The lines also travel in the nightly backups (`BACKUP_RETENTION`) and in any exported dump, which keep them at their own pace.
- **The CSV export of the journal** (*History*, administrator only) is a data output that escapes the purge: the edition's action history and the login journal can be taken out by period, with no value, no name, no token, login addresses truncated (last octet of an IPv4, last 80 bits of an IPv6). The export is itself a line of the history (the period, never the content). How long the file is kept, by whoever keeps it, is to be recorded in the register: the application no longer bounds it.
- **The author**: on the admin side it is "Administration" (the application has one account, it cannot say which of the people sharing it downloaded). A staff member is **author** only if the call proved it (session opened by the e-mail code); a code request, a wrong code or a write without session is recorded as `ANONYME`, the staff member remaining the **target**. A space download **refused before any proof of identity** (unknown link, code never entered) writes **nothing**: holding the link proves nothing, and a read anyone can repeat must not fill the table.
- Outside the trace, with their reason in `CatalogueActions`, are the sample files and **the calendar subscription** (the calendar rereads it by itself every few hours: noise, not a trace).

## The staff CSV import

The spreadsheet carries names, dates of birth (so the information that designates **minors**) and often e-mail addresses. The application receives the file in the request body, reads it in memory and **never writes it to disk** (`service/backup/` remains the only place it writes) nor keeps it between the preview and the write. It cannot guarantee the **source file**, which stays on the organiser's computer, in their mailbox and their backups: record that copy, with the instruction to delete it after import.

## What the browser keeps

The organiser's browser is one more place of storage, outside the database and the backups.

- **Notification log**: 200 entries in the profile's `localStorage`, separated by edition, readable from the home alert feed and **erased by the *Sign out* button** (all editions, and in the other open tabs, which are told of the sign-out). The message shown on screen still names the person; what the log keeps of it **names a staff member by id alone**, title as well as message, never by name, first name or date of birth (the absence marked and the seat filled on the Today screen, the entry warnings); the sentence saying a person is a **minor** (which, by naming the day of their 18th birthday, would let their date of birth be recomputed) is **shown without being logged**. Limit: a session that expires without a sign-out leaves the log in place until the next sign-out or the feed's button.
- **Last-visit marker**: the instant the Swaps screen was last opened, one date per edition, with no personal data.
- **Return address after an expired session**: the sign-in page receives the address left in its own (`/login?retour=…`), to bring you back there after signing in again. It is written to no storage, but stays in the browser history like any address, with any search by name (`q=`). The session's remaining time is read from the server and not kept.
- **Space notifications (experimental)**: on the phone of a staff member who turned them on, the browser keeps their **subscription** (the address of its push service and two keys, outside the database) and the **permission** given to the site, and the application registers a **service worker** there (`/sw.js`, no cache, no offline mode). Turning notifications off in the space removes the subscription from the browser and the server; the permission is withdrawn in the browser's settings. On the server side, the device address is encrypted and leaves with the fiche ([what disappears by itself](conservation-des-donnees.md#ce-qui-sefface-tout-seul)).
- **Form drafts**: the staff record, the stand record, the guided creation of a stand, the consigne and the manual adjustment save, one second after the last keystroke, what is not yet saved; bulk edits, weather settings, a series of timeslots and locks keep none. The draft of a **staff record** (identity, date of birth, address) and that of a **manual adjustment** (the staff members it names, its free-text reason) are written only to **`sessionStorage`**, which dies with the tab; those of the stand, its guided creation and the consigne, with no personal data, go to `localStorage`. "Reload", after another session saved the same record, keeps the draft for the next opening. Each draft is separated by edition and by record (one at most), **erased** on save, on "Ignore", on confirmed abandonment and on the *Sign out* button (all drafts, all editions), and purged **after 24 h** when the interface opens. Sign-out is **announced to the other tabs** (broadcast channel, or failing that a storage event on a key with no data) so that they erase their staff-record and adjustment drafts. No draft is sent to the server, logged, exported or exposed over MCP. Limits: a tab left open, expired session included, keeps the record until the next sign-out or 24 h purge; a browser with neither broadcast mechanism purges only the tab that signs out.

## Copies before a wipe

Before each wipe (reset, scenario import, backup restore) the edition is copied into `sauvegarde_avant_vidage` ([decision 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)): **a YAML export** of the edition (name, first name, date of birth, address and phone of each staff member included), its schedule (seats and locks, by ids) in a last section ([decision 0112](repo:docs/decisions/0112-la-copie-avant-vidage-est-un-export-yaml-avec-son-plan.md)). It is personal data within the meaning of the GDPR, like the exported scenario, and is restored by the ordinary import.

- **Retention**: one copy per wipe (unless the state is identical to the previous one), **as long as the edition**. The only purge is the deletion of the edition (cascade on `edition_id`), so the edition purge of the [purge log](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations): record the edition's lifetime. An administrator can delete one (`DELETE /api/planning/sauvegardes-avant-vidage/{id}`, logged).
- **Access**: neither SQL export nor MCP; only an administrator lists, downloads, restores or deletes one, through the API. The downloaded file is a full export, kept like the database. Download, restore and deletion are logged; the plain list (dates and origins, no personal data) is not.
- **Limit**: deleting a person through the *A person's request* screen deletes the copies that carry them; a record deleted any other way stays in the copies taken before its deletion, and restoring one brings it back.

## Erasure requested by a staff member

The *A person's request* screen (*Administer*) answers a person who asks what the application holds of them (GDPR article 15) or to be erased (article 17). It is reserved for administrators, refused on a demo instance, open whatever the edition's phase — an erasure request is not refused on the grounds that the event is not over — and refused only while a computation holds one of the editions concerned ([decision 0146](repo:docs/decisions/0146-droits-d-une-personne-acces-et-effacement.md)).

1. **Find the person**: by address or by name, in every edition. A person has a record per edition, sometimes under two addresses or two spellings: the search proposes, you confirm the records the request covers.
2. **Read the preview**: for each record, the rows each outcome would touch, table by table, and what neither can touch.
3. **Record who asks**: the person or their legal representative (a minor's request may come from them), and how the identity was checked, two closed lists, never a name.
4. **Choose**: export, anonymise or delete. Neither anonymisation nor deletion is chosen for you.

| Outcome | What it does |
| --- | --- |
| Export | One readable PDF, every confirmed record together, every table that carries the person; no token, access code or fingerprint is printed in it |
| Anonymisation | The record stays, with its hours and the equity statistics, but nothing says who the person is any more: first and last name replaced by "Personne" and the identifier; address, phone, tokens, emergency contacts, sessions, devices and free text written by or about them emptied. **The date of birth is kept**: it decides the minor or adult regime of the schedule |
| Deletion | The record and everything that names it disappear, and the schedule stays coherent: seats emptied, locks lifted, the person taken out of the plan versions, the publication recipients and the teammate lists |

In both cases the copies before a wipe that contain the person are **deleted**: the preview lists them first. Three limits are to be recorded, and the preview says them: the nightly backups keep the person until they rotate (`BACKUP_RETENTION`); papers, archives and e-mails already downloaded or sent are out of reach; the organisation's free text (seat notes, day review comments, version labels) is not tied to a person and is neither searched nor changed.

Each export, anonymisation and deletion writes **one line per edition** to the [retention journal](conservation-des-donnees.md#le-journal-de-conservation): the nature, the date, the number of rows touched per table, the account that acted and the two answers of step 3, never a name or an address.

## Duplicating an edition

Duplicating copies the people, which is intended for the "heat plan" edition created mid-festival, which keeps its team. To prepare 2027 from 2026 it is the reverse: it would copy names, dates of birth and e-mails of people who have not re-registered and start a new retention period on data nothing justifies any more. Duplication therefore accepts `avecAnimateurs=false`: the structure carries over, the people stay, with their skills, unavailabilities, wishes and manual adjustments. Nothing forces you to choose this mode: it is a checkbox, not a safeguard.

## The remote solve sends a pseudonymised problem

When the instance solves on a rented machine ([Solve on another machine](calcul-sur-une-autre-machine.md)), the problem leaves the application for the duration of the solve. **Never sent**: name, first name, e-mail address, phone, tokens, free text. **Sent**: each staff member's skills, wishes and unavailable days, under an **id drawn at random at each solve**, and a **substitute** date of birth in the same age band (under 16, 16-17, adult), the real date only for someone who turns 16 or 18 during the event, the rule then changing its answer.

It remains personal data: the correspondence table, kept in the database for the duration of the solve, lets the availabilities be tied to a person. Record the machine's host as a **sub-processor**, the region chosen, and the fact that the machine keeps nothing on disk and is destroyed after use. A worker installed on the site itself changes nothing in the register.

## The compliance report names the people scheduled

The labour-inspection report (*Compliance* tab of Diagnostics) lists, by name, the hours, the applicable ceilings, the breaches of legal rules and the minor status of each person scheduled, with no date of birth, address or contact details. It is readable only by administrators and accounts holding an `RH` right on the edition; **each consultation and each export is written in the action log** (`CONFORMITE_CONSULTEE`, `EXPORT_CONFORMITE_PDF`, `EXPORT_CONFORMITE_CSV`), under the purge of that log. The downloaded PDF and CSV fall under the retention of the organisation that produces them; MCP never exposes them.

## Authorisations of under-16s: a state, never the document

For a staff member under 16 on the first day of the edition, the application records where two steps stand: the labour inspectorate's authorisation and the legal representative's written agreement. It keeps only the state (to request, requested, received, not applicable) and its date; **never the document**.

| Question | Answer |
| --- | --- |
| Where it lives | Table `animateur_autorisation`, apart from the record (same reason as the contacts: the record is read by the scenario, the exports and MCP) |
| Who reads | The organiser and the administrators, on the record; the `RH` right only reads the missing lines, in the compliance report; never the read-only account |
| Log | Each change (`AUTORISATION_MINEUR_MODIFIEE`): the record's id, never a value |
| Retention | The deleted record takes its authorisations with it (cascade), like the edition purge. An edition duplication, the test tooling's SQL export and the YAML scenario do not carry them |

## The emergency contact and the legal representative: a third party, a separate table

A staff member (or their legal representative) can enter the name and phone of the person to call in case of illness and, for a minor, of their legal representative. These are **data of a third party who asked for nothing**: the privacy policy announces it, with its purpose (people's safety during the event).

| Question | Answer |
| --- | --- |
| Where it lives | Table `animateur_contact`, apart from the record: the staff member is read by the scenario, the exports, MCP and colleagues' space, and none of these must carry a line of it |
| Who reads | Administrators and the edition's `RH` right; the organiser, in the active edition only, one person at a time, through the *Emergency contact* button of *Today* and of the fiche. Neither the read-only account nor the stand lead ever reads them; the staff member reads and edits their own in their space (*In an emergency*) |
| Never in | YAML scenario, export CSV and PDF, ICS, archive, e-mails, MCP, a colleague's space, stand lead, record list |
| Log | Each read and edit by the organisation (`CONTACTS_CONSULTES`, `CONTACT_URGENCE_CONSULTE`, `CONTACTS_MODIFIES`) and by the staff member (`CONTACTS_MODIFIES_PAR_ANIMATEUR`): ids, never a value. If writing the line fails, the read is served all the same and the failure is only recorded in the technical log |
| Minor without representative | Optional: a warning on entry (by id, absent from the browser's notification log) and a line in the compliance report |
| Retention | A deleted record takes its contacts with it (cascade), as does the edition's purge. An **edition duplication does not copy them**. A scenario import keeps the contacts of the records it keeps and removes those of the records it drops; a reset erases them all and its restore does not bring them back (absent from the saved scenario) |
| Backup | The nightly `pg_dump` contains them, never downloadable. The test tooling's SQL export does not carry them (`DELIBERATELY_NOT_DUMPED`) |
