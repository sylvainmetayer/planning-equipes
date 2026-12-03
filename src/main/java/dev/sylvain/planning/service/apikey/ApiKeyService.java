package dev.sylvain.planning.service.apikey;

import dev.sylvain.planning.config.ConfigApiKeys;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.SlidingWindowCounter;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.Habilitation;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.demo.RefusedOnDemoInstance;
import dev.sylvain.planning.service.edition.EditionService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jboss.logging.Logger;

/**
 * The named API keys of the instance (ADR 0136): a name, a role (lecteur or organisateur), the editions it
 * sees, an optional expiry — valid on {@code /api} and on {@code /mcp}.
 *
 * <p><b>A key is a restricted identity, not a second authorisation logic.</b> {@link #account} turns a key into
 * the {@link Compte} an account holding the same rights would be, so {@code LecteurFilter}, the edition scoping
 * of {@code EditionContext}, {@code InstanceOnlyFilter} and the MCP interceptors treat it as the lecteur or the
 * organiser it stands for, and a key is never an administrator.</p>
 *
 * <p>Only the SHA-256 of a value is stored; the value is shown once, in the answer of {@link #create} and
 * {@link #rotate}. The state authentication needs is kept in memory and dropped on every write — one instance,
 * as for {@code McpKeyService} — so a revocation is effective on the next request. A key that is unknown,
 * expired, revoked or out of scope is refused the same way: the caller cannot tell them apart.</p>
 *
 * <p>Plain JDBC, instance-wide, not routed through {@code JdbcEditionScope}, like {@code webhook}.</p>
 */
@ApplicationScoped
public class ApiKeyService {

    private static final Logger LOG = Logger.getLogger(ApiKeyService.class);

    /** The longest overlap an administrator can leave the old value of a rotated key: a week. */
    public static final long MAX_OVERLAP_MINUTES = 7L * 24 * 60;

    static final int NAME_MAX = 100;

    /** The principal of an identity a key opens, followed by the key's id. */
    public static final String PRINCIPAL_PREFIX = "cle:";

    /** Identity attribute carrying the {@link Resolved} key. */
    public static final String IDENTITY_ATTRIBUTE = "planning.cle-api";

    /** The last use and the last refusal are written once a minute at most, never on every request. */
    static final Duration WRITE_INTERVAL = Duration.ofMinutes(1);

    private static final int PREFIX_LENGTH = 8;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final DataSource dataSource;

    private final ConfigApiKeys config;

    private final EditionService editions;

    private final boolean demoInstance;

    /** Immutable once loaded; {@code null} means "read it again". */
    private final AtomicReference<Cached> state = new AtomicReference<>();

    /** A state with the generation it was read under: it is served only while that generation is the current one. */
    private record Cached(long generation, State state) {}

    /** Bumped by every invalidation: a load that started before a write does not store what it read. */
    private final AtomicLong generation = new AtomicLong();

    private final Map<String, Instant> lastWrite = new ConcurrentHashMap<>();

    private final SlidingWindowCounter requests = SlidingWindowCounter.bounded(1_000);

    @Inject
    public ApiKeyService(
            DataSource dataSource,
            ConfigApiKeys config,
            EditionService editions,
            @ConfigProperty(name = "planning.demo-instance", defaultValue = "false") boolean demoInstance) {
        this.dataSource = dataSource;
        this.config = config;
        this.editions = editions;
        this.demoInstance = demoInstance;
    }

    /** What a key is allowed to be: the two roles that are narrowed to editions, never an administrator. */
    public enum Role {
        LECTEUR(RoleHabilitation.LECTEUR),
        ORGANISATEUR(RoleHabilitation.ORGANISATEUR);

        final RoleHabilitation right;

        Role(RoleHabilitation right) {
            this.right = right;
        }

