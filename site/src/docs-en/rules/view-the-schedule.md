---
twin: regles/consulter-planning
---
# View the schedule

> **In short**
>
> - You read the calculated schedule by day, by stand, by person or on the map.
> - On which screen: *Planning* (menu entry), with its *Day*, *Stand*, *Person* and *Map* views.
> - To have done before: have calculated or imported a schedule.

You read the solved schedule by day, by stand, by person or on the map, and find the information you need: who is where, what is missing, what each person received. Everything goes through a single page, *Planning* (menu entry), and everything is carried by the address: a view or a filter is shared by the link (`?vue=jour|stand|personne|carte`).

## Find your way around the page

- The day is chosen on a collapsible mini-month where each cell shows its empty seats, its review, its lock and its consigne. "Today" is the server's date: during the event, the Planning opens on that day, otherwise on the first one, and the date stays written in the address. The links to the Diagnostic's problems and to Share carry the day on screen; in Problems, a "Day: …" chip says so and is removed in one click.
- Four views: **Day**, **Stand**, **Person**, **Map**, with the same filters (stand, staff member, location, game category) from one view to the next; type two letters to search.
- A review counter (empty seats and breaks with no relay) leads to the Diagnostic's problems. The day's consigne fits on one line.
- At the top, the publication state: "n person(s) to notify" when the saved plan changed since the last publication (the figure *Share* shows), "Never published" before the first one; nothing when the plan in place is the published one. "Publish" leads to *Share*, where sending is confirmed; nothing leaves from the Planning page.
- "Print" puts the whole day on paper. The "More" menu leads to the wall display link ("Show on the TV"), lays a consigne on the day, opens the meals and breaks of the day on screen and refreshes. "Legend" unfolds what the colours and the keyboard keys mean.

![The rail of a day](/images/fr/rail.webp "The rail: one row per staff member")

## Day

The **Day** view has two modes: the **rail**, open by default, and the **table** (`vue=jour&mode=tableau` in the address), open by default on a phone, where the filters fold behind "Filter". The review bar and the state of the day stay there in both modes ([Review and freeze a day](relire-et-figer-une-journee.md)).

- **Table**: one stand per row with its location, one timeslot per column, one name per label; empty seats in red, a closed stand in grey. Each name and each empty seat opens the seat panel to correct by hand; from the keyboard, the table is a single tab stop, the arrows walk it and Enter opens.
- **Rail**: the same day seen by person, one row per staff member, their shifts placed in time, the legal breaks laid on top (in red without relay) and empty rows for those who remain available. Each shift opens the seat panel, from which "To another seat…" entrusts it to another person or swaps it with theirs.
- **To fill**: in both modes, a row pinned under the hours lists the day's empty seats, each at its time with its stand, and stays visible while the rows scroll. A click opens the seat panel, which looks for who can hold it. It follows the Stand and Staff member filters, and disappears once every seat is filled.
- **Filled / needed**: at the foot of the rail, hour by hour, the seats held over the seats open at the busiest moment of the hour, those the staffing need counts; a cell short of people is red, marked with a triangle. The row follows the Stand filter and ignores the Staff member filter.

## Stand

![The schedule seen by stand](/images/fr/docs/vue-stand.webp "The Stand view: who holds each stand, day by day")

One row per stand, one column per day (the week of the chosen day, that day alone, or the whole event in colour only). Each cell shows the people holding the seats, or their counters (2/2), coloured by coverage (filled, partial, empty); a stand closed that day is told apart from an empty one. On the right, the seats to fill and filled, the share of seat-hours held and the hours; at the foot, each day's totals.

A second rendering, the **hours breakdown**: one rectangle per stand, the larger the more seat-hours the stand asks for, coloured by the share held (striped under 80%), which can be grouped by location or game category, restrictable to a week or a day. A click enlarges a group, a second opens the stand's day.

## Person

![The schedule by person](/images/fr/personne.webp "Each staff member's week, hours and evenings included")

One row per staff member, one column per day (as in the Stand view). Each cell shows the stands held under their hours, coloured according to whether the person works, rests or was unavailable; an evening and an assignment placed on an unavailable day are marked there. A cell opens the seat panel; the name leads to the fiche and its radar. A **timeline** draws one bar per person, which fits a month-long event on one screen. What each person received over the whole event (hours, fairness, payroll) is read in *Diagnostic*, *Workload* tab ([Read the workload and the breaks](lire-la-charge-et-les-pauses.md)).

## Map

The day on the map of locations, with a time slider. Each place is coloured according to whether its stands are open and filled, open with empty seats, or open with nobody, and carries the number of people present at that hour. A location × time-band grid (or location × day, at each day's peak) says how many people are where, to size the supervision and logistics of a place.

The schedule by game category, the breaks and meals and the summary by person are no longer on this page: they are in the Diagnostic's *Staffing need*, *Meals and breaks* and *Workload* tabs. What moved since the last publication is read in *Share*, *Send* tab, and what the last solve rewrote in the result of the *Calculate* tab.
