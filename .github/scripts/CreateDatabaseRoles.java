/*
 * Creates, on a fresh database, the limited account the application connects
 * with since 7.0 (V194): the group role the migration grants to, then a login
 * member of it. For a CI job that runs the jar beside a PostgreSQL service with
 * no psql at hand (the Playwright container of e2e-suite.yml); the compose
 * stacks do the same in their db-roles service, the other jobs by docker exec.
 *
 *   java -cp <pgjdbc.jar> .github/scripts/CreateDatabaseRoles.java \
 *     <jdbc-url> <owner> <owner-password> <app-login> <app-password>
 */
import java.sql.DriverManager;

void main(String[] args) throws Exception {
    try (var connection = DriverManager.getConnection(args[0], args[1], args[2]);
            var statement = connection.createStatement();
            // DDL takes no bind parameter: PostgreSQL quotes the name and the password itself.
            var login = connection.prepareStatement(
                    "SELECT format('CREATE ROLE %I LOGIN PASSWORD %L IN ROLE planning_application', ?, ?)")) {
        statement.execute("CREATE ROLE planning_application NOLOGIN");
        login.setString(1, args[3]);
        login.setString(2, args[4]);
        try (var sql = login.executeQuery()) {
            sql.next();
            statement.execute(sql.getString(1));
        }
    }
}
