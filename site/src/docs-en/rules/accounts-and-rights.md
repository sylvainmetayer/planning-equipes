---
twin: regles/comptes-et-droits
---
# Manage accounts and rights

> **In short**
>
> - You grant a right to an account in Settings, *Accounts* tab: organiser, reader, stand manager or human resources.
> - Each right opens a precise part of the application, for one edition or for all.
> - To do first: be an administrator, and know which edition the right must cover.

You give other people access to the application (a stand manager, a human resources person), control what they see, and find who did what.

## Who signs in and how

| Mode | For whom | How |
| --- | --- | --- |
| Named account | Organisers, readers, stand managers, human resources | Invitation by e-mail (single-use link); then a password, then a code received by e-mail |
| Sign-in through your identity provider | Teams that have an identity directory | The person signs in with their provider, which handles the second factor |
| The instance administrator's password | The first administrator, and troubleshooting | A shared password, with no second factor; behind an identity provider, it stays closed until the host reopens it |

Accounts are managed in Settings, *Accounts* tab. Staff members, for their part, have no account: their espace opens through their link ([The staff espace](espace-animateur.md)). A forgotten password, an expired invitation, a lost second factor: [Regain access to your account](mot-de-passe-oublie.md).

![Settings, Accounts tab: the list of accounts and their rights](/images/fr/docs/comptes.webp "The administration accounts and their rights")

### Choose an authenticator app

Any named account, whatever its rights, can replace the code received by e-mail with an authenticator app.

1. Open *My account* (an account holding only the RH right or a stand lead's reaches it through the *My account* link on its page).
2. Choose "Turn on the second factor" and scan the code with the app.
3. Enter the code it shows, then note your backup codes.

This gives access to nothing else. The detail (backup codes, recent sign-in) is in [Create the administration accounts](../installer/comptes-locaux.md#le-second-facteur-par-application).

## Give access to an organiser

The **organiser** right prepares, computes and publishes the schedule of the editions you name, and none of the instance settings (accounts, backups, hosting), which stay with the administrators. When you grant the right, choose *one* edition, or *All editions*: by default the form offers the one you are working in.

## Give access to a reader

The **reader** right gives the same view as an organiser, read-only: it consults the screens and reports of the edition, without changing anything or starting a solve. It covers *one* edition, the one you are working in when you grant the right: the form writes it under the chosen role ("Edition: …").

On screen, a reader sees no command they could not use:

- the commands that change, compute or download a spreadsheet are hidden, in the pages, the menus and the dialogues; a banner under the top bar says so;
- settings, rule levels and the competences grid are shown without being changeable;
- the staff members' personal access links stay hidden from them ("Not disclosed in read-only mode");
- *Files* reminds them that raw files stay with the organisers; the planning PDFs are downloaded from *Share › Documents*;
- if they also hold the HR right, the export of the compliance report stays open to them.

## Give access to a stand manager

The **stand manager** sees, read-only, the hours and the seats to fill of their stand: the **published** schedule, of the active edition only. They never see contact details or age.

1. Open Settings, *Accounts* tab.
2. Grant the stand manager right to the account, for an edition and for the stands they must see.
3. Read, under the chosen role, the edition the right applies to: it follows the one you are working in.
4. Set the names: a default setting of the edition and an exception per stand, each with an optional opening date. Until you decide, first and last names are not shown; empty seats stay nameless.

![The My stand screen of a stand manager](/images/fr/docs/responsable.webp "What a stand manager sees: their stand, their timeslots, their empty seats")

What they find in their "My stand" screen:

- the current day: the shift under way, the next one, the seats to fill; one tab per stand when they have several;
- a sheet to print: the day's (today by default), on one page and readable from two metres away, or the whole event's. It stays in French, whatever the language of the screen: it is made to be put up on a stand in France;
- the organisation's phone number and address (Settings, *Edition* tab), as links to tap to say someone is missing;
- on the shift under way, the "Report a missing person" button: one gesture, with no name or text to type, which changes nothing in the schedule. The report shows on the *Today* screen, in "Reported absences" and in its counters; you see who holds that stand's seats as usual, and you file it once read.

### Invite many stand managers at once

For twenty or thirty stands, paste the list instead of repeating the steps.

1. At the foot of the *Accounts* tab, open "Invite stand managers in bulk".
2. Paste one person per line: the address, a semicolon (or a tab, when you paste from a spreadsheet), then the stands of the current edition, by name, separated by commas.
3. Read the *Preview*: it says, line by line, the account to create, the right to grant and the invitation to send. Nothing is written or sent at this stage.
4. Click "Confirm and send".

Good to know:

- a line is refused, with its reason, if the address is invalid, the stand unknown, the address already appears above or the account is deactivated;
- an address that already has an account gets the right without the account being created again; if it is already a stand manager of the edition, its new stands are added to the ones it has, and a line whose stands are all already granted is flagged "nothing to do";
- the invitation goes out only if the account has not chosen its password yet;
- each account, right and invitation leaves its line in the history, as by hand; the demonstration instance refuses the bulk invitation.

### E-mails to the stand manager

They can receive two messages, which you switch on stand by stand in Settings, *Edition* tab, "Mails to stand leads" card. Nothing is sent until you do.

- **The summary of their stand**, the day before, at the time of the day-before reminder, and only when there is something the next day.
- **An alert** when a publication changes a seat of their stand: one per publication; nothing when a seat is freed then taken again in the same publication.

Names appear only if the names setting above allows them at that moment, never for an empty seat. Only the active edition sends. A send that fails leaves an alert message on the home screen, without stopping the others.

## Give access to a human resources person

The **HR** right gives access to an edition's **compliance report**, and nothing else.

1. Open Settings, *Accounts* tab.
2. Grant the HR right to the account, for the edition concerned.
3. The person signs in: they land directly on their *HR compliance* page.

Administrators have access to the same report, and every consultation and every export is written to the journal. What the report contains and how to read it: [Read the compliance report](rapport-de-conformite.md).

## Read the action history

The **history** (Settings, *History* tab, behind "Advanced settings") keeps what was done in the edition and by whom: every write, every export, every send, whether it comes from a screen, an assistant or a night task, with the fields a change really altered. No name is kept there (identities are looked up at display time) and rows that are too old drop out by themselves.

![The action history, filtered by author](/images/fr/docs/historique-auteur.webp "The history filtered on an author")

The *By record* view groups these data changes: one row per record touched over the period, with the number of changes, the date of the latest and the fields concerned, never their values (a record deleted since carries no name). It opens from the change counter of the *Calculate* tab ([Calculate the schedule](calculer-planning.md)), from the "To handle" line of the home page, and from the comparison of two versions, which takes you there for the period between their two captures. When the period starts before what the history keeps, or has no start, the list says so: it may be incomplete.

A *Logins* tab, the same whatever the edition, lists every sign-in to the administration, every failure and every address locked after too many failures, with the time and the address, never what was typed.
