---
twin: regles/suivre-le-jour-j
---
# Follow the event day

> **In short**
>
> - You follow the day on the *Today* screen (menu entry), designed for a phone: an absentee is replaced in a few gestures.
> - You put the day on the control-room television from Settings, *Wall display* tab.
> - To do first: a published schedule and the active edition.

You handle the day's unforeseen events from a phone (an absentee to replace, an empty seat to fill) and put the day on a television.

What these screens change during the event is told in [the event day of a festival](/planning-festival/) and in [the control room of a trade show or fair](/planning-salon-foire/).

![The wall display](/images/fr/mural.webp "The control room's wall display")

## Handle the day on the Today screen

No solve is re-run on this screen. From top to bottom, it shows:

- the server's date and time;
- the search for a person: under each result, where they are right now (stand, location, end time) or their next timeslot; "With whom?" gives their teammates by first name;
- "Emergency contact": the person to warn (and a minor's representative), with a call link; the read is written to the history;
- the day in one line: day, open stands, remaining shifts;
- counters, which lead to where each is dealt with; those at zero are gathered in "Nothing to report";
- at the bottom: "Tomorrow", the TV display, the control sheet and closing stands for tomorrow.

The day before, "Tomorrow" opens the same screen on the next day, read whole: its empty seats, its reported absences and the absences to mark in advance. "Back to today" returns to the day itself.

![The Today screen](/images/fr/docs/aujourdhui.webp "The Today screen, on the day of the event")

### Replace an absentee

1. Look the person up by name or number, among the whole staff.
2. Mark them absent for the rest of the day and confirm: the screen goes by itself to the first seat freed.
3. Read the list of those who can take over their seats, with their phone number.
4. Click "Assign": the replacement is written at once.

Good to know:

- If the first candidates do not fit, "Search further" continues until it finds someone, or says that nobody can hold the seat without breaking a mandatory rule.
- A marked absence appears under "Today's absences" and can be cancelled, even before any publication.
- The current timeslot can also be repaired: the seat is cut at the current time, what was held stays in the absentee's name, the rest is replaced.
- Seats opened since this morning are told apart from the gaps already known at publication.

### Welcome a reinforcement

Someone turns up to help without being on the team.

1. Under an empty seat, touch "Add a person": the record of a new staff member opens, without leaving *Today*.
2. Fill in first name, last name, **date of birth**, phone and skills. The date of birth is mandatory, as everywhere: without it, neither the minors' regime nor the adults' would apply, and there is no "treated as a minor to be safe" reinforcement.
3. Save: the seat's search starts again and the person is listed if their skills fit.
4. "Assign" the seat, under the same mandatory rules as any replacement.

### Notify the people concerned

"Notify the N people" publishes the plan, each espace showing the new version, and sends the e-mail only to the people concerned; the others remain to be notified at the next publication.

Three reports reach the screen by themselves, each with its own counter:

- **An absence** reported by the staff member from their espace ([The staff espace](espace-animateur.md#je-ne-pourrai-pas-venir)): you confirm the absence and replace, or dismiss the report.
- **An announced late arrival** ("I will arrive late", with an approximate duration): nothing is replaced, you are warned by e-mail, decide what follows and file it once read.
- **"Someone is missing"**, reported by a stand lead on the shift under way: the line names the stand and the shift, never a person, and changes nothing in the schedule or in what was actually worked. You check who holds those seats, decide, then file it.

### Close stands now

A storm, a breakdown: "Close stands now" closes the stands you tick, at the current time and until the end of the day. It is a gesture of the day itself, apart from the consigne, which targets every stand and a coming date.

1. On *Today*, find the "Close stands now" card.
2. Tick the stands to close and write the reason.
3. Click "Close now" and confirm: the removed seats do not come back.
4. Place by hand the people freed, listed under "Freed by the closure" with their phone number.

What goes:

- the upcoming seats of these stands disappear from the planning;
- the current timeslot is cut at the current time: what was held stays in the holders' names, as for an absence.

What stays:

- the people freed stay free: nothing is placed automatically. The server keeps the list until the end of the day or until you reopen the stand, and reloading the screen does not lose it. A person placed since stays in the list, marked "placed" with their new stand and hours; those still to place come first;
- "Reopen" puts the stand back in service for the rest of the day, without giving the seats back: the next solve, or a manual assignment, fills them.

What others see:

- the espace of each person concerned and the wall display say that the stand is closed from such an hour, with your reason, where they already say a consigne;
- the next publication's e-mail says "modified hours" with that reason; the PDF and the calendar do not say it yet;
- in the espace, the card of a seat on a closed stand says so and no longer offers any report: the published schedule keeps that seat until your next publication.

The gesture is refused while a solve is running, and when a seat to close is locked (a frozen day included): unlock first.

## Show the day on a television

The **wall display** is a screen for the control-room TV, readable from three metres. It updates every minute and rotates its pages when everything does not fit.

1. Open Settings, *Wall display* tab, and create a link. It is shown only once.
2. Open that link on the television: the screen never uses an administration session left open. If need be, limit the link to a few locations: one TV per zone.
3. To take the screen down, revoke the link in the same tab, at any time.

"Show on the TV", from the Planning and Today pages, leads to this link.

What the screen shows:

- the day's open stands, grouped by location, the current and the next shift;
- the seats empty since this morning in red ("new"), the gaps already known faded, closed stands on a single line;
- under the clock, one line that reads from afar: "46 on post · 2 empty seats", or "Every seat is held"; a tile with an empty seat is framed, titled "1 empty seat" and moves to the front;
- at the bottom, what is new: the shift starting within half an hour with an empty seat, the break with no relay within the hour and the day's consigne (the same computation as the *Today* screen);
- before the opening and between two shifts, the team of the next shift ("At 10:00"); after the last one, "Day over" and the next day.

Behaviours to know:

- it keeps its last state if the network is lost, greyed with the hour of the data beyond three minutes;
- it reloads itself after an update of the application;
- it only says "may differ from the schedule sent" when that is the case, with the number of people;
- by default it shows the first name and the initial; one more letter, then the full name, where two people would read the same;
- it is dark, whatever the television's setting, and shifts by a few pixels every hour so as not to mark the panel; add `?clair=1` to the address to switch it to light. The print stays light.

## Print the control sheet for the day the network fails

The evening before, on the *Today* screen, "Control sheet (PDF)" downloads a document for one day: for each stand, its hours, who holds each seat and their **phone number**, empty seats being written "to fill". If the site's network goes down, this paper is how you call a replacement. It reads the plan in place, like the screen, and the button follows the day shown ("Tomorrow" therefore prints the next day).

Each page carries "Personal data — destroy after the event" and the time of printing: keep the sheet under lock and destroy it once the event is over.

> **Who can print it.** This sheet is the only item of the application that prints a number. Only the administrator and the organiser can produce it, not the read-only account nor the stand lead, and every download is written to the journal.
