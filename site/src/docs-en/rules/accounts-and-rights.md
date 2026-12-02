---
twin: regles/comptes-et-droits
---
# Manage accounts and rights

You give other people access to the application (a stand manager, a human resources person), control what they see, and find who did what.

## Who signs in and how

Sign-in works through an administrator **password**, through **named accounts** invited by e-mail (single-use link, code received by e-mail as a second step, or an authenticator app if the account chooses it in *My account*, whatever its rights: an account holding only the RH right or a stand lead's reaches it through the *My account* link on its page, and gains access to nothing else by it) or through sign-in delegated to the host's access portal. Accounts are managed in Settings, *Accounts* tab; staff espaces remain reachable through their link ([The staff espace](espace-animateur.md)).

![Settings, Accounts tab: the list of accounts and their rights](/images/fr/docs/comptes.webp "The administration accounts and their rights")

## Give access to an organiser

The **organiser** right prepares, computes and publishes the schedule of the editions you name, and none of the instance settings (accounts, backups, hosting), which stay with the administrators. When you grant the right, choose *one* edition, or *All editions*: by default the form offers the one you are working in.

## Give access to a reader

The **reader** right gives the same view as an organiser, read-only: it consults the screens and reports of the edition, without changing anything or starting a solve. It covers *one* edition, the one you are working in when you grant the right: the form writes it under the chosen role ("Edition: …"), with a sentence saying what the role opens. The staff members' personal access links stay hidden from it ("Not disclosed in read-only mode").

On screen, a reader sees no command they could not use: the ones that change, compute or download a spreadsheet are hidden, in the pages as in the menus and dialogues, and a banner under the top bar says so. Settings, rule levels and the competences grid are shown without being changeable. *Files* reminds them that raw files stay with the organisers; the planning PDFs are downloaded from *Share › Documents*. If they also hold the HR right, the export of the compliance report stays open to them.

## Give access to a stand manager

The **stand manager** sees, read-only, the hours and the seats to fill of their stand: the **published** schedule, of the active edition only. They have a screen of their own ("My stand"), which opens on the current day (the shift under way, the next one, the seats to fill), with one tab per stand when they have several, and a sheet to print: the day's (today by default), on one page and readable from two metres away, or the whole event's. The sheet stays in French, whatever the language of the screen: it is made to be put up on a stand in France. The organisation's phone number and address, those of Settings, *Edition* tab, are offered there as links to tap to say someone is missing. On the shift under way, the "Report a missing person" button also tells the organisation without a phone call: one gesture, with no name or text to type, and nothing changed in the schedule. The report shows on the *Today* screen, in "Reported absences" and in its counters; you see who holds that stand's seats as usual, and you file it once read.

![The My stand screen of a stand manager](/images/fr/docs/responsable.webp "What a stand manager sees: their stand, their timeslots, their empty seats")

1. Open Settings, *Accounts* tab.
2. Grant the stand manager right to the account, for an edition and for the stands they must see.
3. Read, under the chosen role, the edition the right applies to: it follows the one you are working in.
4. Set the names: a default setting of the edition and an exception per stand, each with an optional opening date. Until you decide, first and last names are not shown; empty seats stay nameless.

For twenty or thirty stands, paste the list instead of doing these steps one by one: at the foot of the *Accounts* tab, "Invite stand managers in bulk" expects one person per line, the address, a semicolon (or a tab, when you paste from a spreadsheet), then the stands of the current edition, by name, separated by commas. The *Preview* says, line by line, the account to create, the right to grant and the invitation to send, and refuses with its reason any line whose address is invalid, whose stand is unknown, whose address already appears above or whose account is deactivated; nothing is written or sent before "Confirm and send". An address that already has an account gets the right without the account being created again; if it is already a stand manager of the edition, its new stands are added to the ones it has (the preview names them, and a line whose stands are all already granted is flagged "nothing to do"). The invitation goes out only if the account has not chosen its password yet. Each account, right and invitation leaves its line in the history, as by hand; the demonstration instance refuses the bulk invitation.

They never see contact details or age.

By e-mail, they can receive two messages, which you switch on stand by stand in Settings, *Edition* tab, "Mails to stand leads" card (nothing is sent until you do): the summary of their stand the day before, at the time of the day-before reminder and only when there is something the next day, and an alert when a publication changes a seat of their stand (one per publication; nothing when a seat is freed then taken again in the same publication). Names appear only if the setting above allows them at that moment, never for an empty seat; only the active edition sends. A send that fails leaves an alert message on the home screen, without stopping the others.

## Give access to a human resources person

The **HR** right, granted in Settings, *Accounts* tab, gives access to an edition's **compliance report**, and nothing else; administrators have access too, and every consultation and every export is written to the journal.

![The HR compliance page as seen by a human resources account](/images/fr/docs/rh.webp "What a human resources person sees")

An HR account opens directly on its *HR compliance* page, outside the administration, on the active edition (the chosen edition is in the page address); if the account is also a stand manager, a link leads from one to the other; an administrator reads the same report in *Diagnostic*, *Compliance* tab. It can be exported as PDF or CSV and gives, for the labour inspectorate, from the published schedule, per person: the hours of actual work per week against the ceiling that applies (adult or minor), Sunday, public-holiday and night hours, the shortest rest observed, the breaches of the legal rules, and a section dedicated to minors. It changes no schedule rule. While nothing is published, the page says so without reporting an error, and the emergency contacts and legal representatives stay available: they are completed before publication (the list shows the minors and the people who already have a contact). Those entered by staff are readable by administrators and by the HR right ([The staff espace](espace-animateur.md#contact-durgence-et-représentant-légal)).

![Diagnostic, Compliance tab: the report per person](/images/fr/docs/conformite.webp "The compliance report, Compliance tab of the Diagnostic")

## Read the action history

The **history** (Settings, *History* tab, behind "Advanced settings") keeps what was done in the edition and by whom: every write, every export, every send, whether it comes from a screen, an assistant or a night task, with the fields a change really altered. No name is kept there (identities are looked up at display time) and rows that are too old drop out by themselves.

![The action history, filtered by author](/images/fr/docs/historique-auteur.webp "The history filtered on an author")

A *Logins* tab, the same whatever the edition, lists every sign-in to the administration, every failure and every address locked after too many failures, with the time and the address, never what was typed.
