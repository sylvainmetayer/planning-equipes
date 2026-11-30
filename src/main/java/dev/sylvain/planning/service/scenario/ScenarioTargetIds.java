package dev.sylvain.planning.service.scenario;

import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.IdGenerator;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The current edition, as {@link ScenarioIdRemap} reads it: its rows, and its id counters. */
@ApplicationScoped
class ScenarioTargetIds {

    private final ReferenceDataService referenceDataService;

    private final IdGenerator ids;

    @Inject
    public ScenarioTargetIds(ReferenceDataService referenceDataService, IdGenerator ids) {
        this.referenceDataService = referenceDataService;
        this.ids = ids;
    }

    /** A view of the current edition, read now: call it inside the edition the import writes into. */
    ScenarioIdRemap.Edition of() {
        Map<IdGenerator.Kind, Map<String, String>> codes = new EnumMap<>(IdGenerator.Kind.class);
        codes.put(IdGenerator.Kind.STAND, codesOf(referenceDataService.listStands()));
        codes.put(IdGenerator.Kind.EMPLACEMENT, emplacementCodes(referenceDataService.listEmplacements()));
        Map<String, String> typologies = new HashMap<>();
        for (TypologieItem typologie : referenceDataService.listTypologies()) {
            typologies.put(typologie.id(), typologie.code());
        }
        codes.put(IdGenerator.Kind.TYPOLOGIE, typologies);
        List<ScenarioIdRemap.AnimateurConnu> animateurs = referenceDataService.listAnimateurs().stream()
                .map(animateur -> new ScenarioIdRemap.AnimateurConnu(
                        animateur.getId(), animateur.getEmail(), animateur.getPrenom(), animateur.getNom()))
                .toList();
        Set<String> contraintes = referenceDataService.listContraintesAdHoc().stream()
                .map(ContrainteAdHoc::getId)
                .collect(Collectors.toSet());
        return new ScenarioIdRemap.Edition() {
            @Override
            public Map<String, String> codesById(IdGenerator.Kind kind) {
                return codes.getOrDefault(kind, Map.of());
            }

            @Override
            public List<ScenarioIdRemap.AnimateurConnu> animateurs() {
                return animateurs;
            }

            @Override
            public Set<String> contraintes() {
                return contraintes;
            }

            @Override
            public String nextId(IdGenerator.Kind kind) {
                return ids.next(kind);
            }

            @Override
            public long lastNumber(IdGenerator.Kind kind) {
                return ids.lastNumber(kind);
            }

            @Override
            public void raise(IdGenerator.Kind kind, long number) {
                ids.raise(kind, number);
            }
        };
    }

    /**
     * {@link #of()} for a preview: the same rows, but a new id is a placeholder
     * rather than a number drawn from the counter, and nothing is raised — a
     * preview that consumed ids would leave holes in the numbering.
     */
    ScenarioIdRemap.Edition preview() {
        return placeholders(of());
    }

    /** An edition the import would create: no rows, no number handed out. */
    static ScenarioIdRemap.Edition emptyPreview() {
        return placeholders(new ScenarioIdRemap.Edition() {
            @Override
            public Map<String, String> codesById(IdGenerator.Kind kind) {
                return Map.of();
            }

            @Override
            public List<ScenarioIdRemap.AnimateurConnu> animateurs() {
                return List.of();
            }

            @Override
            public Set<String> contraintes() {
                return Set.of();
            }

            @Override
            public String nextId(IdGenerator.Kind kind) {
                throw new UnsupportedOperationException();
            }

            @Override
            public long lastNumber(IdGenerator.Kind kind) {
                return 0;
            }

            @Override
            public void raise(IdGenerator.Kind kind, long number) {
                // Nothing to raise: the edition does not exist yet.
            }
        });
    }

    private static ScenarioIdRemap.Edition placeholders(ScenarioIdRemap.Edition rows) {
        java.util.concurrent.atomic.AtomicLong drawn = new java.util.concurrent.atomic.AtomicLong();
        return new ScenarioIdRemap.Edition() {
            @Override
            public Map<String, String> codesById(IdGenerator.Kind kind) {
                return rows.codesById(kind);
            }

            @Override
            public List<ScenarioIdRemap.AnimateurConnu> animateurs() {
                return rows.animateurs();
            }

            @Override
            public Set<String> contraintes() {
                return rows.contraintes();
            }

            @Override
            public String nextId(IdGenerator.Kind kind) {
                return "~preview-" + kind + "-" + drawn.incrementAndGet();
            }

            @Override
            public long lastNumber(IdGenerator.Kind kind) {
                return rows.lastNumber(kind);
            }

            @Override
            public void raise(IdGenerator.Kind kind, long number) {
                // A preview writes nothing, counters included.
            }
        };
    }

    private static Map<String, String> codesOf(List<Stand> stands) {
        Map<String, String> codes = new HashMap<>();
        stands.forEach(stand -> codes.put(stand.getId(), stand.getCode()));
        return codes;
    }

    private static Map<String, String> emplacementCodes(List<Emplacement> emplacements) {
        Map<String, String> codes = new HashMap<>();
        emplacements.forEach(emplacement -> codes.put(emplacement.getId(), emplacement.getCode()));
        return codes;
    }
}
