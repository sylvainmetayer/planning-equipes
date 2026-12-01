---
twin: regles/espace-animateur
---
# The staff espace

You know what each staff member sees and can do in their personal espace, with no account to create, and what you control on your side.

A staff member has no account: they receive a personal link to their **espace** and identify themselves with a code received by e-mail; when no mail comes, the code screen tells them to check their spam folder, then to tell the person who sent them the link — never the organisation's contact, which anyone holding the link would read. The espace is only open for **the active edition** ([Chain editions](enchainer-les-editions.md#activer-une-édition)). You copy the link from the person's fiche or send it to them with their schedule ([Publish the schedule](publier-planning.md)).

## What they find there

- their schedule and rest days;
- their swap requests ([Let staff swap timeslots](echanger-creneaux.md));
- their declared availability, during the collection ([Collect availability](collecter-disponibilites.md));
- the organisation's phone and e-mail address, at the foot of every page, set per edition in Settings, *Edition* tab;
- a "Help" tab written for the staff member: reading their schedule, taking it with them, requesting a swap and following what becomes of it, in folded questions readable with a finger.

## On a phone, during the event

The espace is read standing up, on a phone. Three tabs: the **day** (a strip of days to scroll, one card per timeslot with its place, its route and its teammates), the **overview** (four figures and a timeline of all the days, coloured by stand game category) and the **teammates** ("am I with anyone?", by name, accents and case ignored; a day when almost the whole headcount is present gives only a number). Requesting a swap stays within thumb's reach while the swap fair is open and they hold a seat; a single request goes in one gesture, and a request received is announced as soon as the espace opens, before its tab is even opened. At the top: the current or next seat, with its end time, its stand and its location, which opens its day with one touch, the confirmation while it is due, what changed, and a single "Take away" button to take their schedule with them, each output told in half a sentence. An empty page says why: nothing published, or no seat for them in what is. The navigation holds on one row; "Availability" and "Carpool" only appear there during the collection, which a banner announces. "Schedule sent on" is only shown if the e-mail really went out, and otherwise the espace says so.

During the event, the espace opens on the present moment: the day of the current or next seat — a rest day opens on the next one —, the current or next seat with the break still to be taken, past seats faded. A night seat stays "in progress" after midnight. Before the first day and after the last, the espace opens on the first day and says nothing about "now". Each seat and each break names its stand's location when it has one, opens it on a map when it is geolocated, and the calendar file and the PDF say it too.

## Keeping it on the home screen

From the phone browser's menu ("Add to home screen" or "Install app"), the staff member pins their espace under the instance's name and icon; it then opens with no address bar. It is only a shortcut: the espace does not work offline, and no service worker is installed. The shortcut remembers an address carrying the personal link, like the link in the mail: keep it away from a lent phone, and know that if the link is renewed, the shortcut stops working (the espace then says to use the link received again). The name comes from `BRANDING_PRODUCT_NAME`; an icon is set by the host ([environment variables](../installer/variables-environnement.md)).

## Notifications on the phone (experimental)

If the host configured them ([the variables](../installer/variables-environnement.md)), the space offers, at the bottom of the "My schedule" page, a card **"Notifications on this phone"** marked **experimental**. The staff member **turns them on themselves**, device by device (five at most), and off in one gesture: nothing is asked of the browser before that gesture. They then receive an alert when a publication touches their schedule, the day before a shift and when you answer an absence they reported: the three facts that already earn them an e-mail, to them alone. It names nobody and says nothing about a minor: it brings them to their space. Several facts within the same minute make a single alert, and nothing leaves for an edition that is not the active one. E-mails keep going out, with or without a notification.

Without the host's configuration, the card does not exist. **On iPhone and iPad**, a browser only receives notifications for a space added to the home screen and opened from its icon ([keeping it on the home screen](#lavoir-sur-lécran-daccueil)): the card says so, and the feature is not guaranteed there. A browser without notifications, or one that blocked them for this site, says so too. An alert that never reaches the phone (device off for more than an hour, expired subscription) is not replayed: the e-mail and the space stay the reference.

## What changed for you

Above their days, the staff member rereads the exact sentences of the last publication that moved their timetable, the same as their e-mail, folded behind a title giving their number. A first broadcast announces a schedule and not a list of corrections, and the banner goes to the background once presence is confirmed.

## "I will not be able to come"

From their espace, over the whole edition (swap fair and collection closed included), the staff member reports that they cannot be there, on a day or a seat, with an optional reason chosen from a short list; "Something came up?", next to their confirmation, leads there in one touch, and the dialog tells them to call the organisation as well when it is for the same day. You are warned at once by e-mail; nothing changes in the schedule until you have confirmed the absence and replaced, or dismissed the report. The staff member rereads what they reported and where it stands, cancels it while nothing is decided, and receives an e-mail when you rule. Offered by default, this gesture can be disabled for an edition: it then disappears from the espaces, with the reports already received. On a seat, they can also choose "I will arrive late" with an approximate duration (15 min, 30 min, 1 h, 2 h or more): it is a plain declaration by the person themselves, not a presence check. It writes nothing to the schedule or to the actuals, changes no seat and records no real arrival time; nobody but the staff member can make it on their behalf from the espace, and they cancel it while you have not filed it. You see it in *Today*, in the "late arrivals announced" counter and in the list of reported absences, and decide what follows: no replacement is started; you are warned by an e-mail that says a delay, never an absence, and you file it once read (the staff member then gets the "filed" answer, as for an absence).

## Emergency contact and legal representative

Each staff member can indicate, in their espace (*In an emergency*), whom to warn in case of illness and, if they are a minor, their legal representative: only a minor is asked for this second contact (name and phone; everything is optional). You (administrators and the *HR* right) read them and can enter them; the organiser reads them one person at a time, through the *Emergency contact* button of *Today* and of the fiche, and each read is written to the history; a minor with no representative is flagged on entry and in the compliance report. These third-party data appear in no export, no scenario, no assistant tool nor a colleague's espace, and do not carry over from one edition to the next. On the same page, the *My number* field lets the staff member correct their own phone number, the one on their fiche: the e-mail address cannot be changed there, as it receives the access code. Saving does not overwrite a change the organisation made in the meantime, and no colleague sees this number.

## The staff member's calendar

They can download their schedule as ICS, or subscribe to a permanent address that their calendar updates at every republication, and which they replace themselves in one click if it leaked ([Publish the schedule](publier-planning.md#envoyer-les-documents)).

Each shift carries a calendar alarm ("Stand X à 09:00", at most the place, never a name), set per edition in *Settings › Notifications*: 5 to 120 minutes before the start, 30 by default, or 0 to write none. Rest days have none. The alarm is the same in the downloaded file and in the subscription. What happens depends on the calendar: some apply the calendar's alarm, others ignore the alarms of a subscribed calendar and apply their own reminders. A changed delay reaches a subscriber only at the next refresh of the feed, at the calendar's own pace; a file already downloaded keeps the old one.
