package dev.sylvain.planning.service.journal;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

/**
 * What one read of the history keeps. Every part is optional: {@code null} is
 * no filter, never « nothing ».
 *
 * @param codes       the action codes kept, {@code null} for every action; an
 *                    empty selection keeps nothing
 * @param successOnly only the actions that went through — what a change
 *                    count reads, a refused write having changed nothing
 * @param since       exclusive lower bound, as {@code countSince} reads it
 * @param until       inclusive upper bound
 * @param author      one author — an account id, {@code mcp}, an animateur id, or
 *                    {@link #SYSTEM_AUTHOR} for the nightly jobs —, {@code null} for any
 * @param entity      what the lines bore upon, an {@link ActionJournalisee.Entite} name, {@code null} for anything
 * @param entityId    which one — the history of one fiche —, {@code null} for any
 */
public record HistoryFilter(
        Collection<String> codes,
        boolean successOnly,
        Instant since,
        Instant until,
        String author,
        String entity,
        String entityId) {

    /** The value standing for the application's own work: lines written off any request. */
    public static final String SYSTEM_AUTHOR = "systeme";

    public HistoryFilter(Collection<String> codes, boolean successOnly, Instant since, Instant until) {
        this(codes, successOnly, since, until, null);
    }

    public HistoryFilter(Collection<String> codes, boolean successOnly, Instant since, Instant until, String author) {
        this(codes, successOnly, since, until, author, null, null);
    }

    /** Every line, whenever. */
    public static final HistoryFilter ALL = new HistoryFilter(null, false, null, null, null);

    public HistoryFilter {
        codes = codes == null ? null : Set.copyOf(codes);
    }
}
