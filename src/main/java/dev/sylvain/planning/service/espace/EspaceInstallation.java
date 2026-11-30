package dev.sylvain.planning.service.espace;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.sylvain.planning.config.ConfigBranding;
import dev.sylvain.planning.service.ProductName;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import org.jboss.logging.Logger;

/**
 * What makes the espace installable on a phone's home screen: the web app
 * manifest of one person's espace, and the icons it points at.
 *
 * <p>The manifest is <b>per espace</b>, served under the person's own address,
 * because browsers want a {@code start_url} in it and the only address that
 * opens somebody's espace is the one carrying their token, which the manifest
 * then holds — the token is already in the path of every call the espace makes,
 * so nothing more is exposed (the decision record explains the alternative). The
 * icons carry nothing personal and are served without a token: the instance's
 * mark, from the {@code pwa-icon} key of {@code BRANDING_IMAGES}, else the
 * neutral one shipped with the application.</p>
 */
@ApplicationScoped
public class EspaceInstallation {

    private static final Logger LOG = Logger.getLogger(EspaceInstallation.class);

    /** The two sizes browsers ask for to offer an installation. */
    public static final List<Integer> SIZES = List.of(192, 512);

    /** Where the SPA serves the espace of a person; the manifest scope is that prefix. */
    private static final String ESPACE = "/animateur/";

    /** Neutral accent of the PDFs, used when the instance configured none. */
    private static final String NEUTRAL_COLOUR = "#3a6ea5";

    private final ConfigBranding branding;

    private final ProductName productName;

    private final Map<Integer, byte[]> icons = new ConcurrentHashMap<>();

    @Inject
    public EspaceInstallation(ConfigBranding branding, ProductName productName) {
        this.branding = branding;
        this.productName = productName;
    }

    /**
     * The web app manifest of one espace. {@code theme_color} is the instance's accent when it is set; the
     * icons are the tokenless routes of {@code /api/branding/icone}.
     */
    public Manifest manifest(String token) {
        String name = productName.value();
        String colour = branding.accentColor()
                .map(String::trim)
                .filter(v -> !v.isEmpty())
                .orElse(NEUTRAL_COLOUR);
        String start = ESPACE + token;
        return new Manifest(
                name,
                name,
                start,
                start,
                start,
                "standalone",
                colour,
                "#ffffff",
                SIZES.stream()
                        .map(size -> new Icon("/api/branding/icone/" + size, size + "x" + size, "image/png", "any"))
                        .toList());
    }

    /** The icon at {@code size} (one of {@link #SIZES}): the configured one scaled, else the shipped one. */
    public Optional<byte[]> icon(int size) {
        if (!SIZES.contains(size)) {
            return Optional.empty();
        }
        return Optional.of(icons.computeIfAbsent(size, this::load));
    }

    private byte[] load(int size) {
        String configured =
                branding.pwaIcon().map(String::trim).filter(v -> !v.isEmpty()).orElse(null);
        if (configured != null) {
            try {
                return scale(read(configured), size);
            } catch (IOException | RuntimeException e) {
                LOG.warnf(e, "The home-screen icon %s could not be read; the neutral icon is used", configured);
            }
        }
        try (InputStream in = EspaceInstallation.class.getResourceAsStream("/pwa/icone-" + size + ".png")) {
            return in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("The neutral icon of the espace is missing from the application", e);
        }
    }

    private static byte[] read(String resource) throws IOException {
        if (resource.startsWith("classpath:")) {
            try (InputStream in = EspaceInstallation.class.getResourceAsStream(resource.substring(10))) {
                if (in == null) {
                    throw new IOException("Missing classpath resource: " + resource);
                }
                return in.readAllBytes();
            }
        }
        return Files.readAllBytes(Path.of(resource));
    }

    /** A square PNG of {@code size} pixels: the picture fitted inside it, centred, transparent around. */
    static byte[] scale(byte[] source, int size) throws IOException {
        BufferedImage original = ImageIO.read(new ByteArrayInputStream(source));
        if (original == null) {
            throw new IOException("Not a readable image");
        }
        double ratio = Math.min((double) size / original.getWidth(), (double) size / original.getHeight());
        int width = Math.max(1, (int) Math.round(original.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(original.getHeight() * ratio));
        BufferedImage square = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = square.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(original, (size - width) / 2, (size - height) / 2, width, height, null);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(square, "png", out);
        return out.toByteArray();
    }

    /**
     * The web app manifest; the keys are the standard's, hence the explicit names. The scope is the
     * espace's own prefix, which is also where it starts.
     */
    public record Manifest(
            String name,
            @JsonProperty("short_name") String shortName,
            String id,
            @JsonProperty("start_url") String startUrl,
            String scope,
            String display,
            @JsonProperty("theme_color") String themeColor,
            @JsonProperty("background_color") String backgroundColor,
            List<Icon> icons) {}

    /** One icon of the manifest. */
    public record Icon(String src, String sizes, String type, String purpose) {}
}
