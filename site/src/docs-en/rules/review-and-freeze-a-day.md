---
twin: regles/relire-et-figer-une-journee
---
# Review and freeze a day

> **In short**
>
> - On the *Planning* page, each day has a state that you change with one button; the day before publication, you can change several at once.
> - A frozen day will no longer be touched by a new solve.
> - To do first: a solved or imported plan, and no solve running.

You review the schedule day by day and say where each one stands: to review, reviewed or frozen.

## The three states of a day

| State | What it means | What a new solve does with it |
| --- | --- | --- |
| To review | Nobody has reviewed it | It recomputes it freely |
| Reviewed | Someone reviewed it, nothing is frozen | It may recompute it, and it then goes back to to review |
| Frozen | It carries a whole-day lock | It no longer touches it |

Only your gesture makes a day "Frozen": reviewing it never locks it ([locks](ajustements-et-verrous.md)).

## Change the state of a day

1. On the Planning page, find the counter of what is left to look at (empty seats and breaks with no relay): it leads to the Diagnostic's problems.
2. Click the day's state button ("To review", "Reviewed on…" or "Frozen"). A three-value control opens, with that day's prerequisites: breaches of mandatory rules, empty seats, breaks with no relay, irreplaceable posts.
3. Choose "Reviewed", even so if need be, with a comment, then "Save the state".
4. To freeze, choose "Frozen" and confirm: it sets a day lock, shown in *Planning rules*, *Locks* tab. The solve will no longer touch that day, and the review comment is kept.

Good to know:

- a reader sees the state with no button to change it;
- during a solve, the state cannot be changed: the solve rewrites its seats on finishing, so wait for it or stop it;
- progress shows on the *Calculate* tab ("3 days out of 12") and by a tick on each reviewed day of the mini-month;
- removing the day lock makes the day reviewed if it had been, to review otherwise;
- a frozen day counts as reviewed in the progress, even locked from the locks screen without having been reviewed;
- the edition's phase does not change the days' states.

## Read or freeze several days at once

The day before publishing, rather than day after day:

1. In the day selector of the Planning page, choose "Review or freeze several days", then the first and the last day of a range.
2. A window lists each day, its state and what is still to check. Choose the state (to be read, read or frozen) and an optional comment.
3. Days with a prerequisite plainly missed (an empty seat, a mandatory breach) are **passed** by default, boxes ticked; untick to include them. A day with no timeslot is ignored, without failing the rest.
4. Click "Apply to the days". "Frozen" asks for confirmation first and names the number of days, because it lays one lock per day.

How the operation behaves:

- each day is handled as if you had changed it alone, with the same rules and the same refusals;
- the operation is not all-or-nothing: a refusal leaves the earlier days changed;
- the report tells the days moved, already in that state, refused (with the reason) and passed;
- the history keeps a single line for the operation, with the range and the state, never the comment;
- the range stays within the event's dates, and the operation is refused during a solve.

> **When a new solve removes a review.** A review only survives a solve if its day was not recomputed. A day already fully worked, or frozen, keeps its own. A solve started from the plan in place removes the review of the days where it moved a seat or removed a reviewed seat; "Start over from scratch" removes that of every recomputed day, even if it landed on the same crew.
