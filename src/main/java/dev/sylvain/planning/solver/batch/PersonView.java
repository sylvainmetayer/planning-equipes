package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.domain.NiveauCompetence;
import java.util.Map;

/**
 * What a rule may read of an animateur, never who they are: no name, no first
 * name, no birth date, and <b>no identifier of any kind</b> — a rule cannot
 * single a person out. Aiming at somebody is the job of the ad hoc exceptions
 * and of the locks, which the application writes down, journals and shows;
 * and an identifier would not even hold: the application replaces it by a
 * pseudonym before a problem leaves for a worker and scores the plan again
 * with the real one, so a rule reading it would score twice and fail the solve.
 *
 * <p><b>{@code minor} reveals something.</b> The minor/adult regime is
 * legal, so a rule may need it, but crossed with the date of the seat it says
 * on which day somebody turns 18 whenever that happens during the event. For a
 * {@link SingleSeatRule} it is judged on the date of the seat; for a
 * {@link PersonWeekRule} it is "a minor on at least one day of the event",
 * whatever the seats the person holds, so that it does not move with the search. The
 * worker already receives as much (a person who stays on one side of 16 and 18
 * for the whole event leaves with a stand-in birth date, one who crosses it
 * keeps the real one: {@code SolveExchange}), so nothing here leaks to the
 * remote side; but a batch runs in the JVM of the application, with its whole
 * classpath: these views are a <b>contract</b> between honest parties, not a
 * sandbox, and a batch is code the operator chose to trust.</p>
 */
public record PersonView(Map<String, NiveauCompetence> competences, boolean polyvalent, boolean minor) {}
