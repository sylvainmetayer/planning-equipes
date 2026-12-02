package dev.sylvain.planning.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The last result of a costly read of an edition — the coherence checklist,
 * the feasibility check — kept while nothing it was computed from has moved.
 *
 * <p><b>Why not the referential marker.</b> {@link ReferenceDataChangeTracker}
 * is moved by hand, after each referential write, by the services that
 * remember to: the plan's seats, the simulated clock and every write outside
 * those services leave it where it was, and a result keyed on it would be
 * served stale after any of them. The key here is the database's own
 * <b>snapshot</b> ({@code pg_current_snapshot()}): the transactions finished
 * and those still running when it is read. Two equal snapshots see exactly the
 * same committed rows, and any transaction that writes anything changes the
 * next one — so a write, whoever makes it and through whatever path, is seen on
 * the next read with no call to remember. Writes the result does not depend on
 * (another edition, the journal) invalidate too: coarser, never wrong.</p>
 *
 * <p>The state is read <b>before</b> anything the result is computed from, so
 * a result is never older than the state it is filed under; a write landing in
 * between only files a fresher result under an older state, which the next
 * reader, holding a newer state, does not match. What the database does not
 * hold — the real date, an analysis kept in memory — the caller adds to the
 * key. A result that depends on the caller (a read-only account sees fewer
 * lines) is cached in its full form and narrowed on each read.</p>
 *
 * <p>In memory, one entry per edition and kind, the latest only: a restart
 * starts empty and recomputes, so nothing survives it to be wrong. The
 * application is a single instance; a second one would keep its own entries,
 * each still keyed on the one database, so still never stale.</p>
 */
@ApplicationScoped
public class EditionReadCache {

    private final EditionContext editionContext;

    private final JdbcEditionScope scope;

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Inject
    public EditionReadCache(EditionContext editionContext, JdbcEditionScope scope) {
        this.editionContext = editionContext;
        this.scope = scope;
    }

    /** What the database shows right now; read it before reading anything a cached result is built from. */
    public record State(String snapshot) {}

    private record Key(State state, Object rest) {}

    private record Entry(Key key, Object value) {}

    /** The database's state now: one query, no table read. */
    public State state() {
        return scope.read("Failed to read the database snapshot", connection -> {
            try (PreparedStatement ps = connection.prepareStatement("SELECT pg_current_snapshot()::text");
                    ResultSet rs = ps.executeQuery()) {
                rs.next();
                return new State(rs.getString(1));
            }
        });
    }

    /**
     * The result of {@code kind} for the current edition: the one kept if it
     * was filed under the same state and the same {@code rest}, else computed
     * now and kept in its place.
     *
     * @param state taken before {@code compute} reads anything
     * @param rest  what else the result depends on that the database does not
     *              hold, compared with {@code equals}; {@code null} for nothing
     */
    @SuppressWarnings("unchecked")
    public <T> T get(String kind, State state, Object rest, Supplier<T> compute) {
        String slot = editionContext.editionIdCourant() + '|' + kind;
        Key key = new Key(state, rest);
        Entry kept = entries.get(slot);
        if (kept != null && kept.key().equals(key)) {
            return (T) kept.value();
        }
        T value = compute.get();
        entries.put(slot, new Entry(key, value));
        return value;
    }

    /** Wraps an in-memory object so a key compares it by identity, never by its (deep) value. */
    public static Object identity(Object object) {
        return new Identity(object);
    }

    private record Identity(Object object) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Identity that && that.object == object;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(object);
        }
    }
}
