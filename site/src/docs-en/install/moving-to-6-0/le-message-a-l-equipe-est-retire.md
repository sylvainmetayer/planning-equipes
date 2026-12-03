---
ordre: 10
---

### The message to the team is removed

- **Before (5.x)**: the *Message* tab of Share sent a free text to the whole team or part of it, and the words stayed on top of the recipients' espace until their date. The routes `GET /api/messages-equipe`, `GET /api/messages-equipe/destinataires` and `POST /api/messages-equipe` and the assistant tools `previsualiser_message_equipe` and `envoyer_message_equipe` gave access to it. Three variables set the ceilings: `MESSAGE_EQUIPE_MAX_DESTINATAIRES`, `MESSAGE_EQUIPE_MAX_ENVOIS` and `MESSAGE_EQUIPE_FENETRE`.
- **After (6.0)**: the tab, the routes and the two tools no longer exist; a request to one of those routes answers `404`, a call to one of those tools is refused. The espace no longer shows words from the organisation, and the `motOrganisation` key has left the espace view. The three variables are no longer read: if one is still set, the application starts and says so once in its log. The upgrade **deletes for good** the messages already sent (their journal, their recipients and the words shown in the espace); a backup made before the upgrade is the only way to get them back. Every automatic e-mail stays: publication of the plan, individual planning, day-before reminder, chaser of the unconfirmed, swaps, end of solve, access codes. The history of actions and the mail tracking keep their lines, which say that a message went out, never its text.
- **What you do**: write to the team with your own mail or chat tool. If you want to keep a trace of the messages already sent, make a backup before the upgrade. Remove the three `MESSAGE_EQUIPE_*` variables from your configuration, and any script or assistant that called those routes or tools.
