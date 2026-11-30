---
twin: regles/comprendre-un-planning
---
# Understand a stuck schedule

A schedule leaves seats empty or a rule gives way: you know why, where, who is concerned, and which action fixes the problem first.

![The diagnostic of a schedule](/images/fr/diagnostic.webp "The Diagnostic: what blocks, what is missing, what is fragile")

Everything is read in *Diagnostic* (menu entry) and, for the summary, at the top of the *Calculate* tab of the Planning page.

## Read the assessment in a few sentences

The score is told without technical vocabulary: the mandatory rules met or not, the seats left empty (and the day with the most), the two or three rules that weigh on the organisation, what comes from missing data (the floor, see [Tune the planning rules](regles-du-planning.md#quand-une-règle-ne-peut-pas-saméliorer--le-plancher)), the manual adjustments involved and, right after a solve, what changed compared with the previous plan. Each rule and each day cited leads to its row; no person is named.

## Find what blocks: the Problems tab

The first tab sorts the blockers by severity: the causes of infeasibility detected without a solve and the rules still breached after the last analysis. Each card says **where** (the three stands or days most affected, each opening the Planning page on that timeslot, seat panel open) and **who** (the people most concerned, each opening their profile). When a rule ran into exceptions entered by hand, they are named one by one, along with the legal breaks nobody can relieve. Below the cards, "Where the breaches concentrate" crosses the breaches with days, stands or people.

## Apply the action that fixes the problem: "What to do?"

Under each problem, the application lists the real actions that fix it, with their reason. "Who can hold this seat?" opens on the spot, and "Place" fills the seat without leaving the Diagnostic; the other actions open the screen concerned already positioned (Skills grid, stand profile, the rule's ceiling, locks, the adjustments involved). "Lower the importance" always comes last. A day already under way offers nothing that would change it.

## Spot single points of failure: the Fragility section

The *Risks* tab gathers four readings, from top to bottom: fragility, "To train" (see [Know how many people to recruit](dimensionner-l-equipe.md)), tension and the withdrawal simulation. The *Fragility* section says who is a single point of failure: for each person, the timeslots that would fall below the minimum headcount if they dropped out, above all those nobody else could take over, and the stands only they can hold. Three actions per person: "Lock" keeps their schedule as it is at the next solve; "Who can replace" opens the seat they would leave the hardest to hold; "Train" opens the skills grid on the game categories of their stands.

## See the tension hour by hour: the Tension section

The *Tension* section crosses the day with the time band on the saved schedule: each cell gives the people actually free minus the seats left empty, red below zero, green above, with a severity (calm, watched, high, critical) based on named rules (empty seats nobody can hold, an irreplaceable seat, a stand without a specialist, fragile seats beyond the margin). One column per start hour of the grid. A cell opens the seat panel of its band; the worst band of each day gives its reasons; a band already started is greyed out.

## Test the plan against absences: Simulate withdrawals

"Does my plan hold if 8 % of the team is missing, like last year?" The *Simulate withdrawals* section answers before the day itself. You give an absence rate, the same for the whole team: it is proposed from the previous edition's actual figures when they were measured, and otherwise the screen asks you to enter it. The application then draws at random, hundreds of times, who does not come each day, looks each time for substitutes with the same criteria as "Who can hold this seat?" (competence, availability, the mandatory rules for minors, nobody already busy elsewhere), and counts how often each timeslot falls below the minimum headcount.

The result reads as sentences: the chance that at least one timeslot falls below the minimum headcount ("about 3 chances in 10"), the most exposed timeslots, and for each one what one more person able to hold it would change. One sentence gives the precision of the result, which depends on the number of draws. Each timeslot opens its seat; the links to fragility, tension and "To train" say where to act.

Nothing is recomputed or changed: the simulation reads the saved schedule. Days already past are left aside, people with a locked seat are taken as present that day, and a timeslot already below the minimum headcount is not counted. The seed is shown and editable: the same seed, rate and schedule give the same result. The number of draws and the duration are bounded; when a bound is reached, the screen says so. The simulation is optimistic: it checks availability, overlaps and the rules for minors, not rest periods, weekly caps or exceptions entered by hand.

## Read everyone's workload: the Workload tab

The *Workload* tab says what each staff member received over the whole event, one line per person, every column sortable: it is where you choose whom to relieve, and where the hours for payroll are read. It gives the hours and their gap to the median, the hours of each week (flagged past 35 h, a minor's ceiling, and 48 h, the legal ceiling for everyone), the evening (from the time set in *Settings*, *Solve* tab, the only evening in the application), weekend, public holidays, Sunday, night for payroll after 22:00, the maximum opening span of a day and the number of days beyond 12 hours (flagged with no rule behind them), the demanding seats, the variety of stands, the wishes satisfied, the days worked, the rest days and the longest streak.

Columns where everyone is at zero stay hidden until you tick "Always-empty columns"; "Only those with no rest day" keeps just the people who have none. The hours, in the table as in the payroll export, are read either on the **published plan** (what the staff received, proposed by default as soon as one exists) or on the **saved plan**; the file says which one and from when, the other counters remaining those of the saved plan. Two CSV exports: "Hours for the payroll" and "Fairness".

## Read breaks and meals: the Meals and breaks tab

The *Meals and breaks* tab says where the legal breaks and the meals of a given day (chosen at the top, kept in the address) fall, read on the saved plan without recomputing anything.

- **The breaks**, stand by stand: who steps out, at what time at the latest, and who relays. A break nobody can relay is a breach of a mandatory rule; "Open the seat" leads to the seat to look for who could come. Below, the meal break owed to anyone working on both sides of a meal window.
- **The catering**: how many people are on their meal break, hour by hour and location by location, to know what to prepare and where to bring it. Minors are counted in brackets, never named; "The whole event as CSV" exports every day.
- **The tight walks**: the trips between two consecutive seats that leave little time, with the walking time and what is missing.

## When a solve degrades the plan

The previous score is shown next to the new one. If the new plan is worse without any mandatory rule being broken, the screen says so and offers to go back to the previous plan ([versions](calculer-planning.md#garder-des-versions-du-plan)). Who did what is found in [the action history](comptes-et-droits.md#lire-lhistorique-des-actions).
