---
twin: regles/espace-animateur
---
# The staff espace

> **In short**
>
> - Each staff member receives a personal link to their **espace**: they read their schedule there and report an impediment, with no account or password.
> - You copy that link from their fiche (*Staff* screen), or send it with their schedule from *Publication*.
> - To do first: activate the edition, and publish the schedule so the staff member sees their seats there.

You know what each staff member sees and can do in their personal espace, with no account to create, and what you control on your side.

## Give a staff member their espace

1. Activate the edition: the espace is only open for **the active edition** ([Chain editions](enchainer-les-editions.md#activer-une-édition)).
2. Copy the link from the person's fiche, or send it to them with their schedule ([Publish the schedule](publier-planning.md)).
3. The staff member opens the link. They receive a code by e-mail and enter it: that is how they identify themselves.

If the code does not arrive, the code screen tells them to check their spam folder, then to tell the person who sent them the link. It is never the organisation's contact, which anyone holding the link would read.

## What the staff member sees

![A staff member's espace on their phone](/images/fr/docs/espace.webp "The staff espace: their day, on their phone")

- **Their day**: the current or next seat, with its stand, its location, its end time and their teammates. A rest day opens on the next day.
- **The overview**: four figures and a timeline of all their days, coloured by stand game category.
- **Their teammates**: "am I with anyone?", by name; accents and case are ignored.
- **"I will not be able to come"**: they report an impediment, on a day or on a seat ([below](#je-ne-pourrai-pas-venir)).
- **Their calendar**: they download their schedule as a calendar file (ICS format) or subscribe to an address their calendar updates at every republication ([Publish the schedule](publier-planning.md#envoyer-les-documents)).

They also find there:

- their swap requests ([Let staff swap timeslots](echanger-creneaux.md));
- their availability to declare, during the collection ([Collect availability](collecter-disponibilites.md));
- the organisation's phone and e-mail address, at the foot of every page, set per edition in Settings, *Edition* tab ([Set up the edition](regler-l-edition.md));
- a "Help" tab written for the staff member: reading their schedule, taking it with them, requesting a swap and following what becomes of it.

An empty page says why: nothing published, or no seat for them in what is. The home-screen shortcut and the notifications on the phone depend on your host: [the detail](../comprendre/api-espace-animateur.md#sur-le-téléphone-de-lanimateur).

## What changed for them

Above their days, the staff member rereads the exact sentences of the last publication that moved their timetable, the same as their e-mail, folded behind a title giving their number. A first broadcast announces a schedule and not a list of corrections, and the banner goes to the background once presence is confirmed.

## "I will not be able to come"

The staff member can report, over the whole edition, that they cannot be there.

1. They touch "Something came up?", next to their confirmation.
2. They choose a day or a seat, and a reason if they wish (short list).
3. You are warned at once by e-mail. If it is for the same day, the dialog tells them to call the organisation as well.
4. You confirm the absence and replace, or dismiss the report: nothing changes in the schedule before that.
5. The staff member receives an e-mail when you rule. They reread what they reported, and cancel it while nothing is decided.

This gesture is offered by default. You can disable it for an edition: it then disappears from the espaces, with the reports already received.

### A late arrival

On a seat, the staff member can also choose "I will arrive late", with an approximate duration (15 min, 30 min, 1 h, 2 h or more).

- It is a plain declaration by the person: not a presence check, no real arrival time is recorded, no seat changes.
- Only they can make it, and cancel it while you have not filed it.
- You see it in *Today*, in the "late arrivals announced" counter and in the list of reported absences. No replacement is started.
- You are warned by an e-mail that says a delay, never an absence. You file it once read; the staff member then gets the "filed" answer.

## Emergency contact and legal representative

Each staff member can indicate, in their espace (*In an emergency*), whom to warn in case of illness. If they are a minor, they also indicate their legal representative: name and phone, everything is optional.

- **Who reads them**: administrators and the *HR* right read them and can enter them. The organiser reads them one person at a time, through the *Emergency contact* button of *Today* and of the fiche; each read is written to the history.
- **Minor with no representative**: flagged on entry and in the compliance report.
- **Where these data never go**: in no export, no scenario, no assistant tool, nor a colleague's espace; they do not carry over from one edition to the next.

On the same page, the *My number* field lets the staff member correct their own phone number, the one on their fiche. The e-mail address cannot be changed there, as it receives the access code. Saving does not overwrite a change the organisation made in the meantime, and no colleague sees this number.

## The calendar alarm

Each shift carries a calendar alarm ("Stand X à 09:00", never a name). You set it per edition, in *Settings › Notifications*: 5 to 120 minutes before the start, 30 by default, or 0 to write none. Rest days have none. It is the same alarm in the downloaded file and in the subscription; some calendars, however, ignore the alarms of a subscribed calendar and apply their own reminders ([the detail](../comprendre/api-espace-animateur.md#lalarme-dagenda)).
