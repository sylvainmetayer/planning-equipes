---
twin: regles/fil-d-une-edition
---
# The thread of an edition

> **In short**
>
> - You discover the six moments of an edition, from preparation to the event day, and what the application does not do.
> - On which screen: *Home*, which tells you where the edition stands; the menu follows the same thread.
> - To have done before: nothing, this guide is read first.

An edition goes through six moments, from preparation to the event day. The application shows them in that order, so you always know where to start and what comes next. Planning Équipes organises the work of a team of volunteers or employees during an event: who runs which stand, which day, at what time, while respecting the legal rules (those for minors in particular), skills, availability and a fair workload. An **edition** is one occurrence of the event: a year, a festival, a trade show.

If you are new to the tool, [can you trust it with a team of volunteers?](/organiser-son-equipe/) answers without jargon, and [the frequently asked questions](/questions/) cover the rest.

## The six moments

The application opens on the **edition status**, which tells you where you stand. The menu follows the same thread in nine entries: *Home*, *Prepare* (stands, calendar, staff), *Files*, *Planning* (with its *Calculate* tab), *Diagnostic*, *Rules*, *Share* (with the *Swaps*), *Today* and *Administer* (with the *Editions*). A mark to the right of *Prepare*, *Planning*, *Diagnostic*, *Share* and *Today* gives the state of the step, done, under way or to do, with a figure when it helps: the days read, the blocking problems, the people to notify.

| Moment | What you do | Guides |
| --- | --- | --- |
| Prepare | Describe the event: the stands and their hours, the calendar of timeslots, the staff with their skills and availability, by hand, by file or starting from a previous edition | [Prepare your first edition](preparer-edition.md), [Build the calendar and the hours](calendrier-et-horaires.md), [Enter staff and their skills](animateurs-et-competences.md), [Import and export files](importer-exporter.md) |
| Plan | Start the solve: the application proposes a schedule that respects the rules, and you follow the progress live. You review it, adjust it and lock what must no longer move | [Solve the schedule](calculer-planning.md), [Fix a seat by hand](relire-et-retoucher.md), [Review and freeze a day](relire-et-figer-une-journee.md) |
| Understand | When a schedule is not feasible or leaves seats empty, the application says why and what is best to fix first | [Understand a stuck schedule](comprendre-un-planning.md), [Read the workload and the breaks](lire-la-charge-et-les-pauses.md), [View the schedule](consulter-planning.md) |
| Share | Publish the schedule, send each staff member their own (PDF, calendar), follow who has received and confirmed it | [Publish the schedule](publier-planning.md) |
| Event day | *Today* shows the day under way, the gaps to fill and the unforeseen; the wall display shows it on a television in the control room | [Follow the event day](suivre-le-jour-j.md) |
| After | Archive the event, start from this edition for the next one | [Chain editions](enchainer-les-editions.md), [Import and export files](importer-exporter.md) |

## Reading the edition status

![The edition status: the list of steps with their state](/images/fr/accueil.webp "The edition status")

The home screen takes the shape of the moment. **During preparation**, it is a list of steps: reference data, phase of the edition, referential coherence, availability collection, openings, staffing need, solve, problems, review, publication, acknowledgements, swap fair. Each line says whether the step is done, to check, for information or to do, with the figure that matters and the link to the screen concerned. A few lines in detail:

- the last solve is read as sentences, never as a raw score;
- the phase of the edition (Preparation, Ready to compute, Published, Finished), which decides what the reference data lets you edit, is read and changed there, with "Unblock the structure" and "Freeze again" in Published;
- the acknowledgements say whether the automatic reminders are active and only alert beyond the reminder delay;
- "Referential coherence" gathers the anomalies detected elsewhere, identical ones merged into one line with their count ("16 days: nothing between 12:00 and 13:00"); each line leads to the fiche that fixes it, and "See in the feed" opens the detail in the alert feed;
- two lines count without listing: the fiches with no phone number and, if the edition enters locations, the stands with no location.

**During the event**, the first line is the day's: its number (D5 for the fifth), the open stands, the empty seats, the absentees, the swaps to rule on. **After**, the archive comes first. **On an empty edition**, a "Get started" block offers to import a file, start from an edition or load an example.

### To handle today

