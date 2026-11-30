---
twin: regles/dimensionner-l-equipe
---
# Know how many people to recruit

You know the minimum headcount your stands require, even before entering a staff member, and you know which skills to train first. Everything is read in *Diagnostic*, *Staffing need* tab, computed from the stands, timeslots and hours alone.

## Read the recruitment sheet

The minimum headcount is **proven**: no smaller team holds the seats, even when days in a row is a mandatory rule. The sheet gives the minimum of each game category (the per-person timeslot ceiling included, and what it would take if nobody held two), how many adults are needed at least (the whole headcount on a public holiday, the evenings) and how many minors at most, and the unavailabilities the team absorbs each day and each week. Each day carries its **margin before solving**: people available minus seats, on its tightest band, which unfolds band by band, with no solve at all. Each figure leads to the screen that changes it: the stand list, the rule's row in Planning rules, the skills grid for a bottleneck.

## Check the minimum with a real solve

1. In the *Staffing need* tab, start the check.
2. Choose the number of adults and minors of the made-up team. In *Advanced settings*, "Confirm with a solve" is ticked: unticked, only the exact bound answers, at once, with "at least N"; the solve duration is set in the same place.
3. Read the result. The edition's schedule is not touched. While it runs, the screen says when it began and when it ends at the latest; it keeps following the server through a passing outage, and a notification tells you when it is over, wherever you are.

Each trial is recorded in the history with its team, its duration and its result, to compare the sizes tried.

## Know whom to train

The "To train" section, in the Diagnostic's *Risks* tab with fragility and tension, lists the game categories the need says are short or that fragility shows held by a single specialist. For each: the figures of these two readings and the days under tension, a link to the skills grid filtered on it, and the candidates, ranked by the days under tension they are available, then by wish, then by level (the category's beginners and autonomous people, never a referent nor an all-rounder). A category with no candidate is a recruitment matter. No solve is started, nothing is written, and the section exports as CSV.

## Read the schedule by game category

Under the need figures, the "The schedule, game category by game category" section reads the saved schedule by game category: seats, hours, skilled people, skilled people never assigned, assigned without the skill; each figure leads to the screen where you act. A stand that offers several game categories counts a seat in each.

## Measure the size of the problem before solving

The "Problem volumetry" section shows the staff, the seats to fill, the timeslots, the manual adjustments and, above all, the **hours to fill against the legal ceiling** of what the team can work, unavailable days deducted: a fill rate close to 1 announces an infeasible schedule before a minute of solve time is spent. The tab also shows, for each game category, the absence rate and lost hours of the previous year, taken from [Realised vs planned](suivre-le-jour-j.md#mesurer-le-réalisé-contre-le-prévu).
