package dev.sylvain.planning.service.journal;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.referentiel.CsvFormulaGuard;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The two journals as CSV, for the administrator who keeps them longer than
 * the retention or feeds them to a collector.
 *
 * <p>Same columns as the JSON reading, minus everything joined at read time
 * (a name) — the export carries identifiers and field names, never a value,
 * a name or a token. The one thing it must also shorten is the client
 * address of a login: see {@link #truncateAddress}.</p>
 */
public final class JournalCsv {

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    /** Starts with a hex digit or a colon, holds one colon at least, nothing but hex digits, colons and dots. */
    private static final Pattern IPV6_LITERAL = Pattern.compile("[0-9a-fA-F:][0-9a-fA-F:.]*");
    /** The words the journal writes in place of an address ({@code demarrage}). */
    private static final Pattern WORD = Pattern.compile("[a-z_-]{1,32}");

    /** What one export holds at most: the file is built in memory, so a period past it is narrowed, not cut. */
    public static final int MAX_LINES = 100_000;

    private JournalCsv() {}

    /** Refuses, with the sentence that says what to do, an export that would hold more than {@link #MAX_LINES}. */
    public static void checkSize(int lines) {
        if (lines > MAX_LINES) {
            throw new BusinessError.Invalid("Cette période compte plus de " + MAX_LINES
                    + " lignes : choisissez une période plus courte pour l'exporter.");
        }
    }

    /** Oldest line first, so the file reads like a log. */
    public static String actions(List<EntreeJournal> entrees) {
        StringBuilder csv = new StringBuilder(
                "id;survenu_le;acteur;acteur_id;action;libelle;entite;entite_id;" + "champs;resultat;statut\n");
        for (EntreeJournal e : entrees) {
            csv.append(e.id())
                    .append(';')
                    .append(e.survenuLe())
                    .append(';')
                    .append(e.acteur().name())
                    .append(';')
                    .append(CsvFormulaGuard.cell(e.acteurId()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(e.action()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(CatalogueActions.label(e.action())))
                    .append(';')
                    .append(CsvFormulaGuard.cell(e.entite()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(e.entiteId()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(String.join(",", e.champs())))
                    .append(';')
                    .append(e.resultat().name())
                    .append(';')
                    .append(e.statut() == null ? "" : e.statut())
                    .append('\n');
        }
        return csv.toString();
    }

    /** Oldest line first; the address is truncated, never whole. */
    public static String connexions(List<LoginJournalEntry> entrees) {
        StringBuilder csv = new StringBuilder("id;survenu_le;evenement;adresse\n");
        for (LoginJournalEntry e : entrees) {
            csv.append(e.id())
                    .append(';')
                    .append(e.survenuLe())
                    .append(';')
                    .append(e.evenement().name())
                    .append(';')
                    .append(CsvFormulaGuard.cell(truncateAddress(e.adresse())))
                    .append('\n');
        }
        return csv.toString();
    }

    /**
     * The address as the export writes it: an IPv4 loses its last octet
     * ({@code 192.0.2.0}), an IPv6 its last 80 bits ({@code 2001:db8:1::}, the
     * first 48 kept), an IPv4 carried in an IPv6 is read as the IPv4. What is
     * not an address at all is kept only when it is a plain word the journal
     * itself writes ({@code demarrage}), and left empty otherwise — an
     * unreadable value is never copied through.
     */
    public static String truncateAddress(String address) {
        if (address == null || address.isBlank()) {
            return "";
        }
        String a = address.strip();
        if (IPV4.matcher(a).matches()) {
            return a.substring(0, a.lastIndexOf('.') + 1) + "0";
        }
        if (a.indexOf(':') >= 0 && IPV6_LITERAL.matcher(a).matches()) {
            try {
                // A literal only (hex digits, colons, dots): no name is ever resolved.
                byte[] bytes = InetAddress.getByName(a).getAddress();
                if (bytes.length == 4) {
                    return truncateAddress(
                            (bytes[0] & 0xff) + "." + (bytes[1] & 0xff) + "." + (bytes[2] & 0xff) + ".0");
                }
                return String.format(
                        Locale.ROOT,
                        "%x:%x:%x::",
                        ((bytes[0] & 0xff) << 8) | (bytes[1] & 0xff),
                        ((bytes[2] & 0xff) << 8) | (bytes[3] & 0xff),
                        ((bytes[4] & 0xff) << 8) | (bytes[5] & 0xff));
            } catch (UnknownHostException _) {
                return "";
            }
        }
        return WORD.matcher(a).matches() ? a : "";
    }
}
