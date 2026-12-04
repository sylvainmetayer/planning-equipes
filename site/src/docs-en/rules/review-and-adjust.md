---
twin: regles/relire-et-retoucher
---
# Fix a seat by hand

> **In short**
>
> - You click a seat on the *Planning* page: a panel opens beside it, with its gestures (replace, move, free, lock).
> - Every change is simulated before it is written, and refused if it breaks a mandatory rule.
> - To do first: a solved or imported plan. To say where each day stands, see [Review and freeze a day](relire-et-figer-une-journee.md).

You correct a seat by hand without breaking a rule, from the *Planning* page. The solve is a proposal: you review, adjust and decide.

## Correct a seat with the Seat panel

![The Seat panel open on a seat of the schedule](/images/fr/docs/siege.webp "The Seat panel: replace, explain, free, lock")

1. Click a cell of the Planning page: a name or a free seat of the table, a shift of the rail, a stand of the map. The **panel of that seat** opens beside it: the stand, the timeslot, the person, the locks, and its gestures.
2. Choose "Replace" ("Fill" on an empty seat). The panel proposes the best replacements (on an empty seat, the best people to place), with their effect on the score, that is, on the quality of the plan.
3. Click "Preview" to see **the before and the after**: what the change fixes on this seat and what it damages there. "Apply" then writes exactly this change. To go faster, "Assign" writes the change at once, in one click.
4. If the result does not suit you, click "Undo", right beside it.

No e-mail leaves with these gestures. If the change costs quality, the panel says so.

### Move or swap

- On a held seat, "To another seat…" chooses a free seat to move the person to, or that of a person to swap with. The preview shows, then "Apply".
- "See the whole bench" shows everyone: who is on duty nowhere, and which rule would prevent each from holding the seat. On an empty seat, "Place" assigns a person there directly.
- On an empty seat, the "Keep them at the next solve" box (ticked by default) also protects the person placed from the next solve.

### Explain, free, lock

On a held seat, the panel offers:

- **Explain**: says in sentences why this person is there, with the rules in breach on this seat, read with the edition's settings;
- **Free**: empties the seat, keeping the person away from that timeslot at the next solve (box ticked by default);
- **Mark absent**;
- **lock or unlock** the seat;
- access to the person's fiche.

Assign, apply and free only touch the seat if it is still held by the person shown.

### Undo the last gesture

After each gesture of the panel (assign, move, place, free, mark absent, lock or unlock), "Undo" appears beside the result, as long as the panel stays on that seat.

- It replays the inverse gesture through the same checks: the former person gets their seat back, the lock laid is removed or the lock removed is laid again.
- "Mark absent" is undone whole: the day off leaves the fiche and the person gets their seats back.
- If the seat changed meanwhile (a colleague, a solve), "Undo" is refused and the panel says why.

### Leave a note on a seat

"Julie takes over at 3 p.m., she has the storeroom key": the Seat panel carries a free note of 280 characters.

- It applies to every seat of the stand on that timeslot and those hours, not to a person: a new solve rewrites the seats, and the note stays on the seat with the same stand, day and hours.
- If that seat no longer exists, the note is flagged "Seat gone" on the Journée page and on *Today*, where it can be deleted; it is never attached elsewhere.
- The whole organisation reads it, read-only accounts included. It leaves in no message, espace, PDF or calendar and never shows on the wall display, and it can be written during a solve.
- It may name somebody: the history keeps only the fact that it changed, never its text, and it disappears with the edition.

## What the application checks for you

An applied change (from the panel, the *Today* screen or an assistant) is **simulated again before writing**.

| Situation | What happens |
| --- | --- |
| The change breaks a mandatory rule | Refused, the rule is named |
| The timeslot has already started | Refused |
| The seat is locked | Refused |
| A solve is running | Refused |
| The change costs quality | Applied, and the application says so |
| "Free" (marking an absence on the event day) | Always goes through: the plan being repaired must never block it |

Then the panel offers to notify the people concerned (the change is not published) and, if a seat stayed empty, to fix the rest with a partial re-solve.
