package dev.sylvain.planning.config;

import io.smallrye.config.ConfigMapping;
import java.time.Duration;

/**
 * The brakes on the organisation's messages to the team: a free text sent by
 * mail to many people is the one thing the application writes that nobody
 * reviews first, so a slip — a wrong selection, a loop on the API — is bounded.
 */
@ConfigMapping(prefix = "planning.message-equipe")
public interface ConfigMessageEquipe {

    /** The most people one message may reach. */
    int maxDestinataires();

    /** The most messages an edition may send in a window. */
    int maxEnvois();

    /** The window that ceiling is counted over. */
    Duration fenetre();
}
