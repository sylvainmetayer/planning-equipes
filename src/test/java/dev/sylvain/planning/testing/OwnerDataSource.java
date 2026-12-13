package dev.sylvain.planning.testing;

import dev.sylvain.planning.service.OwnerDatabase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * The test fixtures' door to the database, as the <b>owner</b> account: it sees
 * every edition at once, which the application's own connection, narrowed by
 * the row policies of V194, never does. A test that seeds or cleans rows, or
 * reads back what the application wrote across editions, injects this where it
 * once injected the application's {@code DataSource}. {@link OwnerSql} is the
 * statement-level helper over the same account.
 */
@ApplicationScoped
public class OwnerDataSource {

    private final OwnerDatabase owner;

    @Inject
    public OwnerDataSource(OwnerDatabase owner) {
        this.owner = owner;
    }

    /** A new owner connection; the caller closes it. */
    public Connection getConnection() throws SQLException {
        return owner.open();
    }
}
