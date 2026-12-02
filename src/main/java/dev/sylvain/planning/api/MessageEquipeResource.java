package dev.sylvain.planning.api;

import dev.sylvain.planning.service.message.MessageEquipeRepository;
import dev.sylvain.planning.service.message.MessageEquipeService;
import dev.sylvain.planning.service.message.MessageEquipeService.Apercu;
import dev.sylvain.planning.service.message.MessageEquipeService.DemandeMessage;
import dev.sylvain.planning.service.message.MessageEquipeService.RapportMessage;
import dev.sylvain.planning.service.message.MessageEquipeService.Scope;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/**
 * The organisation's messages to the team: who a scope reaches, the send, and
 * the journal of what left.
 *
 * <p>Transport only. The text travels in the body of the send and goes nowhere
 * else: not in a path or a query, which a proxy log would keep, and not in the
 * history, which records the scope and the count.</p>
 */
@Path("/messages-equipe")
@Produces(MediaType.APPLICATION_JSON)
public class MessageEquipeResource {

    private final MessageEquipeService messages;

    @Inject
    public MessageEquipeResource(MessageEquipeService messages) {
        this.messages = messages;
    }

    /** How many people a scope reaches, and who. Sends nothing. */
    @GET
    @Path("/destinataires")
    public Apercu preview(@QueryParam("perimetre") Scope perimetre, @QueryParam("valeur") String valeur) {
        return messages.preview(perimetre, valeur);
    }

    /**
     * Sends the message to the people the preview counted, and only if they are
     * still that many ({@code 409} otherwise).
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public RapportMessage send(DemandeMessage demande) {
        RequiredBody.require(demande);
        return messages.send(demande);
    }

    /** The journal of the sends, newest first: when, to which scope, how many, how it went. */
    @GET
    public List<MessageEquipeRepository.Envoi> history() {
        return messages.history();
    }
}
