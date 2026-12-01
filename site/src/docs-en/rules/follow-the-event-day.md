---
twin: regles/suivre-le-jour-j
---
# Follow the event day

You handle the day's unforeseen events from a phone (an absentee to replace, an empty seat to fill), put the day on a television, then measure afterwards the gap between planned and realised.

What these screens change during the event is told in [the event day of a festival](/planning-festival/) and in [the control room of a trade show or fair](/planning-salon-foire/).

![The wall display](/images/fr/mural.webp "The control room's wall display")

## Handle the day on the Today screen

*Today* (menu entry) is the screen of the day itself, designed for a phone. At the top, the server's date and time, then the search for a person, visible on opening — under each result, where they are right now (stand, location, end time) or their next timeslot and, on a click on "With whom?", their teammates by first name; "Emergency contact" shows, on request, the person to warn (and a minor's representative) with a call link, and the read is written to the history; then the day in one line: day, open stands, remaining shifts; counters lead to where each is dealt with, those at zero gathered in "Nothing to report". The TV display, closing stands tomorrow and the measures are at the bottom. No solve is re-run. The day before, "Tomorrow" opens the same screen on the next day, read whole: its empty seats, its reported absences, and the absences to mark in advance; "Back to today" returns to the day itself.

![The Today screen](/images/fr/docs/aujourdhui.webp "The Today screen, on the day of the event")

### Replace an absentee

1. Look the person up by name or number, among the whole staff.
2. Mark them absent for the rest of the day: the screen goes by itself to the first seat freed.
3. Read the list of those who can take over their seats, with their phone number.
4. Apply the replacement.

If the first candidates evaluated do not fit, "Search further" continues until it finds someone, or says that nobody can hold the seat without breaking a mandatory rule. A marked absence appears under "Today's absences" and can be cancelled, even before any publication. The current timeslot can also be repaired: the seat is cut at the current time, what was held stays in the absentee's name, the rest of the timeslot is replaced. Seats opened since this morning are told apart from the gaps already known at publication.

### Welcome a reinforcement

Someone turns up to help without being on the team. Under an empty seat, "Add a person" opens the record of a new staff member without leaving *Today*: first name, last name, **date of birth**, phone and skills. The date of birth is mandatory, as everywhere: without it, neither the minors' regime nor the adults' would apply, and there is no "treated as a minor to be safe" reinforcement. Once the record is saved, the seat's search starts again and the person is listed if their skills fit; "Assign" places them under the same mandatory rules as any replacement.

### Notify the people concerned

