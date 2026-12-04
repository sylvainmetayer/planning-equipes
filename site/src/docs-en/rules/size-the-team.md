---
twin: regles/dimensionner-l-equipe
---
# Know how many people to recruit

> **In short**
>
> - You read the minimum staff your stands require and the skills to train first.
> - On which screen: *Diagnostic*, *Staffing need* tab.
> - To have done before: enter the stands, timeslots and hours, which alone feed the figure; no staff member is needed.

You know the minimum headcount your stands require, even before entering a staff member, and you know which skills to train first. Everything is read in *Diagnostic*, *Staffing need* tab, computed from the stands, timeslots and hours alone.

## Read the recruitment sheet

![The Staffing need tab of the Diagnostic](/images/fr/docs/besoin.webp "Staffing need: the minimum, and where it comes from")

The minimum headcount is **proven**: no smaller team holds the seats, even when days in a row is a mandatory rule. The sheet gives the minimum of each game category (the per-person timeslot ceiling included, and what it would take if nobody held two), how many adults are needed at least (the whole headcount on a public holiday, the evenings) and how many minors at most, and the unavailabilities the team absorbs each day and each week. Each day carries its **margin before solving**: people available minus seats, on its tightest band, which unfolds band by band, with no solve at all. Each figure leads to the screen that changes it: the stand list, the rule's row in Planning rules, the skills grid for a bottleneck.

## Check the minimum with a real solve

1. In the *Staffing need* tab, start the check.
2. Choose the number of adults and minors of the made-up team. In *Advanced settings*, "Confirm with a solve" is ticked: unticked, only the exact bound answers, at once, with "at least N"; the solve duration is set in the same place.
3. Read the result. The edition's schedule is not touched. While it runs, the screen says when it began and when it ends at the latest; it keeps following the server through a passing outage, and a notification tells you when it is over, wherever you are.

Each trial is recorded in the history with its team, its duration and its result, to compare the sizes tried.

## Try a hypothesis: "What if…"

Under the check, the "What if…" panel recomputes the bounds under one or more cumulated hypotheses: more or fewer adults or minors, a stand closed for a day, one seat fewer on a stand (the whole day or on a window), two consecutive timeslots merged. Each hypothesis has its row, then an "All together" row, with for each bound and for the margin (headcount minus minimum) the gap to the edition as it stands. Nothing is saved and no solve is started; the panel answers even while a solve runs. "Apply" opens the screen where the change is made: the staff list, the stand's fiche, the calendar. The bounds tell what is impossible, never what is feasible: a minimum met under a hypothesis does not promise that a schedule exists.

## Know whom to train

The "To train" section, in the Diagnostic's *Risks* tab with fragility and tension, lists the game categories the need says are short or that fragility shows held by a single specialist. For each: the figures of these two readings and the days under tension, a link to the skills grid filtered on it, and the candidates, ranked by the days under tension they are available, then by wish, then by level (the category's beginners and autonomous people, never a referent nor an all-rounder). A category with no candidate is a recruitment matter. No solve is started, nothing is written, and the section exports as CSV.

## Read the schedule by game category

Under the need figures, the "The schedule, game category by game category" section reads the saved schedule by game category: seats, hours, skilled people, skilled people never assigned, assigned without the skill; each figure leads to the screen where you act. A stand that offers several game categories counts a seat in each.

## Measure the size of the problem before solving

The "Problem volumetry" section shows the staff, the seats to fill, the timeslots, the manual adjustments and, above all, the **hours to fill against the legal ceiling** of what the team can work, unavailable days deducted: a fill rate close to 1 announces an infeasible schedule before a minute of solve time is spent. ## Compare with past editions

The "vs history" column compares each game category's specialists, per hour to fill, with the median of the past editions that document it: 25 % below that median or worse, a banner says so, as do a reminder under "Calculate the schedule" and a "for information" line in the edition's state. At least two past editions are needed, otherwise the column says "no history". None of this blocks a solve or changes the minimum.
