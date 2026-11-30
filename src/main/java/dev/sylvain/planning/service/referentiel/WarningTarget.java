package dev.sylvain.planning.service.referentiel;

import java.util.List;

/**
 * Where a warning is looked into: a screen and the rows of it that raised the
 * warning. A typed pair, never a sentence to parse — the frontend turns it into
 * a link and writes nothing on the user's behalf.
 *
 * <p>Only ids travel (never a name nor a birth date), and the MCP side drops
 * the whole target: an assistant gets the {@link TypeAvertissement} code
 * alone.</p>
 *
 * @param screen the screen to open
 * @param ids    the rows to narrow it to, by id; empty for the whole screen
 */
public record WarningTarget(TargetScreen screen, List<String> ids) {

    /** The screens a warning can lead to. */
    public enum TargetScreen {
        /** The animateurs list, narrowed to {@code ids}. */
        ANIMATEURS,
        /** The fiche of the stand {@code ids[0]}. */
        STAND,
        /** The timeslots list, narrowed to {@code ids}. */
        CRENEAUX,
        /** The stands reserved to adults. */
        STANDS_RESERVE_MAJEURS,
        /** The locks, narrowed to the locks {@code ids}. */
        VERROUILLAGES,
        /** The locks naming the animateurs {@code ids}. */
        VERROUILLAGES_ANIMATEURS
    }

    public WarningTarget {
        ids = List.copyOf(ids);
    }

    /**
     * The targets of a warning of {@code type} about the rows {@code ids}. An
     * exhaustive switch: a new type does not compile until somebody decides
     * where it leads.
     */
    static List<WarningTarget> of(TypeAvertissement type, List<String> ids) {
        return switch (type) {
            case INDISPONIBILITE_HORS_EVENEMENT,
                    MINEUR_SANS_REPRESENTANT,
                    ARRIVEE_GROUPEE_JOURS_DIVERGENTS,
                    AGE_TRES_BAS -> List.of(new WarningTarget(TargetScreen.ANIMATEURS, ids));
            case INDISPONIBILITE_JOUR_SANS_CRENEAU ->
                List.of(
                        new WarningTarget(TargetScreen.ANIMATEURS, ids),
                        new WarningTarget(TargetScreen.CRENEAUX, List.of()));
            case MINEUR_PENDANT_EVENEMENT ->
                List.of(
                        new WarningTarget(TargetScreen.STANDS_RESERVE_MAJEURS, List.of()),
                        new WarningTarget(TargetScreen.VERROUILLAGES_ANIMATEURS, ids),
                        new WarningTarget(TargetScreen.ANIMATEURS, ids));
            case CRENEAU_HORS_OUVERTURE_STANDS, CRENEAU_DEBORDE_OUVERTURE_STANDS ->
                List.of(new WarningTarget(TargetScreen.CRENEAUX, ids));
            case STAND_EXCEPTION_HORS_EVENEMENT,
                    STAND_FENETRE_SANS_EFFET,
                    STAND_JAMAIS_OUVERT,
                    STAND_SANS_EMPLACEMENT -> List.of(new WarningTarget(TargetScreen.STAND, ids));
            case VERROUILLAGE_SUR_VIOLATION_DURE -> List.of(new WarningTarget(TargetScreen.VERROUILLAGES, ids));
        };
    }
}