At the top of the home screen, "To handle today" gathers what awaits a decision that day: availability declarations, swaps to rule on (flagged once past the configured age), unreviewed days of the coming week, silent people to remind, data modified since the solve, people to notify, and what could not go out as long as the cause remains (a day-before reminder to a fiche still without an address, a reminder to someone still silent, a failed night backup, a published schedule whose sending failed). Each line opens the screen with its filter set.

The bell in the toolbar opens this area, which ends with **a single feed of alerts and messages**: the plan's alerts (night sends, weather alert, people to notify after a removed exclusion), blockers (the mandatory rules the last solve could not keep, with a link to Diagnostic › Problems), referential coherence anomalies and the history of the application's messages. It is sorted from most serious to most recent, and a filter by type, kept in the address, narrows it. A click on the title folds or unfolds the area; folded, its title keeps the item count, and this browser remembers the choice, edition by edition.

## Who uses it

| Who | What they see and do |
| --- | --- |
| The **organiser** (administrator) | The whole cycle above, edition by edition: they prepare, solve, publish and configure the application |
| The **staff member** | No account: they receive a personal link to their **espace** and identify themselves there with a code received by e-mail. They read their schedule, keep it on their calendar, acknowledge receipt, report a conflict, swap seats and declare their availability. See [The staff espace](espace-animateur.md) |
| The **stand manager** | A read-only account, limited to one or more stands of an edition: hours, filled and empty seats of the published plan, and, depending on your setting, the names. They can print their stand's sheet |
| The **human resources** person | An account limited to an edition's compliance report: the check, on the published plan, that the legal rules are respected, exportable as PDF or CSV |

The last two accounts are granted in [Manage accounts and rights](comptes-et-droits.md). The application publishes nothing, sends no message and opens no espace for an edition that is not **the active edition**: you prepare and re-solve an edition in safety, and make it visible only at the moment you choose ([Chain editions](enchainer-les-editions.md)).

## The words of the application

| Word | What it means |
| --- | --- |
| Edition | One occurrence of the event ("Year 2026") with its stands, its team and its schedule; editions never mix |
| Phase | The step the edition has reached (Preparation, Ready to compute, Published, Finished), which decides what is frozen |
| Frozen | Said of a referential the phase blocks: its stands, timeslots, game categories or locations can no longer be changed until it is unblocked |
| Game category | A family of games or activities: a stand offers some, a staff member masters some |
| All-rounder | A staff member holding the all-rounder category: they can work any stand, as a reinforcement |
| Location | The place, set on the map, where a stand stands |
| Timeslot, shift | A timeslot is a time slice of a day; a shift is an actual slice of work of one person on a stand |
| Template | The model of the timeslots of a typical day, laid on dates of the calendar to generate their timeslots |
| Seat | A person to find for a stand on a timeslot: a stand that needs three staff members has three seats |
| Solve | The automatic search for the schedule, started from *Planning*, *Calculate* tab |
| Partial recalculation | A solve that keeps the schedule in place and redoes only what a change broke: "Fix after a change" |
| Mandatory rule | A rule the schedule can never break (legal rules, minors, unavailability); the others are preferences, which the solve honours as best it can |
| Breach | One time the schedule does not respect a rule; the *Diagnostic* counts them rule by rule |
| Score | A schedule's balance sheet on three levels (the mandatory rules, the empty seats, then quality), which the application always turns into sentences |
| Floor | The part of a rule that no solve can improve, because data is missing |
| Lock | What a solve placed for a person, a stand or a day, which no later solve will touch; they are listed in *Planning rules*, *Locks* tab |
| Reviewed, frozen | The state of a day after review: "Reviewed" once you have checked it, "Frozen" once you have also locked it, which sets a day lock |
| Manual adjustment | An exception set by hand on who works with whom: two people to keep apart, a pair to bring together, a group arriving together |
| Consigne | A closure imposed from outside (an order, a heatwave), applied to every stand for a date |
| Version | A copy of the schedule set aside (by hand, before a solve or at publication), which you can put back in place |

## What it does not do

- The solved schedule is a proposal: you review, adjust and decide.
- A staff member is never assigned against a legal rule: these rules give way, at worst, through seats left empty and flagged, never through a minor placed outside the frame. Their reasons and cost: [The solver's rules](../comprendre/pourquoi-ces-regles.md).
