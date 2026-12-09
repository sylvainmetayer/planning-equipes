package dev.sylvain.planning.service.journal;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.apikey.ApiKeyService;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.journal.EntreeJournal.Resultat;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Writes and reads the history of what was done in the application
 * (issue #406).
 *
 * <p><b>A trace never costs an action.</b> Every write here is best-effort and
 * swallows its own failure, like the automatic snapshot and the KPI row: an
 * animateur that was created must not be un-created because the journal was
 * unreachable. The failure is logged, loudly enough for an operator to notice
 * the history has stopped filling.</p>
 *
 * <p><b>And it never carries an identity.</b> What goes in is an identifier
 * and a list of field names; the screen joins the name from the referential
 * when it reads, so a deleted fiche leaves a line naming nobody — the same
 * rule as {@code notification_planifiee}, and the reason this table can
 * outlive the people it describes for as long as its retention allows.</p>
 */
@ApplicationScoped
public class JournalActionService {

    private static final Logger LOG = Logger.getLogger(JournalActionService.class);

    /** The identity of the MCP key, named as such: an assistant is not the configuration's account. */
    private static final String ROLE_MCP = "mcp";

    /** What one page of the screen shows when the caller does not say. */
    static final int LIMITE_DEFAUT = 200;

    private final JournalActionRepository repository;

    private final SecurityIdentity identity;

    /**
     * How long a line is kept. Ninety days by default: long enough to answer
     * « qui a touché à ça avant l'événement ? » a full season later, short
     * enough that a journal nobody reads does not become a personal-data
     * store of its own (RGPD, limitation de conservation).
     */
    private final Duration retention;

    @Inject
    public JournalActionService(
            JournalActionRepository repository,
            SecurityIdentity identity,
            @ConfigProperty(name = "planning.journal.retention", defaultValue = "P90D") Duration retention) {
        this.repository = repository;
        this.identity = identity;
        this.retention = retention;
    }

    /** A day at the very least: below that the nightly sweep would empty the table it purges. */
    static final Duration RETENTION_MINIMALE = Duration.ofDays(1);

    /** Ten years: past that the journal stops being a journal and becomes an archive nobody decided to keep. */
    static final Duration RETENTION_MAXIMALE = Duration.ofDays(3650);

    /**
     * Refuses to start on a retention outside its bounds, rather than trimming
     * it in silence — the same contract as {@code BACKUP_RETENTION}, and for a
     * sharper reason: {@code JOURNAL_RETENTION=P0D} makes every night's sweep
     * delete the entire history, and the only trace of it would be one
     * information line in a log.
     */
    void verifierRetention(@Observes StartupEvent demarrage) {
        if (retention.compareTo(RETENTION_MINIMALE) < 0 || retention.compareTo(RETENTION_MAXIMALE) > 0) {
            throw new IllegalStateException("planning.journal.retention must be between " + RETENTION_MINIMALE + " and "
                    + RETENTION_MAXIMALE + ", but is " + retention);
        }
    }

    /** Records an action carried out through a request, with the status it ended on. */
    public void recordAction(
            ActionJournalisee action,
            Acteur acteur,
            String acteurId,
            String entiteId,
            List<String> champs,
            int statut) {
        append(new EntreeJournal(
                0,
                Instant.now(),
                acteur,
                acteurId,
                action.code(),
                action.entite() == null ? null : action.entite().name(),
                // PostgreSQL refuses U+0000 in any text: a refused request naming one is journalled all the same.
                entiteId == null ? null : entiteId.replace("\u0000", ""),
                champs,
                statut >= 400 ? Resultat.REFUS : Resultat.SUCCES,
                statut));
    }

    /**
     * Records a second action the admin's request carried out, beside the one
     * its route names.
     *
     * <p>The filter writes exactly one line per call, which is right for the
     * ordinary case and wrong for a call that acts on several people at once:
     * a publication that defers three messages performs three acts on three
     * fiches, and « Planning publié » alone would leave no trace of any of
     * them. What goes in is the id, as everywhere else here — the name is
     * joined when the history is read.</p>
     */
    public void recordAdminAction(String code, String entiteId) {
        recordAdmin(code, entiteId, Resultat.SUCCES);
    }

    /**
     * The same line for an act that failed — a mail the server refused: it
     * reads as a refusal in the history, not as the success of the request
     * that attempted it, whose own line the route or the tool writes.
     */
    public void recordAdminFailure(String code, String entiteId) {
        recordAdmin(code, entiteId, Resultat.REFUS);
    }

    private void recordAdmin(String code, String entiteId, Resultat resultat) {
        ActionJournalisee action = CatalogueActions.systeme(code);
        append(new EntreeJournal(
                0,
                Instant.now(),
                Acteur.ADMIN,
                nomAdmin(),
                action.code(),
                action.entite() == null ? null : action.entite().name(),
                entiteId,
                List.of(),
                resultat,
                null));
    }

    /** Records something the application did on its own, off any request. */
    public void recordSystemAction(String code, String entiteId) {
        ActionJournalisee action = CatalogueActions.systeme(code);
        append(new EntreeJournal(
                0,
                Instant.now(),
                Acteur.SYSTEME,
                null,
                action.code(),
                action.entite() == null ? null : action.entite().name(),
                entiteId,
                List.of(),
                Resultat.SUCCES,
                null));
    }

    private void append(EntreeJournal entree) {
        try {
            repository.append(entree);
        } catch (BusinessError.EditionRefused _) {
            // A request refused for naming no edition, or a deleted one (ADR
            // 0072), has no edition to be recorded in: nothing was done either.
            LOG.debugf("The action %s names no edition; not recorded", entree.action());
        } catch (RuntimeException e) {
            LOG.errorf(
                    e, "The action %s could not be recorded in the history; it happened all the same", entree.action());
        }
    }

    /** The edition's most recent actions, newest first. */
    public List<EntreeJournal> list(Integer limite) {
        return page(HistoryNature.ALL, null, null, null, null, null, null, limite);
    }

    /**
     * The whole period, oldest first, for the CSV: every page of the keyset
     * read is walked, so nothing is cut at a screen's 500 lines.
     */
    public List<EntreeJournal> period(Instant since, Instant until) {
        java.util.ArrayList<EntreeJournal> lines = new java.util.ArrayList<>();
        Long before = null;
        while (true) {
            List<EntreeJournal> page = page(HistoryNature.ALL, null, null, null, since, until, before, 500);
            lines.addAll(page);
            JournalCsv.checkSize(lines.size());
            if (page.size() < 500) {
                break;
            }
            before = page.get(page.size() - 1).id();
        }
        java.util.Collections.reverse(lines);
        return lines;
    }

    /** Which family of actions a read of the history keeps. */
    public enum HistoryNature {
        /** Every action. */
        ALL,
        /**
         * Every action the catalogue flags as a file leaving the application:
         * « qui a sorti la liste, et quand ? » must not depend on how many
         * edits happened since.
         */
        EXPORTS,
        /**
         * The changes a solve would be given — exactly what
         * {@link #changesSince} counts, successes only: the solver screen's
         * « N modifications depuis la dernière résolution » opens this
         * selection, and must find its N lines there.
         */
        DATA_CHANGES,
        /**
         * The changes of a rule's activation, weight or level — the former
         * weight history, which the journal took over: which rule and which
         * action, never the value.
         */
        RULES
    }

    /**
     * One page of the edition's history, newest first: the lines of
     * {@code nature} in {@code ]since ; until]}, after the line
     * {@code before} when the reader is paging. Every bound is optional, and
     * selected by the database over the whole retention — no implicit cap on
     * a period: a reader goes further by passing the last id shown.
     */
    public List<EntreeJournal> page(
            HistoryNature nature,
            String author,
            String entity,
            String entityId,
            Instant since,
            Instant until,
            Long before,
            Integer limite) {
        if (since != null && until != null && until.isBefore(since)) {
            throw new BusinessError.Invalid("La fin de la période (" + until + ") précède son début (" + since + ").");
        }
        HistoryFilter filter =
                switch (nature) {
                    case ALL -> new HistoryFilter(null, false, since, until, author, entity, entityId);
                    case EXPORTS ->
                        new HistoryFilter(
                                CatalogueActions.exportCodes(), false, since, until, author, entity, entityId);
                    case DATA_CHANGES ->
                        new HistoryFilter(
                                CatalogueActions.codesChangingData(), true, since, until, author, entity, entityId);
                    case RULES ->
                        new HistoryFilter(CatalogueActions.ruleCodes(), false, since, until, author, entity, entityId);
                };
        return repository.page(filter, before, limite == null ? LIMITE_DEFAUT : limite);
    }

    /** The authors that wrote at least one line of the edition, as the {@code author} filter spells them. */
    public List<String> authors() {
        return repository.authors();
    }

    /**
     * What changed in the problem since {@code depuis}: the count per
     * referential family, and the {@code limite} most recent lines.
     *
     * <p>Only what {@code CatalogueActions} declares as changing the data a
     * solve is given — the screens ask this to say <em>what</em> moved under
     * « des données de référence ont été modifiées depuis cette
     * résolution », and a mail sent since is not an answer to that.</p>
     */
    public ReferenceDataChanges changesSince(Instant depuis, int limite) {
        Set<String> codes = CatalogueActions.codesChangingData();
        return ReferenceDataChanges.of(
                repository.countSince(depuis, codes), repository.listSince(depuis, codes, limite));
    }

    /**
     * The data changes (successes, as {@link #changesSince} counts them) of
     * {@code ]since ; until]} grouped by fiche. Incomplete when {@code since}
     * is absent or older than the retention: the purge may have taken lines.
     */
    public FichesModifiees changedFiches(Instant since, Instant until) {
        if (since != null && until != null && until.isBefore(since)) {
            throw new BusinessError.Invalid("La fin de la période (" + until + ") précède son début (" + since + ").");
        }
        Instant horizon = Instant.now().minus(retention);
        List<FicheModifiee> fiches = repository.groupByFiche(CatalogueActions.codesChangingData(), since, until);
        boolean tronque = fiches.size() > JournalActionRepository.FICHES_MAX;
        return new FichesModifiees(
                tronque ? fiches.subList(0, JournalActionRepository.FICHES_MAX) : fiches,
                since == null || since.isBefore(horizon),
                horizon,
                tronque);
    }

    /**
     * Drops what has aged out. Called by the nightly job; returns how many
     * lines went, so the caller can log a figure rather than a fact.
     */
    public int purge() {
        return repository.purgeBefore(Instant.now().minus(retention));
    }

    public Duration retention() {
        return retention;
    }

    /**
     * Who the admin is, for the journal: the id of the account the session is
     * bound to, {@code "mcp"} for the MCP key, {@link Compte#CONFIG_ID} for the configuration's own account,
     * {@code null} when the request carries no identity. Never the principal's
     * name, which is an address on some sign-in modes.
     */
    public String nomAdmin() {
        try {
            if (identity == null || identity.isAnonymous() || identity.getPrincipal() == null) {
                return null;
            }
            // A named key acts as itself (its id, never its name or value), on either door.
            if (identity.getAttribute(ApiKeyService.IDENTITY_ATTRIBUTE) instanceof ApiKeyService.Resolved key) {
                return ApiKeyService.PRINCIPAL_PREFIX + key.id();
            }
            if (identity.hasRole(ROLE_MCP)) {
                return ROLE_MCP;
            }
            Compte compte = identity.getAttribute(Compte.IDENTITY_ATTRIBUTE);
            return compte == null ? Compte.CONFIG_ID : compte.id();
        } catch (RuntimeException _) {
            // No active request (a scheduled job, a solver thread): there is
            // simply nobody to name.
            return null;
        }
    }
}
