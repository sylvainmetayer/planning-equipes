---
twin: regles/outils-de-l-organisateur
---
# The organiser's toolkit

> **In short**
>
> - Three things within reach: connect other tools (AI assistant, webhook), find the help and the legal pages, save time with the keyboard.
> - On which screen: *Settings*, *MCP* and *Instance* tabs (behind "Advanced settings"), and the "?" icon of the top bar.
> - To have done before: for a webhook, have the receiver's address and its format at hand.

You connect the application to your other tools, find the help and the legal pages, and work faster with the keyboard.

## Connect an AI assistant

An AI assistant can consult and drive the application in natural language, without ever seeing the staff's personal data. The connection (keys, exposed tools, confidentiality) is described in [The MCP server](../comprendre/mcp-connexion.md); keys are managed in Settings, *MCP* tab (behind "Advanced settings").

## Notify another team tool (webhooks)

The application can announce what is happening to the tool where the team works (Slack, Discord, Matrix, Telegram, or an automation tool such as n8n) by a signed message: schedule published, swap request to rule on, swaps lying dormant, availability declared, solve finished, backup failed, weather alert. The messages carry counts, never a name.

1. Open Settings, click "Advanced settings", then the *Instance* tab, *Webhooks* card.
2. Create the webhook (address and format), test it with one button, follow it in its delivery log.

A receiver that is down is retried several times and never delays the operation it announces. The application refuses to call an internal address. The night backup is followed in Settings, *Instance* tab ([Back up and restore](../installer/sauvegarde-et-restauration.md)).

## Find the user guide in the application

- **Help**: the user guide, with a search, available while a solve is running or on an empty edition. The "?" icon in the toolbar opens the short help of the screen and tab shown (what the screen answers, how to do its main gesture, the link to the site's guide), followed by detailed sections, for instance "How to do without a forced assignment".
- **What's new**: the list of versions, newest first, each with its number, its date and its highlights ("Worth watching" first, then the new features); an `-rc.N` pre-release is announced as such, and what is not yet published appears under "Upcoming". Nothing has to be kept up to date by hand.

## Work faster

- **Command palette**: Ctrl+K, or "Search" in the top bar, opens a single input area that leads to any screen (or tab, or view) and finds a staff member, a stand or a timeslot. "g" followed by a letter goes straight to a screen, "/" enters the page's filter, "<" and ">" change the day on the Planning page and "?" lists the shortcuts; single-key shortcuts can be turned off. The menu, the palette and "g" reopen each screen as you left it in this tab (day, view, filters, sort); a second click on the entry of the screen on display gives it bare. Empty, the palette first offers the tab's latest screens and records. Going back from a record to its list brings the row you left back on screen, with the focus. None of this is kept anywhere but in the tab's memory: signing out or switching edition clears it.
- **Theme**: a toolbar button cycles the display between "automatic" (which follows the operating system live), "light" and "dark". An explicit choice survives a reload.

## The public pages and what they contain

Four pages can be read without being logged in, and without a valid link.

| Page | What it says |
| --- | --- |
| Legal notice | Publisher, host, contact, intellectual property |
| Privacy policy | Which data, why, for how long, who accesses it (including audience measurement and error tracking tools) and how to exercise one's rights. It explicitly addresses minor staff members |
| Terms of use | The dividing line: the application computes proposals, the organisation decides. The organisation remains the employer and is responsible for the data and for compliance with regulations; the software is provided as is |
| Accessibility statement | Linked from every screen: the RGAA (the French government's accessibility standard) compliance status the organisation declares, the inaccessible content, where to report a defect. When empty, it says so rather than announcing compliance |

These pages are to be filled in by the instance's host: [Install it yourself](../installer/index.md).
