---
twin: regles/animateurs-et-competences
---
# Enter staff and their skills

> **In short**
>
> - You describe your team: identity, skills by game category, wishes and unavailabilities.
> - On which screen: *Staff* (*Prepare* menu entry), then each person's page.
> - To have done before: create the game categories, since skills are entered by category.

You describe your team: identity, skills per game category, wishes, unavailabilities, and you find everything known about a person on a single fiche. Under-18s fall under a separate regime: [what the presence of minor staff changes](/animateurs-mineurs/) is explained in short questions, with the articles.

> A **staff member** (*Animateur* in the French interface and the code) is anyone you place on a post, employee or volunteer. For volunteers, the rules on hours, rest and age are the ones your organisation chooses to impose on itself: they apply by default, and you can disable some, after confirming.

## Add a staff member

1. Open *Staff* and add a person.
2. Fill in the identity, the skills per game category and level, the wishes, the unavailable days, the e-mail and the phone. E-mail and phone are optional; the phone is only used to call a replacement on the event day and never appears on the wall display, a schedule or a shared export (CSV, PDF), the event-day control sheet being the one exception; it is in the scenario file, the complete copy of the edition. The legal regime (minor or adult) is deduced from age on the date of each timeslot: nothing to tick.
3. In the form, a click on a day of the edition's timeline marks it absent, and an "absent from … to …" range is set in one gesture.

For a team already in a spreadsheet, the CSV import saves typing: [Import and export files](importer-exporter.md#importer-vos-animateurs-depuis-un-tableur).

## Read the staff list

The list shows age and regime, skills as chips, unavailabilities and, once a schedule is solved, each person's seats. It can be filtered on minors, managers, a skill, a wish or availability on a day of the event, each filter shown as a chip and the filters adding up; two filters serve the chasers (never confirmed, silent for N days: [Publish the schedule](publier-planning.md#relancer-ceux-qui-nont-pas-confirmé)).

## Enter all ratings at once: the skills grid

![The skills grid](/images/fr/docs/competences.webp "The skills grid: one rating per staff member and per game category")

*Staff*, *Skills* tab: the only place where ratings are entered in bulk (a person's fiche only edits their own), with no file exchange. Staff in rows, game categories in columns; a cell changes by click or with keys 0 to 3, arrows move as in a spreadsheet, a row copies the one above and a cell applies to its whole column. The wish is set or removed in the same cell, with a click on the heart or the S key.

## A staff member's fiche

The fiche gathers everything known about a person, and what you do for them: copy the link to their espace, send them their schedule by e-mail, chase them; download their PDF or ICS file; lock or unlock their whole schedule, set an adjustment already in their name; edit their skills and wishes. It also shows their schedule day by day (opening span, shifts, breaks, walks, each shift leading to the Planning page), the empty seats where to place them (the "Where to place them" section: those where they respect the mandatory rules, from the most favourable to the least, mandatory rules then quality then preferences, bounded in number and flagged when cut, each opening in the Planning page), their workload and fairness with a radar and "Compare with…", their fragility (lock, train) and their follow-up.

### Track the authorisations of a staff member under 16

For a staff member under 16 on the first day of the event, the fiche (once saved) shows an *Authorisations* block: the labour inspectorate's authorisation and the legal representative's written agreement. For each, choose *To request*, *Requested* or *Received* (with the date), or *Not applicable*: the inspectorate's authorisation is only owed for an employee, not for a volunteer. The schedule does not change and no solve is refused: an authorisation to request or requested is only flagged in *Ready for the event* (Settings › Instance) and in the compliance report. Only the state and the date are recorded; the document is not kept.

### Declare an absence from the fiche

A click on a day of the timeline makes the person unavailable. In the same gesture, their seats of that day are freed in the saved schedule, and each is immediately offered to a replacement ("Who can hold this seat?"). A locked seat stays in place: the fiche names it, with the link to the locks. The absence can be cancelled without giving the seats back.