"Notify the N people" publishes the plan, each espace showing the new version, and sends the e-mail only to the people concerned; the others remain to be notified at the next publication. A staff member can also report their absence from their espace ([The staff espace](espace-animateur.md#je-ne-pourrai-pas-venir)): you see it in the counters, confirm the absence and replace, or dismiss the report. An announced late arrival ("I will arrive late", with an approximate duration) has its own counter and a line in the same list: nothing is replaced, you are warned by e-mail, decide what follows and file it once read. A stand lead can, from their screen, report that someone is missing on the shift under way: the line names the stand and the shift, never a person, has its own counter, and changes nothing in the schedule or in what was actually worked; you check who holds those seats, decide, then file it.

### Close stands now

A storm, a breakdown: "Close stands now", on *Today*, closes the stands you tick at the current time, until the end of the day, with a reason you write. It is a gesture of the day itself, apart from the consigne, which targets every stand and a coming date.

- The upcoming seats of these stands disappear from the planning, and the current timeslot is cut at the current time: what was held stays in the holders' names, as for an absence.
- The people the closure frees stay free: they are listed under "Freed by the closure", with their phone number, and you place them by hand with the usual tools. Nothing is placed automatically. The server keeps the list until the end of the day or until you reopen the stand: reloading the screen does not lose it. A person placed since stays in the list, marked "placed" with their new stand and hours; those still to place come first.
- "Reopen" puts the stand back in service for the rest of the day, without giving the seats back: the next solve, or a manual assignment, fills them.
- The gesture is refused while a solve is running, and when a seat to close is locked — a frozen day included: unlock first. It asks for a confirmation, since the removed seats do not come back.
- The espace of each person concerned and the wall display say that the stand is closed from such an hour, with your reason, where they already say a consigne; the next publication's e-mail says "modified hours" with that reason. The PDF and the calendar do not say it yet. In the espace, the card of a seat on a closed stand says so and no longer offers any report: the published schedule keeps that seat until your next publication.
- In *Realised vs planned*, these seats are removed seats, not absences: the stand's cell is greyed "closed" in the grid and its detail carries a "Stand closed" line with your reason, and nobody is counted absent.

## Show the day on a television

The **wall display** is a screen for the control-room TV, readable from three metres. It shows the day's open stands grouped by location, the current and the next shift, the seats empty since this morning in red ("new") and the gaps already known faded, closed stands on a single line, and at the bottom what is new: the shift starting within half an hour with an empty seat, the break with no relay within the hour and the day's consigne (the same computation as the Today screen). Under the clock, one line reads from afar: "46 on post · 2 empty seats", or "Every seat is held"; a tile with an empty seat is framed, titled "1 empty seat" and moves to the front. Before the opening and between two shifts, it shows the team of the next shift ("At 10:00"); after the last one, "Day over" and the next day. It updates every minute, keeps its last state if it loses the network — greyed, with the hour of the data, beyond three minutes — and rotates its pages when everything does not fit; it reloads itself after an update of the application. It only says "may differ from the schedule sent" when that is the case, with the number of people.

To connect it:

1. Open Settings, *Wall display* tab, and create a link. It is shown only once and can be revoked at any time.
2. Open it on the television: the screen never uses an administration session left open.
3. If need be, limit the link to a few locations: one TV per zone.

The screen is dark, whatever the television's setting, and shifts by a few pixels every hour so as not to mark the panel; add `?clair=1` to the address to switch it to light. The print stays light.

By default the screen shows the first name and the initial; one more letter, then the full name, where two people would read the same. "Show on the TV", from the Planning and Today pages, leads to this link.

## Print the control sheet for the day the network fails

The evening before, on the *Today* screen, "Control sheet (PDF)" downloads a document for one day: for each stand, its hours, who holds each seat and their **phone number**, empty seats being written "to fill". If the site's network goes down, this paper is how you call a replacement. It reads the plan in place, like the screen, and the button follows the day shown ("Tomorrow" therefore prints the next day).

This sheet is the **only** item of the application that prints a number, and only the administrator and the organiser can produce it (not the read-only account nor the stand lead); every download is written to the journal. Each page carries "Personal data — destroy after the event" and the time of printing: keep it under lock and destroy it once the event is over.

## Measure the realised against the planned

The *Realised vs planned* view of the *Edition measures* screen (a link at the top of *Today*) gives, afterwards or day by day, the gap between the published schedule and what was held, stand by stand and day by day: seats published, held, absences marked on the event day, replacements, seats left empty, hours published, realised and lost, with totals per stand, per day, per game category and for the event. Reading rules:

- each elapsed day (its last timeslot over) is compared with the published schedule in force when its first timeslot opened: a republication during the event does not rewrite the gap of past days, and the publication that served as reference can no longer be deleted;
- upcoming days do not count; a day started before any publication is shown without entering the totals; before the first publication, there is nothing to compare;
- a seat removed by a consigne, a closed stand or a deleted timeslot is not an absence;
- the realised is **declared**: what the tool recorded, not an attendance check;
- a cell opens its shifts, names included, on screen only; the CSV export contains only stands, days and counters.

Once the event is over, the edition's measure is computed then frozen once and for all, at the first reading of the screen. It outlives the edition: the next edition recalls it, and the Staffing need tab shows, for information, the absence rate and lost hours of each game category the previous year. The *Solve indicators* view (`?vue=indicateurs`) lists the result of every finished solve, all editions together, to compare an edition with the previous one; a line can be deleted there.
