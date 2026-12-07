---
twin: regles/calculer-planning
---
# Solve the schedule

> **In short**
>
> - You start the automatic solve, follow it live and decide when to stop it.
> - On which screen: *Planning* (menu entry), *Calculate* tab.
> - To have done before: apply the pending availability declarations, which the solve does not see until they are applied.

You start the automatic solve, follow it live, decide when to stop it, and know which button to choose depending on the situation.

![The solved schedule](/images/fr/planning.webp "The schedule of a day, solved")

The solve assigns staff to the seats to fill under three levels of requirement, in this order: the legal framework and incompatibilities, which are never crossed; seat coverage; fairness, wishes and comfort. It is started from the *Calculate* tab of the *Planning* page (menu entry), and [how the schedule solve works](/comment-marche-le-calcul/) says what it guarantees, written for an organiser.

## Before starting: what the solve will receive

As soon as a plan exists, solved or imported, the tab also opens on how far the review has got (days reviewed or frozen, see [Review and freeze a day](relire-et-figer-une-journee.md#changer-létat-dune-journée)). The screen says what the solve will take into account: the locks, manual adjustments, consignes and their dates, the disabled rules, the changes made since the last solve, and the availability declarations still pending, which the solve **will not see** until they are applied. The two launch buttons open the tab, ahead of this summary; a counter at zero is not shown, and when everything is zero one sentence says so. Each counter leads to the screen that lists it; only actions that change what the solve receives are counted (a send or an export makes nothing outdated).

If exceptions set by hand contradict each other, or if a cap on days in a row cannot hold, "Calculate the schedule" asks for confirmation before spending solve time on a problem that will end up breaking a mandatory rule. Lack of people asks for nothing: the solve still mitigates it.

## Choose how to start

Two buttons, each with its sentence on the page, which says where the next solve will start from.

| Button | What it does |
| --- | --- |
| "Calculate the schedule" | The full solve. Starts from the saved plan if there is one and tries to improve it; only the locks and the past stay put. With a saved plan, it asks for confirmation and recalls where it starts from |
| "Fix after a change" | Repairs only the seats in breach: it keeps what holds and recomputes only the reopened seats, in a few dozen seconds instead of several minutes. It first shows what changed: the count by family ("3 staff members, 1 stand, 2 timeslots") and the last lines of the history. As soon as a day or a stand is re-opened, a box offers to **not move the people who confirmed their schedule**: their seats stay frozen, except those they can no longer hold, and the result names those who moved all the same. |

**Starting over from scratch** is a box of the confirmation of "Calculate the schedule", unticked by default, offered only when a plan exists. Ticked, the solve drops what was gained; a second confirmation says so and lists the day reviews that will survive. After a late change, "Fix after a change" moves as few already-notified people as possible: once the schedule has been sent, each person moved costs the solve, and the summary says how many people the publication would notify.

## Follow the solve

- **The live score curve.** The three levels of the score (mandatory rules, seats to fill, quality) are plotted during the solve, each on its own scale: you see when the solve plateaus and can stop it at the right moment.
- **Feasible plan since...** As soon as the solve holds a feasible schedule (all seats filled, all mandatory rules met), the page says so and counts how long ago; from then on the solve only improves quality. "Stop and keep this plan" saves that schedule without waiting for the end of the budget.
- **The queue.** You can schedule a solve behind the one running: it starts by itself. The queue is **in memory**: a server restart loses the scheduled solves as well as the one that was running, flagged as interrupted; start them again. A solve scheduled from your browser that leaves the queue without starting is flagged, with a button to schedule it again.
- **Who launched it, who stopped it.** The running solve, the result of the last solve and the end notification name the account that launched it and the one that stopped it, with the time of the stop. A solve of an edition outside your rights is never named: the screen only says a solve occupies the engine for another edition, and your entries stay open. While a solve of your edition runs, entry is suspended.
- **A server that stops answering.** After forty-five seconds of silence the screen says so and freezes the bar; the outcome of the solve shows when the server is back.
- **The end e-mail**, enabled per edition (*Settings*, *Solve* tab), warns you as soon as a solve ends, with the edition, the score and the feasibility.

![Following a solve in progress](/images/fr/docs/solveur.webp "The Calculate tab during a solve")

## Set the solve duration

The maximum duration of a solve and the stop for lack of progress are **the instance's**, the same for every edition: the operator sets them on the server, and *Settings*, *Solve* tab, shows them without changing them. The stop for lack of progress only applies once the schedule is feasible, never while seats remain to fill. After a solve, the result reads as sentences; viewing the schedule, reviewing the first unreviewed day and publishing are one click away.

## Keep versions of the plan

![The Plan versions tab](/images/fr/docs/versions.webp "Plan versions: the finished solves and the saved versions")

*Planning*, *Plan versions* tab, gathers in one table the finished solves and the edition's versions, newest first, with each one's result in sentences (nothing nominative).

- A **version** sets a schedule aside and puts it back later. It has an origin, written on its row: *manual* ("Save this state"), *before a solve* (taken automatically before each solve) or *published* (the plan the staff received). Putting back an outdated one asks for a confirmation that names the cause.
- Two ticked versions, or one version and the plan in place, open in *Compare two versions*: score, coverage, fairness and breaches of the rules, all editions together on request. The address keeps the pair, to share it.
- Each solve keeps the weighting of the rules under which it was started, and the comparator warns when two plans were computed under different weights.
