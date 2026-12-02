package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.domain.NiveauCompetence;
import java.util.Map;

/**
 * What a {@link SingleSeatRule} may read of the animateur holding a seat, on the
 * seat's day. No name, no first name, no birth date: the identity of a person
 * never reaches a rule written outside the application.
 */
public record PersonView(
        String animateurId, Map<String, NiveauCompetence> competences, boolean polyvalent, boolean minorOnSeatDay) {}
