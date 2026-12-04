---
twin: regles/collecter-disponibilites
---
# Collect staff availability

> **In short**
>
> - You open a period during which each staff member declares their days off and wishes, then you apply the declarations in bulk.
> - On which screen: *Settings*, *Edition* tab, to open the period; *Staff*, *Availability* tab, to follow the declarations.
> - To have done before: fill in the staff's e-mail addresses and activate the edition.

You open a period during which each staff member declares their own unavailable days and wishes, then you apply the declarations in bulk before the solve. Prerequisites: the staff have an e-mail address and the edition is **the active edition**. Each one declares from their espace ([The staff espace](espace-animateur.md)), with a finger on a phone, by ticking days.

## Open the collection

1. Open Settings, *Edition* tab, and set the collection period (it opens and closes from this tab; the Availability page keeps a status line). The settings of this tab are gathered in [Set up the edition](regler-l-edition.md).
2. Tick, if you wish, the **invitation** box: it sends everyone the link to their espace when it opens. Tick it on the first round, leave it out when you reopen the period after a correction.
3. If you want an automatic reminder, switch on the **chaser** (off by default): three days before the end, each invited staff member who has declared nothing receives an e-mail recalling the deadline with the link to their espace, once per person and per end date. Nothing goes out from a closed collection or one with no end date, nor from an edition that is not active.

![The availability declarations received](/images/fr/docs/disponibilites.webp "The availability collection and the declarations received")

With the collection open, the "Send the links" button of the *Availability* page sends the links again without touching the period, to the staff not yet invited (by default: fiches added or addresses completed after opening) or to all those who have declared nothing. The report says who was reached, who has no address and which sends failed.

## Apply the declarations

A declaration remains a **proposal**: it is only taken into account once you apply it, in bulk, from the *Availability* page (a tab of the *Staff* page). While pending, the solve does not see it, and the *Calculate* tab tells you so in "what the solve will receive".

## Handle carpooling requests

During the collection, in the *Carpooling* tab of their espace, a staff member names up to three teammates they come with ("I come with…"), apart from their declaration; outside the collection, the tab shows where their request stands.

On the organisation side, *Staff*, *Availability* tab, then *Carpooling*, finds these requests; if everyone named the others, it says by how many days their unavailabilities diverge. You decide each request separately: **validate** the grouped arrival (each member then receives an e-mail, the only one of this circuit) or **reject** it (the request is deleted, with no e-mail, and the staff member may send another).

A validated request becomes a manual adjustment that only the organisation can cancel, from this same tab (the request disappears, with no e-mail: warn the group yourself). The solve tries to give them the same days and close arrivals and departures (adjustable tolerance, 30 minutes by default), without imposing the same stand. The Rail marks the members, the Problems page lists the misaligned days, and the espace tells each one, day by day, whether their carpool holds.
