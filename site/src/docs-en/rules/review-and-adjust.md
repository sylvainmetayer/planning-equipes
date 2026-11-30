---
twin: regles/relire-et-retoucher
---
# Review and adjust the schedule

You review the schedule day by day, correct a seat by hand without breaking a rule, and say where each day stands. The solve is a proposal: you review, adjust and decide, always from the *Planning* page.

## Correct a seat with the Seat panel

A click on any cell of the Planning page (a name or a free seat of the table, a shift of the rail, a stand of the map) opens the **panel of that seat** beside it: the stand, the timeslot, the person, the locks, and its gestures.

### Replace

"Replace" ("Fill" on an empty seat) looks for who can take this seat.

1. The panel proposes the best replacements (on an empty seat, the best people to place), with their effect on the score.
2. "Assign" writes the change at once, in one click. If it costs quality, the panel says so, and "Undo" is right beside it. On an empty seat, the "Keep them at the next solve" box (ticked by default) also protects the person placed from the next solve. No e-mail leaves with this gesture.
3. "Preview" first shows **the before and the after**: the score, what the change fixes on this seat and what it damages there; "Apply" then writes exactly this change.

On a held seat, "To another seat…" chooses instead a free seat to move the person to, or that of a person to swap with: the preview shows, then "Apply". A change that would break a mandatory rule is announced "Refused", naming it, and is not applied.

"See the whole bench" shows everyone: who is on duty nowhere, and which rule would prevent each from holding the seat. On an empty seat, "Place" assigns a person there directly.

### Explain, free, lock

On a held seat, "Explain" says in sentences why this person is there: the rules in breach on this seat, read with the edition's settings. The panel also offers *Free* (keeping the person away from that timeslot at the next solve, box ticked by default), *Mark absent*, lock or unlock, and access to the person's fiche. Assign, apply and free only touch the seat if it is still held by the person shown.

### Undo the last gesture

After each gesture of the panel (assign, move, place, free, mark absent, lock or unlock), "Undo" appears beside the result, as long as the panel stays on that seat. It replays the inverse gesture through the same checks: the former person gets their seat back, the lock laid is removed or the lock removed is laid again. "Mark absent" is undone whole: the day off leaves the fiche and the person gets their seats back. If the seat changed meanwhile (a colleague, a solve), "Undo" is refused and the panel says why. No e-mail leaves.

### Leave a note on a seat

"Julie takes over at 3 p.m., she has the storeroom key": the Seat panel carries a free note of 280 characters. It applies to every seat of the stand on that timeslot and those hours, not to a person: a new solve rewrites the seats, and the note stays on the seat with the same stand, day and hours. If that seat no longer exists, the note is flagged "Seat gone" on the Journée page and on Today, where it can be deleted; it is never attached elsewhere. The whole organisation reads it, read-only accounts included; it leaves in no message, espace, PDF or calendar and never shows on the wall display, and it can be written during a solve. It may name somebody: the history keeps only the fact that it changed, never its text, and it disappears with the edition.

### What the application checks for you

An applied change (from the panel, the Today screen or an assistant) is **simulated again before writing**. It is refused if it breaks a mandatory rule (named), on a timeslot that has already started, on a locked seat and during a solve; if it costs quality, the application says so. *Free* always goes through: marking an absence on the event day must never be blocked by the plan being repaired. Then the panel offers to notify the people concerned (the change is not published) and, if a seat stayed empty, to fix the rest with a partial re-solve.

## Change the state of a day

Each day is **to review**, **reviewed** or **frozen**.

1. On the Planning page, find the counter of what is left to look at (empty seats and breaks with no relay): it leads to the Diagnostic's problems.
2. Click the day's state button ("To review", "Reviewed on…" or "Frozen"). A three-value control opens, with that day's prerequisites: breaches of mandatory rules, empty seats, breaks with no relay, irreplaceable posts.
3. Choose "Reviewed", even so if need be, with a comment, then "Save the state". "Frozen" asks for confirmation: it sets a day lock, shown in *Planning rules*, *Locks* tab; the solve will no longer touch that day, and the review comment is kept.

A reader sees the state with no button to change it; during a solve, the state cannot be changed (it rewrites its seats on finishing: wait for it or stop it). Progress shows on the *Calculate* tab ("3 days out of 12") and by a tick on each reviewed day of the mini-month.

### The three states of a day

| State | What it means | What a new solve does with it |
| --- | --- | --- |
| To review | Nobody has reviewed it | It recomputes it freely |
| Reviewed | Someone reviewed it, nothing is frozen | It may recompute it, and it then goes back to to review |
| Frozen | It carries a whole-day lock | It no longer touches it |

Only your gesture makes a day "Frozen": reviewing it never locks it ([locks](ajustements-et-verrous.md)). Removing the day lock makes it reviewed if it had been, to review otherwise. A frozen day counts as reviewed in the progress, even locked from the locks screen without having been reviewed. The edition's phase does not change the days' states.

### Read or freeze several days at once

The day before publishing, rather than day after day: in the day selector of the Journée page, "Read or freeze several days" takes the first, then the last day of a range. A window lists each day, its state and what is still to check, and lets you choose the state: to be read, read or frozen, with an optional comment. Days with a prerequisite plainly missed (an empty seat, a mandatory breach) are **passed** by default, boxes ticked; untick to include them. A day with no timeslot is ignored, without failing the rest.

Each day is handled as if you had changed it alone, with the same rules and the same refusals; the operation is not all-or-nothing, and a refusal leaves the earlier days changed. "Frozen" asks for confirmation first and names the number of days, because it lays one lock per day. The report tells the days moved, already in that state, refused (with the reason) and passed. The history keeps a single line for the operation, with the range and the state, never the comment. The range stays within the event's dates, and the operation is refused during a solve.

### When a new solve removes a review

A review only survives a solve if its day was not recomputed. A day already fully worked, or frozen, keeps its own. A solve started from the plan in place removes the review of the days where it moved a seat or removed a reviewed seat; "Start over from scratch" removes that of every recomputed day, even if it landed on the same crew.
