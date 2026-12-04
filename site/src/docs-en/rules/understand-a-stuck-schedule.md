---
twin: regles/comprendre-un-planning
---
# Understand a stuck schedule

> **In short**
>
> - You open *Diagnostic* (menu entry): the *Problems* tab says what blocks, and "What to do?" proposes the action that fixes it.
> - The *Risks* tab says where the plan is fragile: who is irreplaceable, which hours are tense, what absences would do.
> - To do first: have run a solve or imported a plan. For everyone's workload and the breaks, see [Read the workload and the breaks](lire-la-charge-et-les-pauses.md).

A schedule leaves seats empty or a rule gives way: you know why, where, who is concerned, and which action fixes the problem first.

![The diagnostic of a schedule](/images/fr/diagnostic.webp "The Diagnostic: what blocks, what is missing, what is fragile")

The summary is also read at the top of the *Calculate* tab of the Planning page.

## Read the assessment in a few sentences

The plan's numeric assessment (its **score**) is told without technical vocabulary:

- the mandatory rules met or not;
- the seats left empty, and the day with the most;
- the two or three rules that weigh on the organisation;
- what comes from missing data: the rule then cannot improve, it is a **floor** ([Tune the planning rules](regles-du-planning.md#quand-une-règle-ne-peut-pas-saméliorer--le-plancher));
- the manual adjustments involved;
- right after a solve, what changed compared with the previous plan.

Each rule and each day cited leads to its row; no person is named.

## Find what blocks: the Problems tab

![The Problems tab of the Diagnostic](/images/fr/docs/problemes.webp "The Problems tab: each finding, and what to do")

The first tab sorts the blockers by severity: the causes of infeasibility detected without a solve, and the rules still breached after the last analysis. Each card says:

- **where**: the three stands or days most affected, each opening the Planning page on that timeslot, seat panel open;
- **who**: the people most concerned, each opening their profile.

When a rule ran into exceptions entered by hand, they are named one by one, along with the legal breaks nobody can relieve. Below the cards, "Where the breaches concentrate" crosses the breaches with days, stands or people.

## Apply the action that fixes the problem: "What to do?"

Under each problem, the application lists the real actions that fix it, with their reason.

1. Read the reason of each action proposed.
2. "Who can hold this seat?" opens on the spot, and "Place" fills the seat without leaving the Diagnostic.
3. The other actions open the screen concerned already positioned: Skills grid, stand profile, the rule's ceiling, locks, the adjustments involved.

"Lower the importance" always comes last. A day already under way offers nothing that would change it.

## Spot single points of failure: the Fragility section

The *Risks* tab gathers four readings, from top to bottom: fragility, "To train" (see [Know how many people to recruit](dimensionner-l-equipe.md)), tension and the withdrawal simulation.

The *Fragility* section says who is a single point of failure: for each person, the timeslots that would fall below the minimum headcount if they dropped out, above all those nobody else could take over, and the stands only they can hold. Three actions per person:

- "Lock" keeps their schedule as it is at the next solve;
- "Who can replace" opens the seat they would leave the hardest to hold;
- "Train" opens the skills grid on the game categories of their stands.

## See the tension hour by hour: the Tension section

The *Tension* section crosses the day with the time band, on the saved schedule. One column per start hour of the grid.

- Each cell gives the people actually free minus the seats left empty: red below zero, green above.
- Each cell carries a severity (calm, watched, high, critical), based on named rules: empty seats nobody can hold, an irreplaceable seat, a stand without a specialist, fragile seats beyond the margin.
- A cell opens the seat panel of its band.
- The worst band of each day gives its reasons; a band already started is greyed out.

## Test the plan against absences: Simulate withdrawals

![The withdrawals simulation and its result](/images/fr/docs/desistements.webp "Simulating withdrawals: the timeslots that would fall under the minimum headcount")

"Does my plan hold if 8 % of the team is missing, like last year?" The *Simulate withdrawals* section answers before the day itself.

1. Enter an absence rate, the same for the whole team: the screen asks you for it.
2. Click "Simulate"; the "Seed" and "Draws" fields have a default value, leave them. The application tries, hundreds of times, random absences, looks each time for substitutes with the same criteria as "Who can hold this seat?", and counts how often each timeslot falls below the minimum headcount.
3. Read the result: the chance that at least one timeslot falls below the minimum headcount ("about 3 chances in 10"), the most exposed timeslots, and for each one what one more person able to hold it would change.
4. Click a timeslot to open its seat; the links to fragility, tension and "To train" say where to act.

Nothing is recomputed or changed: the simulation reads the saved schedule. The detail (draws, seed, limits, what the simulation does not check) is in [Feasibility, fragility and breaks on the API side](../comprendre/api-faisabilite-et-pauses.md#simulation-de-désistements).

## When a solve degrades the plan

The previous score is shown next to the new one. If the new plan is worse without any mandatory rule being broken, the screen says so and offers to go back to the previous plan ([versions](calculer-planning.md#garder-des-versions-du-plan)). Who did what is found in [the action history](comptes-et-droits.md#lire-lhistorique-des-actions).
