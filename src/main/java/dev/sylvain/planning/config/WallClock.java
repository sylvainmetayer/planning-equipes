package dev.sylvain.planning.config;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import java.time.InstantSource;

/** The real time as an injectable source, so a test can pin an instant where a result depends on it. */
public class WallClock {

    @Produces
    @ApplicationScoped
    InstantSource system() {
        return InstantSource.system();
    }
}
