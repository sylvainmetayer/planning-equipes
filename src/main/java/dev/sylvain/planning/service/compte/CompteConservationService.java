package dev.sylvain.planning.service.compte;

import dev.sylvain.planning.config.ConfigRetention;
import dev.sylvain.planning.service.journal.ConservationJournalRepository;
import dev.sylvain.planning.service.journal.ConservationNature;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * The retention of the accounts (ADR 0145): a <b>deactivated</b> account is
 * pseudonymised once {@code ACCOUNT_RETENTION} has elapsed since its
 * deactivation — the operation the manual procedure of the RGPD guide used to
 * describe, done by the nightly sweep. An active account is never touched, and
 * with the variable unset nothing is.
 *
 * <p>Not annotated {@code @RefusedOnDemoInstance}: a demo instance forces the
 * variable unset ({@code DemoInstance}), so this never has anything to do
 * there — the structural test of that annotation watches the account services,
 * of which this one is not.</p>
 */
@ApplicationScoped
public class CompteConservationService {

    private static final Logger LOG = Logger.getLogger(CompteConservationService.class);

    private final CompteRepository repository;

    private final ConservationJournalRepository journal;

    private final Optional<Duration> retention;

    @Inject
    public CompteConservationService(
            CompteRepository repository, ConservationJournalRepository journal, ConfigRetention config) {
        this.repository = repository;
        this.journal = journal;
        this.retention = config.account();
    }

    /** Refuses to start on a retention outside its bounds, rather than trimming it in silence. */
    void verifyRetention(@Observes StartupEvent startup) {
        ConfigRetention.checked("planning.retention.account", retention);
    }

    public Optional<Duration> retention() {
        return retention;
    }

    /**
     * Pseudonymises what has expired as of {@code now} and writes one line to
     * the journal of conservation (a count only: no id, no address).
     *
     * @return how many accounts were pseudonymised
     */
    public int run(Instant now) {
        if (retention.isEmpty()) {
            return 0;
        }
        List<String> ids = repository.pseudonymiseDeactivatedBefore(now.minus(retention.get()));
        if (ids.isEmpty()) {
            return 0;
        }
        LOG.infof("Accounts: %d deactivated for more than %s pseudonymised", ids.size(), retention.get());
        journal.append(ConservationNature.COMPTE_PSEUDONYMISE, null, ids.size(), null, null);
        return ids.size();
    }
}
