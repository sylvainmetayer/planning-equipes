package dev.sylvain.planning.service;

import io.agroal.api.AgroalPoolInterceptor;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Binds the edition of the current thread to every connection the pool lends
 * ({@code app.edition_id}, read by the row policies of V194) — the single
 * point where the database learns which edition a statement is about, since
 * some thirty classes borrow connections of their own.
 *
 * <p>The edition is the one {@link EditionContext#editionIdIfAny()} gives, empty
 * when there is none: such a connection sees no row of any business table.
 * Nothing is reset when a connection goes back: the next borrower, whoever it
 * is, goes through this hook first and overwrites the value, and the hook skips
 * the round-trip only when the connection already carries the wanted one.</p>
 *
 * <p>The active-edition fallback of {@link EditionContext} may itself borrow a
 * connection (it reads {@code edition}, which has no policy), re-entering this
 * hook: a thread-local flag cuts that loop, the inner connection being bound to
 * nothing.</p>
 *
 * <p>A connection keeps the edition it was lent with: work that switches
 * edition through {@code executeIn} while holding a connection borrowed before
 * the switch keeps reading the previous edition. Borrow inside the switch.</p>
 */
@ApplicationScoped
public class EditionConnectionHook implements AgroalPoolInterceptor {

    /** Set while the edition is being resolved on this thread. */
    private static final ThreadLocal<Boolean> RESOLVING = new ThreadLocal<>();

    private final EditionContext editionContext;

    /** What each pooled connection currently carries; a weak key, so a closed connection leaves no trace. */
    private final Map<Connection, String> carried = Collections.synchronizedMap(new WeakHashMap<>());

    @Inject
    public EditionConnectionHook(EditionContext editionContext) {
        this.editionContext = editionContext;
    }

    @Override
    public void onConnectionAcquire(Connection connection) {
        String wanted = "";
        if (RESOLVING.get() == null) {
            RESOLVING.set(Boolean.TRUE);
            try {
                wanted = editionContext.editionIdIfAny().orElse("");
            } finally {
                RESOLVING.remove();
            }
        }
        if (wanted.equals(carried.get(connection))) {
            return;
        }
        try {
            EditionSession.bind(connection, wanted, false);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to bind the edition to a pooled connection", e);
        }
        carried.put(connection, wanted);
    }

    @Override
    public void onConnectionDestroy(Connection connection) {
        carried.remove(connection);
    }
}