        /** The role name the security identity carries, as for an account's rights. */
        public String roleName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** What a request authenticated by a key carries. */
    public record Resolved(String id, String nom, Role role, Set<String> editions, Instant expireLe) {}

    /** What the screen shows of a key: never its value. */
    public record ApiKey(
            String id,
            String nom,
            String role,
            List<String> editions,
            String prefixe,
            Instant creeLe,
            @Schema(nullable = true) Instant expireLe,
            @Schema(nullable = true) Instant derniereUtilisationLe,
            @Schema(nullable = true) Instant dernierRefusLe,
            @Schema(nullable = true) Instant revoqueeLe,
            @Schema(nullable = true) Instant ancienneExpireLe,
            String statut) {}

    /** A key as created or rotated, with its value, in clear and once. */
    public record NewApiKey(ApiKey cle, String valeur) {}

    private record Entry(Resolved key, Instant validUntil, boolean revoked) {}

    private record State(Map<String, Entry> byFingerprint) {}

    // ---------------------------------------------------------------- authentication

    /**
     * The key {@code presented} stands for, when it opens something right now. Blocking: reads the state on
     * first use. A known key that is expired or revoked is refused like an unknown one, and noted in the log.
     */
    public Optional<Resolved> authenticate(String presented) {
        if (demoInstance || presented == null || presented.isEmpty()) {
            return Optional.empty();
        }
        Entry entry = state().byFingerprint.get(fingerprint(presented));
        if (entry == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        if (entry.revoked || (entry.validUntil != null && !entry.validUntil.isAfter(now))) {
            noteRefusal(entry.key);
            return Optional.empty();
        }
        stamp(STAMP_USE, entry.key.id, now);
        return Optional.of(entry.key);
    }

    /**
     * Whether {@code presented} is a key in force, from memory only — {@code false} while the state is not
     * loaded, so it never blocks: {@code McpRateLimiter} asks it on the event loop, to let a right key through an
     * address locked by somebody else's wrong ones. 256 random bits need no lock to keep them from being guessed.
     */
    public boolean isLive(String presented) {
        return live(presented).isPresent();
    }

    /**
     * Counts one request against the ceiling of the key {@code presented}, when it is a key in force; an unknown
     * value is counted by nobody here (the per-address guards own it). From memory only, like {@link #isLive}.
     */
    // shortcut: the first request after a write (the state is then dropped) is not counted, since this runs on the
    // event loop and may not read the database; upgrade only if a per-key ceiling must be exact to the request.
    public Optional<RateLimitVerdict> useRate(String presented) {
        if (config.maxRequests() <= 0) {
            return Optional.empty();
        }
        return live(presented).map(key -> requests.use(key.id, config.maxRequests(), config.window()));
    }

    private Optional<Resolved> live(String presented) {
        State current = cached();
        if (demoInstance || current == null || presented == null || presented.isEmpty()) {
            return Optional.empty();
        }
        Entry entry = current.byFingerprint.get(fingerprint(presented));
        return entry != null && !entry.revoked && (entry.validUntil == null || entry.validUntil.isAfter(Instant.now()))
                ? Optional.of(entry.key)
                : Optional.empty();
    }

    /**
     * The account a key stands for: the rights of a lecteur or an organiser on the editions of its scope, so the
     * code that narrows an account reads a key the same way. Never an administrator.
     */
    public static Compte account(Resolved key) {
        List<Habilitation> rights = key.editions.stream()
                .map(edition -> new Habilitation(
                        key.id + ":" + edition,
                        key.role.right,
                        edition,
                        key.expireLe,
                        null,
                        null,
                        null,
                        null,
                        List.of()))
                .toList();
        return new Compte(
                PRINCIPAL_PREFIX + key.id,
                PRINCIPAL_PREFIX + key.id,
                key.nom,
                Instant.EPOCH,
                null,
                null,
                null,
                rights,
                false,
                false);
    }

    // ---------------------------------------------------------------- the screen

    /** Every key ever made, newest first: revoked ones stay, so the journal can still say which one acted. */
    public List<ApiKey> list() {
        Map<String, List<String>> scopes = new HashMap<>();
        List<ApiKey> keys = new ArrayList<>();
        try (Connection connection = dataSource.getConnection()) {
            try (BoundStatement ps = BoundStatement.prepare(
                            connection, "SELECT cle_id, edition_id FROM cle_api_edition ORDER BY 2");
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    scopes.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                            .add(rs.getString(2));
                }
            }
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                            SELECT id, nom, role, prefixe, cree_le, expire_le, derniere_utilisation_le,
                                   dernier_refus_le, revoquee_le, precedente_expire_le
                            FROM cle_api ORDER BY cree_le DESC, id""");
                    ResultSet rs = ps.executeQuery()) {
                Instant now = Instant.now();
                while (rs.next()) {
                    keys.add(row(rs, scopes.getOrDefault(rs.getString("id"), List.of()), now));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the API keys", e);
        }
        return keys;
    }

    private static ApiKey row(ResultSet rs, List<String> editions, Instant now) throws SQLException {
        Instant expiry = instant(rs, "expire_le");
        Instant revoked = instant(rs, "revoquee_le");
        Instant previous = instant(rs, "precedente_expire_le");
        String status = revoked != null ? "REVOQUEE" : expiry != null && !expiry.isAfter(now) ? "EXPIREE" : "ACTIVE";
        return new ApiKey(
                rs.getString("id"),
                rs.getString("nom"),
                rs.getString("role"),
                editions,
                rs.getString("prefixe"),
                instant(rs, "cree_le"),
                expiry,
                instant(rs, "derniere_utilisation_le"),
                instant(rs, "dernier_refus_le"),
                revoked,
                previous != null && previous.isAfter(now) ? previous : null,
                status);
    }

    // ---------------------------------------------------------------- writes

    /** Makes a key. {@code expireLe} is optional; the editions are those the key will see, at least one. */
    @RefusedOnDemoInstance("aucune clé d'API ne s'y crée.")
    public synchronized NewApiKey create(String nom, String role, List<String> editionIds, Instant expireLe) {
        String name = nom == null ? "" : nom.trim();
        if (name.isEmpty() || name.length() > NAME_MAX) {
            throw new BusinessError.Invalid("Le nom d'une clé est obligatoire (" + NAME_MAX + " caractères au plus).");
        }
        Role parsed = parseRole(role);
        Set<String> scope = checkedScope(editionIds);
        Instant now = Instant.now();
        if (expireLe != null && !expireLe.isAfter(now)) {
            throw new BusinessError.Invalid("La date d'expiration d'une clé doit être dans le futur.");
        }
        if (inForce() >= config.maxKeys()) {
            throw new BusinessError.Conflict("Le plafond de " + config.maxKeys()
                    + " clés en vigueur est atteint : révoquez-en une avant d'en créer une autre.");
        }
        String id = UUID.randomUUID().toString();
        String value = newValue();
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (BoundStatement ps = BoundStatement.prepare(connection, """
                        INSERT INTO cle_api (id, nom, role, prefixe, empreinte, cree_le, expire_le)
                        VALUES (?, ?, ?, ?, ?, ?, ?)""")) {
                    ps.setString(id);
                    ps.setString(name);
                    ps.setString(parsed.name());
                    ps.setString(value.substring(0, PREFIX_LENGTH));
                    ps.setString(fingerprint(value));
                    ps.setTimestamp(Timestamp.from(now));
                    ps.setTimestamp(expireLe == null ? null : Timestamp.from(expireLe));
                    ps.executeUpdate();
                }
                try (BoundStatement ps = BoundStatement.prepare(
                        connection, "INSERT INTO cle_api_edition (cle_id, edition_id) VALUES (?, ?)")) {
                    for (String edition : scope) {
                        ps.setString(id);
                        ps.setString(edition);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to create an API key", e);
        } finally {
            invalidate();
        }
        return new NewApiKey(find(id), value);
    }

    /**
     * Gives a key a new value, shown once; the previous value keeps working for {@code overlapMinutes} (zero:
     * it stops at once).
     */
    @RefusedOnDemoInstance("aucune clé d'API ne s'y renouvelle.")
    public synchronized NewApiKey rotate(String id, long overlapMinutes) {
        if (overlapMinutes < 0 || overlapMinutes > MAX_OVERLAP_MINUTES) {
            throw new BusinessError.Invalid(
                    "Le recouvrement doit être compris entre 0 et " + MAX_OVERLAP_MINUTES + " minutes.");
        }
        ApiKey key = find(id);
        if (!key.statut().equals("ACTIVE")) {
            throw new BusinessError.Conflict(
                    "Cette clé est " + (key.revoqueeLe() != null ? "révoquée" : "expirée") + " : créez-en une autre.");
        }
        String value = newValue();
        Instant limit = Instant.now().plus(Duration.ofMinutes(overlapMinutes));
        try (Connection connection = dataSource.getConnection()) {
            String current;
            try (BoundStatement ps = BoundStatement.prepare(connection, "SELECT empreinte FROM cle_api WHERE id = ?")) {
                ps.setString(id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    current = rs.getString(1);
                }
            }
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    UPDATE cle_api SET prefixe = ?, empreinte = ?, empreinte_precedente = ?, precedente_expire_le = ?
                    WHERE id = ?""")) {
                ps.setString(value.substring(0, PREFIX_LENGTH));
                ps.setString(fingerprint(value));
                ps.setString(overlapMinutes > 0 ? current : null);
                ps.setTimestamp(overlapMinutes > 0 ? Timestamp.from(limit) : null);
                ps.setString(id);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to rotate an API key", e);
        } finally {
            invalidate();
        }
        return new NewApiKey(find(id), value);
    }

