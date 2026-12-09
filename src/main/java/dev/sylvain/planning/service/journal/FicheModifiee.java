package dev.sylvain.planning.service.journal;

import java.time.Instant;
import java.util.List;

/**
 * One fiche the history saw changed over a period: the family and id of the
 * lines, how many there were, the latest, and the union of the field names
 * they carry — never a value, and never a name (joined when read).
 */
public record FicheModifiee(String entite, String entiteId, int nombre, Instant dernierLe, List<String> champs) {}
