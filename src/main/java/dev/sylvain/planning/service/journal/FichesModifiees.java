package dev.sylvain.planning.service.journal;

import java.time.Instant;
import java.util.List;

/**
 * The data changes of a period grouped by fiche.
 *
 * @param fiches     most recently touched first
 * @param incomplet  the period reaches back past what the history keeps (or has no start):
 *                   fiches changed before {@code conserveDepuis} may be missing
 * @param conserveDepuis the oldest instant the history still holds, from its retention
 * @param tronque    more fiches than one answer holds: the oldest were cut
 */
public record FichesModifiees(List<FicheModifiee> fiches, boolean incomplet, Instant conserveDepuis, boolean tronque) {}
