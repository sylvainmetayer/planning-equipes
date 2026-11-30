package dev.sylvain.planning.service.espace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class EspaceInstallationTest {

    /** A logo that is not square is fitted inside the icon, centred, never stretched. */
    @Test
    void aWideLogoIsFittedInASquareNotStretched() throws Exception {
        BufferedImage wide = new BufferedImage(400, 100, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 400; x++) {
            for (int y = 0; y < 100; y++) {
                wide.setRGB(x, y, 0xFFFF0000);
            }
        }
        ByteArrayOutputStream source = new ByteArrayOutputStream();
        ImageIO.write(wide, "png", source);

        BufferedImage icon =
                ImageIO.read(new ByteArrayInputStream(EspaceInstallation.scale(source.toByteArray(), 192)));

        assertThat(icon.getWidth()).isEqualTo(192);
        assertThat(icon.getHeight()).isEqualTo(192);
        assertThat(icon.getRGB(96, 96) >>> 24).as("the centre is painted").isEqualTo(255);
        assertThat(icon.getRGB(96, 5) >>> 24)
                .as("above the fitted band is transparent")
                .isZero();
    }

    @Test
    void somethingThatIsNotAnImageIsRefused() {
        assertThatThrownBy(() -> EspaceInstallation.scale("<svg/>".getBytes(), 192))
                .isInstanceOf(IOException.class);
    }

    /**
     * The only service worker is the one of the push notifications: registered by one file, on a gesture of the
     * person, doing nothing but show a notification and open the espace — no fetch, no cache, no offline mode —
     * and only the espace lays a manifest.
     */
    @Test
    void theOnlyServiceWorkerIsTheMinimalOneOfThePushNotifications() throws IOException {
        Path sources = Path.of("src/main/webui/src");
        try (Stream<Path> files = Files.walk(sources)) {
            assertThat(files.filter(f -> f.toString().endsWith(".ts")
                                    && !f.toString().endsWith(".spec.ts"))
                            .filter(f -> read(f).contains("serviceWorker"))
                            .map(f -> sources.relativize(f).toString())
                            .toList())
                    .as("a second place registering a worker would be a cache nobody asked for")
                    .containsExactlyInAnyOrder(
                            "app/core/espace-push.service.ts", "app/pages/espace-animateur/espace-push.ts");
        }
        String worker = read(Path.of("src/main/webui/public/sw.js"));
        assertThat(worker)
                .contains("addEventListener('push'")
                .contains("addEventListener('notificationclick'")
                .doesNotContain("'fetch'")
                .doesNotContain("caches")
                .doesNotContain("importScripts")
                .doesNotContain("skipWaiting");
        assertThat(read(sources.resolve("index.html"))).doesNotContain("rel=\"manifest\"");
        assertThat(read(sources.resolve("main.ts"))).doesNotContain("serviceWorker");
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
