---
twin: regles/enchainer-les-editions
---
# Chain editions

You create an edition, activate the one that starts, start again from the previous year and compare two editions. All the reference data (stands, staff, timeslots...) and the results are partitioned by edition ("Year 2025", "Year 2026"), and two browser tabs can work on two editions at once.

## Create an edition

1. Click the name of the edition, in the top bar of every page, then "Manage editions": the *Editions* page opens.
2. In "New edition", give a name (not shaped like an edition identifier: the application refuses it).
3. Choose "Copy from" an existing edition (with or without the staff), or "Empty edition".
4. Click "Add".

![The list of editions](/images/fr/docs/editions.webp "The list of editions")

Every edition is born **inactive**. To try a real variant (another grid, another team), duplicate the edition and solve the copy alongside, sending nothing. A fallback plan for the day (heatwave, storm) is laid by a consigne in the active edition: [Apply a consigne from the authority](appliquer-une-consigne.md).

## Activate an edition

Only one edition is **active**. Only it publishes, writes to staff, and opens their espace, their calendars and the wall display: you prepare the next one safely, then activate it in one gesture.

1. In the *Editions* page, click the "Activate" button (a flag icon) on the row of the edition that is starting.
2. Read the preview of what the switch closes: the espace and calendar links and the wall displays of the old edition stop answering, its swap requests stay unanswered, and the solves queued on these editions are counted.
3. Confirm with "Activate".

Activation is refused while a solve runs on either edition. A counter, in the top bar, says how many situations await a decision; it unfolds one "Action required" line per situation: it names the edition and offers the action (Activate, Deactivate, Activate the next one) with the confirmation of the Editions screen; a reader only gets the link to that screen, and "Do not show again" hides a line, for that edition and situation, in that browser. Deactivating an edition closes everything: no edition is active any more, nothing is published or sent, and the espace links, calendars and the wall display stop answering. To work in another edition without activating it, use "Work in this edition" on its row: the top bar names the one you are viewing, with an "inactive" pill as long as it is not the active one.

## Compare two editions

The *Editions* view of the *Compare two versions* screen ("Compare two editions" button of the Editions page; the *Plan versions* view compares two plans) shows what changed in the reference data from one edition to the other, last year and this year or an edition and its variant: a summary in figures at the top ("+3 stands, -12 staff, +410 hours to fill"), then the detail (stands, staff arrived and left, game categories, locations, templates, timeslots aligned on the rank of the opening day, settings, adjustments by type, volumetry side by side). Each line says what it was matched on (code, name to check, e-mail, identity), never the identifier, and opens its fiche; a duplication without the people is said at the top rather than listing the whole team as gone.

## Start from scratch

"Empty this edition" starts again from an empty edition without touching the others or the instance settings. Before emptying it, as before importing a scenario into it, the application keeps a copy, schedule and locks included. No screen lists these copies: they are found and put back through the API, a technical operation described in [Start from an edition, go back](../comprendre/restaurer-une-edition.md#les-sauvegardes-avant-vidage).

## Delete an edition

On the edition's row, "Delete" asks you to type the edition's name to confirm. An incorrect name erases nothing.
