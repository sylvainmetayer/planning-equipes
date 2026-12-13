package dev.sylvain.planning.service;

import io.agroal.api.AgroalPoolInterceptor;
import io.agroal.pool.ConnectionHandler;
import io.agroal.pool.wrapper.ConnectionWrapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Binds the edition of the current thread to every connection the pool lends
 * ({@code app.edition_id}, read by the row policies of V194) — the single
 * point where the database learns which edition a statement is about, since
 * some thirty classes borrow connections of their own.
 *
 * <p>The edition is the one {@link EditionContext#editionIdIfAny()} gives, empty
 * when there is none: such a connection sees no row of any business table.
 * Nothing is reset when a connection goes back: the next borrower, whoever it
 * is, goes through this hook first and overwrites the value — on every borrow,
 * never skipped on what the hook believes the connection carries, since any
 * holder of the connection may have changed it in between.</p>
 *
 * <p>The active-edition fallback of {@link EditionContext} may itself borrow a
 * connection (it reads {@code edition}, which has no policy), re-entering this
 * hook: a thread-local flag cuts that loop, the inner connection being bound to
 * nothing.</p>
 *
 * <p><b>A failure here discards the connection.</b> When an interceptor throws,
 * Agroal 3.2.1 ({@code ConnectionPool.internalGetConnection}, the {@code catch}
 * after {@code fireOnConnectionAcquiredInterceptor}) only calls
 * {@code handler.release()}, a compare-and-set from checked-out to checked-in:
 * it neither returns the handler through {@code returnConnectionHandler} (so
 * {@code activeCount} is never decremented and no waiter is woken) nor removes
 * it. A connection the failed statement had already marked {@code FLUSH} (a
 * dead one, SQLState 08) fails that compare-and-set and stays in the pool for
 * good, a zombie occupying a slot: after a database outage the pool filled
 * with them and every borrow ended in an acquisition timeout. So the hook
 * does the return itself, flagged flush-only, which destroys the connection
 * and lets the pool refill; the caller gets the error and never a connection
 * whose edition is uncertain. It reaches the handler through Agroal's pool
 * classes, the only way to flush from inside an interceptor; the net is
 * {@code ConnexionsMortesTest}.</p>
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

    @Inject
    public EditionConnectionHook(EditionContext editionContext) {
        this.editionContext = editionContext;
    }

    @Override
    public void onConnectionAcquire(Connection connection) {
        try {
            bindEdition(connection);
        } catch (SQLException e) {
            discard(connection);
            throw new IllegalStateException("Failed to bind the edition to a pooled connection", e);
        } catch (RuntimeException | Error e) {
            discard(connection);
            throw e;
        }
    }

    private void bindEdition(Connection connection) throws SQLException {
        String wanted = "";
        if (RESOLVING.get() == null) {
            RESOLVING.set(Boolean.TRUE);
            try {
                wanted = editionContext.editionIdIfAny().orElse("");
            } finally {
                RESOLVING.remove();
            }
        }
        EditionSession.bind(connection, wanted, false);
    }

    /** Takes the connection out of the pool for good, whatever the caller does next. */
    private static void discard(Connection connection) {
        if (!(connection instanceof ConnectionWrapper wrapper)) {
            return;
        }
        ConnectionHandler handler = wrapper.getHandler();
        handler.setFlushOnly();
        try {
            // Inside a transaction the pool returns the handler at its completion, once.
            if (!handler.isEnlisted()) {
                handler.transactionEnd();
            }
        } catch (SQLException ignored) {
            // The handler is flagged flush-only: it cannot be lent again whatever happens here.
        }
    }
}