    /** Revokes a key: effective on the next request, and the row stays. Revoking twice is not an error. */
    public synchronized ApiKey revoke(String id) {
        find(id);
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(
                        connection, "UPDATE cle_api SET revoquee_le = COALESCE(revoquee_le, ?) WHERE id = ?")) {
            ps.setTimestamp(Timestamp.from(Instant.now()));
            ps.setString(id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to revoke an API key", e);
        } finally {
            invalidate();
        }
        return find(id);
    }

    /** An edition is gone: the keys no longer list it in their scope. */
    public synchronized void withdrawForEdition(String editionId) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM cle_api_edition WHERE edition_id = ?")) {
            ps.setString(editionId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to withdraw an edition from the API keys", e);
        } finally {
            invalidate();
        }
    }

    /** Forgets what was read, for a test (or an operator's SQL repair) that rewrites the tables behind the service. */
    public void invalidate() {
        generation.incrementAndGet();
        state.set(null);
        lastWrite.clear();
    }

    // ---------------------------------------------------------------- internals

    private ApiKey find(String id) {
        return list().stream()
                .filter(key -> key.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Clé d'API inconnue : " + id));
    }

    private long inForce() {
        return list().stream().filter(key -> key.statut().equals("ACTIVE")).count();
    }

    private static Role parseRole(String role) {
        try {
            return Role.valueOf(role == null ? "" : role.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessError.Invalid("Le rôle d'une clé est « LECTEUR » ou « ORGANISATEUR ».");
        }
    }

    /** At least one edition, every one of them existing: a key never says « all » by being left empty. */
    private Set<String> checkedScope(List<String> ids) {
        Set<String> wanted = new TreeSet<>();
        if (ids != null) {
            ids.stream()
                    .filter(id -> id != null && !id.isBlank())
                    .map(String::trim)
                    .forEach(wanted::add);
        }
        if (wanted.isEmpty()) {
            throw new BusinessError.Invalid("Une clé voit au moins une édition : choisissez-en.");
        }
        Set<String> known = new TreeSet<>();
        editions.listEditions().stream().map(Edition::getId).forEach(known::add);
        for (String id : wanted) {
            if (!known.contains(id)) {
                throw new BusinessError.Invalid("Édition inconnue : « " + id + " ».");
            }
        }
        return wanted;
    }

    private static String newValue() {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return "apk_" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static final String STAMP_USE = "UPDATE cle_api SET derniere_utilisation_le = ? WHERE id = ?";

    private static final String STAMP_REFUSAL = "UPDATE cle_api SET dernier_refus_le = ? WHERE id = ?";

    /** Runs {@code sql} (one of the two stamps) for the key, once a minute at most per statement (the first time at once). */
    private void stamp(String sql, String id, Instant now) {
        String slot = id + "|" + sql;
        Instant last = lastWrite.get(slot);
        if (last != null && last.plus(WRITE_INTERVAL).isAfter(now)) {
            return;
        }
        lastWrite.put(slot, now);
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, sql)) {
            ps.setTimestamp(Timestamp.from(now));
            ps.setString(id);
            ps.executeUpdate();
        } catch (SQLException e) {
            LOG.warnf("The use of an API key could not be recorded: %s", e.getMessage());
        }
    }

    /** A key that exists but may not open anything any more: its id and name go to the log, never its value. */
    private void noteRefusal(Resolved key) {
        Instant now = Instant.now();
        Instant last = lastWrite.get(key.id + "|" + STAMP_REFUSAL);
        if (last == null || !last.plus(WRITE_INTERVAL).isAfter(now)) {
            LOG.warnf("API key refused (expired or revoked): id=%s name=%s", key.id, key.nom);
        }
        stamp(STAMP_REFUSAL, key.id, now);
    }

    /** The loaded state, only while no write happened since it was read; {@code null} otherwise. */
    private State cached() {
        Cached held = state.get();
        return held != null && held.generation == generation.get() ? held.state : null;
    }

    private State state() {
        State current = cached();
        if (current == null) {
            long seen = generation.get();
            current = load();
            // Stored under the generation it was read in: a revocation between the read and the store leaves an
            // entry no reader will serve, whatever the order of the two.
            state.set(new Cached(seen, current));
        }
        return current;
    }

    private State load() {
        Map<String, Set<String>> scopes = new HashMap<>();
        Map<String, Entry> rows = new LinkedHashMap<>();
        try (Connection connection = dataSource.getConnection()) {
            try (BoundStatement ps =
                            BoundStatement.prepare(connection, "SELECT cle_id, edition_id FROM cle_api_edition");
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    scopes.computeIfAbsent(rs.getString(1), k -> new TreeSet<>())
                            .add(rs.getString(2));
                }
            }
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                            SELECT id, nom, role, empreinte, empreinte_precedente, precedente_expire_le, expire_le,
                                   revoquee_le
                            FROM cle_api""");
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Instant expiry = instant(rs, "expire_le");
                    Resolved key = new Resolved(
                            rs.getString("id"),
                            rs.getString("nom"),
                            Role.valueOf(rs.getString("role")),
                            Set.copyOf(scopes.getOrDefault(rs.getString("id"), Set.of())),
                            expiry);
                    boolean revoked = instant(rs, "revoquee_le") != null;
                    rows.put(rs.getString("empreinte"), new Entry(key, expiry, revoked));
                    String previous = rs.getString("empreinte_precedente");
                    if (previous != null) {
                        Instant until = instant(rs, "precedente_expire_le");
                        // Never later than the key's own expiry.
                        rows.put(
                                previous,
                                new Entry(key, expiry != null && expiry.isBefore(until) ? expiry : until, revoked));
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the API keys", e);
        }
        return new State(Map.copyOf(rows));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static String fingerprint(String key) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
