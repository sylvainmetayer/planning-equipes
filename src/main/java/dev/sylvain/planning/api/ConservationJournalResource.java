package dev.sylvain.planning.api;

import dev.sylvain.planning.service.journal.ConservationJournalRepository;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.time.Instant;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The journal of conservation (ADR 0145): what the application purged or
 * pseudonymised, read-only, for the administrator who keeps the register. The
 * same lines whatever edition the request names, an edition purged being no
 * edition any more.
 */
@InstanceOnly
@Path("/instance/journal-conservation")
@Produces(MediaType.APPLICATION_JSON)
public class ConservationJournalResource {

    private final ConservationJournalRepository journal;

    @Inject
    public ConservationJournalResource(ConservationJournalRepository journal) {
        this.journal = journal;
    }

    /**
     * One operation: a nature, a moment, counts — never a name nor an address.
     *
     * @param nature        {@code EDITION_PURGEE} or {@code COMPTE_PSEUDONYMISE} today
     * @param objetId       the edition concerned, an identifier
     * @param nombreObjets  how many objects went, all tables together
     * @param detail        the counts table by table, as a JSON object
     * @param compteId      the account that asked, when a person did
     */
    public record ConservationLineView(
            long id,
            Instant survenuLe,
            String nature,
            @Schema(nullable = true) String objetId,
            int nombreObjets,
            @Schema(nullable = true) String detail,
            @Schema(nullable = true) String compteId) {}

    /** The most recent lines, newest first; 50 when {@code limite} is absent, 200 at most. */
    @GET
    public List<ConservationLineView> recent(@QueryParam("limite") Integer limite) {
        return journal.recent(limite == null ? 50 : limite).stream()
                .map(line -> new ConservationLineView(
                        line.id(),
                        line.survenuLe(),
                        line.nature(),
                        line.objetId(),
                        line.nombreObjets(),
                        line.detail(),
                        line.compteId()))
                .toList();
    }
}
