---
twin: regles/appliquer-une-consigne
---
# Apply a consigne from the authority

> **In short**
>
> - You close stands on a few dates for the whole event, without destroying anything in the grid, and lift the consigne the same way.
> - On which screen: *Planning rules*, *Consignes* tab.
> - To have done before: know the time band and the upcoming dates the order or the alert targets.

An order closes stands at certain hours for a few days: you lay it once on the whole event, destroying nothing in the grid, and lift it the same way. A **consigne** is a closure imposed from outside (a prefectoral order, a heatwave) applied to all stands for a few dates; it is managed in *Planning rules*, *Consignes* tab. Outdoor events are the first concerned: [when the authority or the weather steps in](/planning-evenement-sportif/).

## Lay a consigne

1. Open *Planning rules*, *Consignes* tab, and choose the time band and the upcoming dates.
2. Review the proposal: the application ticks the stands that lose hours, and you can reopen them on **compensation** windows (the evening, the morning).
3. Read the **figures preview** that precedes every laying, extension or lifting.
4. Apply, then re-run the solve: a partial fix is offered on the spot.

![The consignes of an edition](/images/fr/docs/consignes.webp "The consignes laid on an edition")

The consigne destroys nothing in the grid: closed shifts lose their seats, and the only timeslots added are those the reopenings require. Shortcuts exist: "close stands tomorrow" on the *Calculate* tab and on the Today screen, and a **named preset** ("Heatwave plan") that makes each wave identical down to the gesture. The staff's e-mail, espace and PDF say "hours changed" with the reason; a publication does the rest ([Publish the schedule](publier-planning.md)).

To change several days at once, tick them in the table then choose **Edit selection**: the band, the motif or the preset you enter applies to all of them, and a field left empty keeps what each day carries. The preview gives the effect day by day, and everything is saved or nothing.

## Lift a consigne

Lifting gives their hours back to the holders of the closed seats and is previewed like a laying. A past day keeps for good the consigne that governed it. The consigne is written into each stand's hours, on its date, marked "Edition consigne"; lifting removes exactly those hours, and an hour you edited by hand in the meantime becomes one of the stand's own and stays.

## Start from a weather alert

Each morning, the application reads the Open-Meteo forecast for the event's locations. When heat, gusts or storm cross the edition's thresholds, it warns the organisation (home screen, e-mail, webhook) suggesting the consigne preset foreseen for that phenomenon. "Prepare the consigne" opens the form already filled on the right date: nothing is applied without your review. The same forecast only rings once, and again only if it worsens. The alert is switched on and set per edition, in Settings, *Edition* tab (thresholds per phenomenon, suggested preset), provided the host has not turned it off for the instance ([Allow webhooks and the weather alert](../installer/appels-sortants.md)). The other settings of this tab: [Set up the edition](regler-l-edition.md).
