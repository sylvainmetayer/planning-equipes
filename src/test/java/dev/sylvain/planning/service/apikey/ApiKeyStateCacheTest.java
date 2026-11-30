package dev.sylvain.planning.service.apikey;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/** The cache of the keys is never served from a read that a revocation overtook; no container, the database is faked. */
class ApiKeyStateCacheTest {

    private static <T> T stub(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Object value = answer.apply(method.getName(), args);
            if (value != null || !method.getReturnType().isPrimitive()) {
                return value;
            }
            return method.getReturnType() == boolean.class ? Boolean.FALSE : (Object) 0;
        }));
    }

    @Test
    void aLoadOvertakenByARevocationIsNotServedAgain() {
        AtomicInteger loads = new AtomicInteger();
        ApiKeyService[] service = new ApiKeyService[1];
        DataSource dataSource = stub(DataSource.class, (name, args) -> {
            if (loads.incrementAndGet() == 1) {
                // A revocation lands while the first read is under way.
                service[0].invalidate();
            }
            return stub(
                    Connection.class,
                    (n, a) -> "prepareStatement".equals(n)
                            ? stub(
                                    PreparedStatement.class,
                                    (n2, a2) ->
                                            "executeQuery".equals(n2) ? stub(ResultSet.class, (n3, a3) -> null) : null)
                            : null);
        });
        service[0] = new ApiKeyService(dataSource, null, null, false);

        service[0].authenticate("k1");
        assertThat(loads).hasValue(1);

        service[0].authenticate("k2");
        assertThat(loads).as("the overtaken read was not kept").hasValue(2);

        service[0].authenticate("k3");
        assertThat(loads).as("the fresh read is kept").hasValue(2);
    }
}
