package dev.sylvain.planning.service;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

/**
 * A {@link PreparedStatement} whose placeholders are bound in the order they
 * are written, by a cursor instead of an index somebody counted.
 *
 * <p>Column order, number of {@code ?} and hand-copied indexes had to agree
 * with nothing checking them: a column inserted in the middle shifted every
 * binding after it, silently. Here each {@code setXxx} takes the next
 * placeholder, so the bindings read top to bottom like the SQL does, and
 * {@code BoundStatementStructuralTest} refuses a literal index anywhere in the
 * backend.</p>
 *
 * <p>{@link #addBatch} and every {@code execute} put the cursor back where the
 * statement was handed over — after the edition for a scoped one — so a
 * statement run once per row binds every row whole; what must stay bound
 * across rows is bound again.</p>
 */
public final class BoundStatement implements AutoCloseable {

    private final PreparedStatement ps;

    /** The placeholders already bound when the statement was handed over: the edition's, or none. */
    private final int base;

    private int last;

    /** How many placeholders the first run bound — every later run must bind as many, or none again. */
    private int bound = -1;

    private BoundStatement(PreparedStatement ps, int base) {
        this.ps = ps;
        this.base = base;
        this.last = base;
    }

    /** A statement that binds nothing by itself — for the tables outside any edition. */
    public static BoundStatement prepare(Connection connection, String sql) throws SQLException {
        return new BoundStatement(connection.prepareStatement(sql), 0);
    }

    /** {@link JdbcEditionScope#prepare} only: {@code first} goes to the first placeholder. */
    static BoundStatement prepare(Connection connection, String sql, String first) throws SQLException {
        BoundStatement statement = prepare(connection, sql);
        try {
            return statement.setString(first).rebased();
        } catch (SQLException | RuntimeException e) {
            statement.close();
            throw e;
        }
    }

    private BoundStatement rebased() {
        return new BoundStatement(ps, last);
    }

    public BoundStatement setString(String value) throws SQLException {
        ps.setString(++last, value);
        return this;
    }

    public BoundStatement setInt(int value) throws SQLException {
        ps.setInt(++last, value);
        return this;
    }

    public BoundStatement setLong(long value) throws SQLException {
        ps.setLong(++last, value);
        return this;
    }

    public BoundStatement setBoolean(boolean value) throws SQLException {
        ps.setBoolean(++last, value);
        return this;
    }

    public BoundStatement setTimestamp(Timestamp value) throws SQLException {
        ps.setTimestamp(++last, value);
        return this;
    }

    public BoundStatement setDate(Date value) throws SQLException {
        ps.setDate(++last, value);
        return this;
    }

    public BoundStatement setBigDecimal(BigDecimal value) throws SQLException {
        ps.setBigDecimal(++last, value);
        return this;
    }

    public BoundStatement setArray(Array value) throws SQLException {
        ps.setArray(++last, value);
        return this;
    }

    public BoundStatement setObject(Object value) throws SQLException {
        ps.setObject(++last, value);
        return this;
    }

    public BoundStatement setObject(Object value, int sqlType) throws SQLException {
        ps.setObject(++last, value, sqlType);
        return this;
    }

    public BoundStatement setNull(int sqlType) throws SQLException {
        ps.setNull(++last, sqlType);
        return this;
    }

    public ResultSet executeQuery() throws SQLException {
        rewind();
        return ps.executeQuery();
    }

    public int executeUpdate() throws SQLException {
        rewind();
        return ps.executeUpdate();
    }

    public boolean execute() throws SQLException {
        rewind();
        return ps.execute();
    }

    public void addBatch() throws SQLException {
        ps.addBatch();
        rewind();
    }

    public int[] executeBatch() throws SQLException {
        return ps.executeBatch();
    }

    /**
     * A row that binds fewer placeholders than the first one did has left a
     * value of the previous row in place and shifted its own: refused, since
     * the database would take it without a word.
     */
    private void rewind() {
        if (bound < 0) {
            bound = last;
        } else if (last != base && last != bound) {
            throw new IllegalStateException("A statement run again must bind every placeholder again: " + (last - base)
                    + " bound, " + (bound - base) + " the first time");
        }
        last = base;
    }

    @Override
    public void close() throws SQLException {
        ps.close();
    }
}
