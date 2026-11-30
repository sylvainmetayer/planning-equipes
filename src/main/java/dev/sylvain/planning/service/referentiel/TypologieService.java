package dev.sylvain.planning.service.referentiel;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.IdGenerator;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The {@code typologie} referential — the vocabulary every other referential
 * points at. Stand competences, animateur competences and animateur wishes are
 * all typologie ids, which is why {@link #validateIds} lives here rather than
 * being copied into each of them: an unknown id is one message, written once.
 */
@ApplicationScoped
public class TypologieService implements TypologieLibelles {

    /** How a refused code names the game category it would have collided with. */
    private static final String THE_TYPOLOGIE = "la typologie";

    private final TypologieRepository repository;

    private final ReferenceDataChangeTracker changeTracker;

    private final IdGenerator ids;

    private final JdbcEditionScope scope;

    private final GelReferentielService gel;

    @Inject
    public TypologieService(
            TypologieRepository repository,
            ReferenceDataChangeTracker changeTracker,
            IdGenerator ids,
            JdbcEditionScope scope,
            GelReferentielService gel) {
        this.repository = repository;
        this.changeTracker = changeTracker;
        this.ids = ids;
        this.scope = scope;
        this.gel = gel;
    }

    public List<TypologieItem> list() {
        return repository.listTypologies();
    }

    /**
     * The whole vocabulary in one read, for the documents that print labels
     * where the domain holds ids — one query per document rather than one per
     * typologie met along the way.
     */
    @Override
    public Map<String, String> labelsById() {
        return repository.listTypologies().stream()
                .collect(Collectors.toMap(
                        TypologieItem::id, TypologieItem::label, (premier, doublon) -> premier, LinkedHashMap::new));
    }

    /**
     * Creates the typologie under an id the application draws (ADR 0050): an
     * id the caller sent is ignored — it is what the returned item carries
     * that designates the new row.
     */
    @RefusedWhileFrozen(ReferentialFamily.TYPOLOGIES_EMPLACEMENTS)
    public TypologieItem create(TypologieItem typologie) {
        TypologieItem cree = scope.writeAndReturn(
                "Failed to create typology " + typologie.label(), connection -> create(connection, typologie));
        changeTracker.markModified();
        return cree;
    }

    /**
     * {@link #create(TypologieItem)} inside a caller's transaction: written
     * with the rest, or not at all. The caller marks the referential modified
     * once its transaction is committed — marking it here would survive a
     * rollback, and the Solveur screen would announce data that never changed.
     */
    @RefusedWhileFrozen(ReferentialFamily.TYPOLOGIES_EMPLACEMENTS)
    TypologieItem create(Connection connection, TypologieItem typologie) throws SQLException {
        String code = Codes.normalise(typologie.code(), IdGenerator.Kind.TYPOLOGIE);
        Codes.refuseTaken(code, repository.idByCode(connection, code), null, THE_TYPOLOGIE);
        return repository.saveTypologie(
                connection,
                new TypologieItem(
                        ids.next(connection, IdGenerator.Kind.TYPOLOGIE),
                        code,
                        typologie.label(),
                        typologie.polyvalent(),
                        typologie.maxCreneauxParAnimateur(),
                        typologie.description(),
                        null),
                true);
    }

    /**
     * The write of an import: the row the file designates when it carries an
     * id the edition knows, a new one otherwise. No precondition — a file
     * replaces a referential, it does not edit a fiche.
     *
     * <p>A new row keeps an id of the typologie shape it arrives with: the
     * scenario import has already decided it (kept from the file, or drawn —
     * see {@code ScenarioIdRemap}), and drawing another would both lose the
     * file's id and, for a typologie without a code, make every re-import of
     * the same file create it once more. Any other id is a creation.</p>
     */
    @RefusedWhileFrozen(ReferentialFamily.TYPOLOGIES_EMPLACEMENTS)
    public TypologieItem importer(TypologieItem typologie) {
        boolean existe = typologie.id() != null && repository.typologieExists(typologie.id());
        if (!existe && !IdGenerator.Kind.TYPOLOGIE.hasGeneratedShape(typologie.id())) {
            return create(typologie);
        }
        if (!existe) {
            // Never lower, so a no-op for an id the remap drew; for one it
            // kept, the counter was raised already — belt and braces.
            ids.raise(IdGenerator.Kind.TYPOLOGIE, IdGenerator.numberOf(IdGenerator.Kind.TYPOLOGIE, typologie.id()));
        }
        String code = Codes.normalise(typologie.code(), IdGenerator.Kind.TYPOLOGIE);
        Codes.refuseTaken(code, repository.idByCode(code), typologie.id(), THE_TYPOLOGIE);
        TypologieItem ecrite = repository.saveTypologie(
                new TypologieItem(
                        typologie.id(),
                        code,
                        typologie.label(),
                        typologie.polyvalent(),
                        typologie.maxCreneauxParAnimateur(),
                        typologie.description(),
                        null),
                false);
        changeTracker.markModified();
        return ecrite;
    }

    /**
     * Saves the game category as edited. Under a
     * {@link ReferentialFamily#TYPOLOGIES_EMPLACEMENTS} freeze, refused only
     * when the cap or the polyvalent flag moves — a label or a note stays
     * open (ADR 0052).
     */
    public TypologieItem update(String id, TypologieItem typologie) {
        if (!repository.typologieExists(id)) {
            throw new BusinessError.NotFound("Typologie inconnue : " + id);
        }
        String code = Codes.normalise(typologie.code(), IdGenerator.Kind.TYPOLOGIE);
        Codes.refuseTaken(code, repository.idByCode(code), id, THE_TYPOLOGIE);
        gel.refuseIfFrozen(
                ReferentialFamily.TYPOLOGIES_EMPLACEMENTS,
                () -> GelReferentielService.changesFrozenTypologieFields(stored(id), typologie));
        TypologieItem misAJour = repository.saveTypologie(
                new TypologieItem(
                        id,
                        code,
                        typologie.label(),
                        typologie.polyvalent(),
                        typologie.maxCreneauxParAnimateur(),
                        typologie.description(),
                        typologie.modifieLe()),
                false);
        changeTracker.markModified();
        return misAJour;
    }

    /** Id of the typologie carrying {@code code}, {@code null} when none does. */
    public String idByCode(String code) {
        return repository.idByCode(code);
    }

    /**
     * The row as stored — the before-image a freeze compares an edit against,
     * read only under that freeze. The whole list, a few dozen rows: an edition
     * has no more game categories than that, and no bulk edit writes them.
     */
    private TypologieItem stored(String id) {
        return repository.listTypologies().stream()
                .filter(item -> item.id().equals(id))
                .findFirst()
                .orElse(null);
    }

    @RefusedWhileFrozen(ReferentialFamily.TYPOLOGIES_EMPLACEMENTS)
    public void delete(String id) {
        if (repository.typologieInUse(id)) {
            String libelle = repository.listTypologies().stream()
                    .filter(typologie -> typologie.id().equals(id))
                    .map(typologie -> "« " + typologie.label() + " »")
                    .findFirst()
                    .orElse(id);
            throw new BusinessError.Invalid(
                    "Typologie " + libelle + " utilisée par au moins un stand ou animateur — retirez-la d'abord");
        }
        repository.deleteTypologie(id);
        changeTracker.markModified();
    }

    /**
     * Id of the typologie flagged polyvalent, if any. Animateurs holding it are the
     * versatile profiles the solver may dispatch on any stand.
     */
    public Optional<String> polyvalent() {
        return repository.findTypologiePolyvalent();
    }

    /**
     * The typologies a write names, as ids: each value is an id of the
     * referential or the code of one — codes and ids never overlap (see
     * {@link Codes#normalise(String, IdGenerator.Kind)}) — and a value that is
     * neither is left as written, for {@link #validateIds} to refuse by name.
     * What lets a REST or MCP caller say « STRATEGIE » rather than look its id up.
     */
    public Set<String> resolveIds(Set<String> valeurs) {
        if (valeurs == null || valeurs.isEmpty()) {
            return valeurs;
        }
        return resolveIds(valeurs, idsByKey());
    }

    /**
     * The edition's typologies, each under its id and under its code, mapped
     * to its id — read once, for a caller resolving several lists (a whole
     * file, an animateur's competences and wishes).
     */
    public Map<String, String> idsByKey() {
        return byIdOrCode(repository.listTypologies());
    }

    /**
     * The id of every game category by its code, and by its label when no
     * other one shares it: how a spreadsheet names a category. Read by the CSV
     * imports only, which never read an id (ADR 0050, D7) — ids are drawn per
     * edition, so a file's {@code T3} would name another category elsewhere.
     */
    public Map<String, String> idsByCodeOrLabel() {
        List<TypologieItem> referentiel = repository.listTypologies();
        Map<String, String> parCle = new LinkedHashMap<>();
        referentiel.stream()
                .filter(typologie -> typologie.code() != null)
                .forEach(typologie -> parCle.put(typologie.code(), typologie.id()));
        Map<String, Long> occurrences =
                referentiel.stream().collect(Collectors.groupingBy(TypologieItem::label, Collectors.counting()));
        referentiel.stream()
                .filter(typologie -> typologie.label() != null && occurrences.get(typologie.label()) == 1)
                .forEach(typologie -> parCle.putIfAbsent(typologie.label(), typologie.id()));
        return parCle;
    }

    /** {@link #resolveIds(Set)} against an index {@link #idsByKey} already read. */
    public static Set<String> resolveIds(Collection<String> valeurs, Map<String, String> parCle) {
        if (valeurs == null) {
            return null;
        }
        return valeurs.stream()
                .map(valeur -> parCle.getOrDefault(valeur, valeur))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Same, for the keys of a competence map, against an index {@link #idsByKey} already read. */
    public static <V> Map<String, V> resolveKeys(Map<String, V> valeurs, Map<String, String> parCle) {
        if (valeurs == null) {
            return null;
        }
        Map<String, V> resolues = new LinkedHashMap<>();
        valeurs.forEach((cle, valeur) -> resolues.put(parCle.getOrDefault(cle, cle), valeur));
        return resolues;
    }

    private static Map<String, String> byIdOrCode(List<TypologieItem> referentiel) {
        Map<String, String> parCle = new HashMap<>();
        referentiel.forEach(typologie -> {
            if (typologie.code() != null) {
                parCle.put(typologie.code(), typologie.id());
            }
        });
        referentiel.forEach(typologie -> parCle.put(typologie.id(), typologie.id()));
        return parCle;
    }

    /**
     * Refuses ids the referential does not know. Reported all at once and
     * sorted: an import that names five unknown typologies should say so in
     * one message, not make the operator discover them one save at a time.
     */
    public void validateIds(Set<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        refuseEmptyId(ids);
        refuseUnknown(ids.stream()
                .filter(id -> !repository.typologieExists(id))
                .collect(Collectors.toCollection(TreeSet::new)));
    }

    /**
     * Same check inside a caller's transaction, where a typologie the same
     * unit of work has just created counts as known — on a fresh connection it
     * would not exist yet, and a stand created together with its typologies
     * would be refused for naming them.
     */
    public void validateIds(Connection connection, Set<String> ids) throws SQLException {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        refuseEmptyId(ids);
        Set<String> inconnues = new TreeSet<>();
        for (String id : ids) {
            if (!repository.typologieExists(connection, id)) {
                inconnues.add(id);
            }
        }
        refuseUnknown(inconnues);
    }

    /** A list naming no typologie at one of its places (a JSON {@code null}) is the caller's error, not a bug. */
    private static void refuseEmptyId(Set<String> ids) {
        if (ids.stream().anyMatch(java.util.Objects::isNull)) {
            throw new BusinessError.Invalid("Un identifiant de typologie est vide.");
        }
    }

    private static void refuseUnknown(Set<String> inconnues) {
        if (!inconnues.isEmpty()) {
            throw new BusinessError.Invalid(
                    "Typologie(s) inconnue(s) : " + inconnues + " — créez-les d'abord via /api/typologies");
        }
    }
}
