package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.schema.DatabaseBarrierGuard;
import dev.sylvain.planning.testing.OwnerSql;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * What the migrations leave in the catalogs, read back: the net under « a new
 * business table is not done without its row policy ». The pure source scans
 * live in {@code IsolationEditionStructurelleTest} and
 * {@code OwnerDatabaseStructuralTest}; this one needs the schema, which a
 * {@code @QuarkusTest} has.
 */
@QuarkusTest
class CloisonnementBaseStructuralTest {

    @Inject
    OwnerSql owner;

    @Test
    void everyBusinessTableHoldsItsPolicyAndNoneIsForced() {
        List<Map<String, Object>> rows = owner.rows("""
                SELECT c.relname, c.relrowsecurity, c.relforcerowsecurity,
                       (SELECT count(*) FROM pg_policy p WHERE p.polrelid = c.oid AND p.polname = 'edition_courante')
                           AS policies
                FROM pg_class c WHERE c.relkind = 'r' AND c.relnamespace = 'public'::regnamespace""");

        Set<String> unprotected = new TreeSet<>();
        for (Map<String, Object> row : rows) {
            String table = (String) row.get("relname");
            boolean protectedTable =
                    (Boolean) row.get("relrowsecurity") && ((Number) row.get("policies")).intValue() == 1;
            if (IsolationEditionStructurelleTest.TABLES_METIER.contains(table) && !protectedTable) {
                unprotected.add(table);
            }
            assertThat((Boolean) row.get("relforcerowsecurity"))
                    .as("FORCE ROW LEVEL SECURITY on %s would blind the migrations and the cascade", table)
                    .isFalse();
        }

        assertThat(unprotected)
                .as("tables métier sans ENABLE ROW LEVEL SECURITY + politique edition_courante (V194)")
                .isEmpty();
        Set<String> existing =
                rows.stream().map(row -> (String) row.get("relname")).collect(Collectors.toSet());
        assertThat(existing).containsAll(IsolationEditionStructurelleTest.TABLES_METIER);
    }

    @Test
    void everyTableCarryingAnEditionIdIsBusinessOrArguedAsAnInstanceTable() {
        List<Map<String, Object>> rows = owner.rows("""
                SELECT c.relname FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid
                WHERE c.relkind = 'r' AND c.relnamespace = 'public'::regnamespace
                  AND a.attname = 'edition_id' AND NOT a.attisdropped""");
        Set<String> withEditionId =
                rows.stream().map(row -> (String) row.get("relname")).collect(Collectors.toCollection(TreeSet::new));

        Set<String> neither = new TreeSet<>(withEditionId);
        neither.removeAll(IsolationEditionStructurelleTest.TABLES_METIER);
        neither.removeAll(DatabaseBarrierGuard.INSTANCE_TABLES_WITH_EDITION_ID);
        assertThat(neither)
                .as("une table à edition_id doit rejoindre TABLES_METIER (avec sa politique, V194 ou une"
                        + " migration à elle) ou DatabaseBarrierGuard.INSTANCE_TABLES_WITH_EDITION_ID, argumentée")
                .isEmpty();
        assertThat(IsolationEditionStructurelleTest.TABLES_HORS_EDITION)
                .as("une table d'instance à edition_id est aussi dans TABLES_HORS_EDITION")
                .containsAll(DatabaseBarrierGuard.INSTANCE_TABLES_WITH_EDITION_ID);
        assertThat(withEditionId).containsAll(DatabaseBarrierGuard.INSTANCE_TABLES_WITH_EDITION_ID);
    }

    /**
     * The only passes over the barrier are the three token lookups, each of
     * which answers the edition and an id and nothing else, and none of which
     * the world may call.
     */
    @Test
    void theOnlySecurityDefinerFunctionsAreTheThreeTokenLookups() {
        List<Map<String, Object>> rows = owner.rows("""
                SELECT p.proname,
                       has_function_privilege('public', p.oid, 'EXECUTE') AS public_can,
                       has_function_privilege('planning_application', p.oid, 'EXECUTE') AS group_can
                FROM pg_proc p
                WHERE p.prosecdef AND p.pronamespace = 'public'::regnamespace""");

        assertThat(rows.stream().map(row -> (String) row.get("proname")))
                .containsExactlyInAnyOrder("resoudre_jeton_espace", "resoudre_jeton_abonnement", "resoudre_lien_mural");
        assertThat(rows).allSatisfy(row -> {
            assertThat((Boolean) row.get("public_can")).isFalse();
            assertThat((Boolean) row.get("group_can")).isTrue();
        });
    }
}
