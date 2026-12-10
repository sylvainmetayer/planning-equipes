package dev.sylvain.planning.service.export;

import com.google.zxing.common.BitMatrix;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.util.XRLog;
import dev.sylvain.planning.service.mail.MailTemplates;
import io.quarkus.qute.Engine;
import io.quarkus.qute.TemplateInstance;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.Map;
import java.util.logging.Level;
import javax.imageio.ImageIO;

/**
 * A document written as an HTML template under {@code templates/pdf/} and
 * rendered into a <b>tagged</b> PDF (PDF/UA-1): the structure a screen reader
 * follows — headings, paragraphs, tables, links, reading order — is read off
 * the HTML, so a template that says {@code <h2>} and {@code <th>} is a PDF
 * that says them too.
 *
 * <p>OpenPDF could not do this for the documents it lays out: it builds no
 * structure over what {@code Document.add} writes, and a hand-built tree has
 * to mark every piece one by one. The fonts are embedded (the standard
 * Helvetica of the former documents is not, which PDF/UA forbids): Liberation
 * Sans, metric-compatible with it, under the SIL Open Font License shipped
 * beside the files.</p>
 *
 * <p>Templates are XHTML: the parser is an XML one, so an element is closed
 * ({@code <br/>}) and a non-breaking space is written {@code &#160;}.</p>
 */
final class HtmlPdf {

    static final String FONT_FAMILY = "Liberation Sans";
    private static final String FONTS = "/fonts/liberation-sans/";
    private static final Engine ENGINE = MailTemplates.standaloneEngine();

    static {
        // The renderer narrates every font it loads and every stylesheet it parses at INFO.
        for (String logger : XRLog.listRegisteredLoggers()) {
            XRLog.setLevel(logger, Level.WARNING);
        }
    }

    private HtmlPdf() {}

    /** Renders {@code templates/pdf/<template>.html} with {@code data}, then into a tagged PDF. */
    static byte[] render(String template, Map<String, Object> data) {
        TemplateInstance instance =
                ENGINE.getTemplate("pdf/" + template + ".html").instance();
        data.forEach(instance::data);
        return render(instance.render());
    }

    static byte[] render(String html) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PdfRendererBuilder builder = new PdfRendererBuilder();
        builder.useFastMode();
        builder.usePdfUaAccessibility(true);
        builder.useFont(() -> font("LiberationSans-Regular.ttf"), FONT_FAMILY, 400, FontStyle.NORMAL, true);
        builder.useFont(() -> font("LiberationSans-Bold.ttf"), FONT_FAMILY, 700, FontStyle.NORMAL, true);
        builder.useFont(() -> font("LiberationSans-Italic.ttf"), FONT_FAMILY, 400, FontStyle.ITALIC, true);
        builder.withHtmlContent(html, null);
        builder.toStream(output);
        try {
            builder.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return output.toByteArray();
    }

    private static InputStream font(String file) {
        InputStream in = HtmlPdf.class.getResourceAsStream(FONTS + file);
        if (in == null) {
            throw new IllegalStateException("Missing font " + FONTS + file);
        }
        return in;
    }

    /** {@code #rrggbb}, the form a stylesheet takes a colour in. */
    static String hex(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    /** An image as a {@code data:} URI, its type read off its first bytes, or {@code null} without one. */
    static String dataUri(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        boolean png = bytes.length > 3 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
        return "data:image/" + (png ? "png" : "jpeg") + ";base64,"
                + Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * A QR code as a PNG, eight pixels a module so that no viewer's smoothing
     * blurs it, or {@code null} when the link cannot be encoded.
     */
    static String qrDataUri(String lien, Color ink) {
        BitMatrix matrix = QrCodeEspace.matrix(lien);
        if (matrix == null) {
            return null;
        }
        int scale = 8;
        BufferedImage image =
                new BufferedImage(matrix.getWidth() * scale, matrix.getHeight() * scale, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < image.getWidth(); x++) {
            for (int y = 0; y < image.getHeight(); y++) {
                image.setRGB(x, y, matrix.get(x / scale, y / scale) ? ink.getRGB() : Color.WHITE.getRGB());
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", png);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return dataUri(png.toByteArray());
    }
}
