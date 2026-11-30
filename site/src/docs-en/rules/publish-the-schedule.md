---
twin: regles/publier-planning
---
# Publish the schedule

You send each staff member their schedule, see who has received and confirmed it, and chase those who do not answer.

![The Share screen](/images/fr/diffuser.webp "The Share screen: who has received which version")

Prerequisite: the edition must be **the active edition** ([Chain editions](enchainer-les-editions.md#activer-une-édition)), and the mail server must be configured by the host. Everything happens in *Share the schedule* (*Share* menu entry), *Send* and *Documents* tabs.

## Publish and notify

Publication sends their schedule and the link to their espace only to the people whose timetable has changed, telling them what changes. A shift that disappears from the grid afterwards is said to be "removed" instead of vanishing silently from their espace.

**Review before sending.** Before publishing, one line per person to notify says what changes for them and their last confirmation; you can sort by size, fold the small changes and export the detail as CSV. The panel also says how many unreviewed days would go out. Everybody on the list receives their schedule, a person can no longer be taken out: to call somebody first, do it before publishing.

**Notify only a few people.** After an accepted swap or a replacement on the event day, "Notify the N people" publishes for those people only; the others remain to be notified at the next publication.

## Follow who has received which version

On the Share screen, a permanent table covers the whole edition: for each person, the version received, the send state (sent, failure with its cause, no e-mail, deferred), the day-before reminder, the chaser and the acknowledgement. Each row offers "Resend their schedule" and "Remind"; filters exist by state and by day. A failed send is visible and prevents the home screen from saying "up to date".

Only one publication runs at a time per edition: if somebody else publishes at the same moment, your request is refused with the start time ("Publication under way since 14:02"). While it sends, the bar reads "63 / 150 sent"; you can leave the screen, the sending carries on, and the bar comes back when you return. Each person is entered in the register as soon as their mail has left: an interrupted publication leaves only the people already served, and the next one writes to the others only. "Remind the N silent" asks for confirmation with the number of people, then shows its outcome next to the button.

### When a send fails

An e-mail that the mail server refused is not mistaken for a silence: the acknowledgement column says "failed to send", with the date and the reason (server unreachable, credentials refused, address refused, temporary refusal). The summary counts it apart, a filter of the Staff page gathers them and the fiche flags it until you edit it. A refused address is no longer chased, neither at night nor by hand, until the fiche is corrected; a night reminder or chaser that fails leaves an alert on the home screen and does not count as a chaser. It is a send state, not read tracking; a server that really sends nothing says "simulated".

## The acknowledgements

On the published schedule, the staff member has an "I have read my schedule and I will be there" button, then the date of their answer on every tab, "still valid" as long as a republication changes nothing for them. On the organisation side, a column shows confirmed, reminded or silent, with the summary at the top of the page. Republishing only asks again for a confirmation from people whose timetable really changed.

### Remind those who have not confirmed

1. Open *Staff* and apply one of the two filters (carried by the address): "Never confirmed" or "Silent for N days", each restrictable to those never reminded.
2. Start the bulk action "Remind now": the same reminder as the night one, without waiting for it.
3. Read the report: it names those who were not written to and why.

There is only one chaser per person and per publication, whether the night or you sent it.

### The automatic night reminders

The evening before, everyone receives the list of their seats for the next day; the silent ones are chased once, unless you already did it by hand; swap requests that sleep are brought up to the organisation. Nothing goes out from an edition that did not explicitly ask for it, and nobody receives the same message twice.

## Send the documents

| Document | Content |
| --- | --- |
| Overall PDF | All the assignments in a single document: clickable table of contents, the "who runs which stand each day" grid, then the detail day by day, stand by stand and staff member by staff member, empty seats flagged |
| Individual PDF | A staff member's schedule, or everyone's in one archive: their days on a timeline, the detail of each day, their teammates and their places; days with no assignment appear as rest days |
| Double-sided sheet | The same schedule on one A4 landscape sheet: calendar on the front, teammates and places on the back. The staff member chooses their format from their espace, you from the sending screen |
| QR code | Both individual PDFs carry a QR code to the personal espace |
| ICS file | The individual schedule, importable into Google Calendar, Apple Calendar or Outlook |
| Calendar subscription | A permanent subscription address, given once to one's calendar, which updates at every republication. It is personal, and the staff member replaces it in one click if it leaked |

The day's wall display is created and revoked in Settings: [Follow the event day](suivre-le-jour-j.md#afficher-la-journée-sur-un-téléviseur).
