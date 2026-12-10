package dev.sylvain.planning.service.export;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The espace animateur's link as a QR code, printed beside the URL it carries.
 *
 * <p>The link is the credential and it is long: typing it off a printed sheet
 * is what nobody does, so the paper has to be scannable. The URL stays written
 * underneath — a phone with no camera left, a photocopy too pale to scan, and
 * a reader who wants to see where the code leads before following it.</p>
 *
 * <p>Only the module grid lives here; the documents draw it themselves.</p>
 */
public final class QrCodeEspace {

    /**
     * Correction level M — a quarter of the code may be lost and still read.
     * L would make the grid coarser (easier to scan, less robust); a planning
     * kept in a pocket for two weeks is exactly what M is for.
     */
    private static final ErrorCorrectionLevel CORRECTION = ErrorCorrectionLevel.M;

    /** No quiet zone from the encoder: the cell's own padding is the margin. */
    private static final int MARGE_MODULES = 0;

    /** Said beside the code on paper: a printout cannot tell it is out of date, the espace can. */
    static final String INVITATION = "Scannez pour voir si une version plus récente existe.";

    private QrCodeEspace() {}

    /**
     * The code's module grid, or {@code null} when there is no link to encode
     * or the encoder refuses it — a document is still worth producing without
     * its QR code.
     */
    public static BitMatrix matrix(String lien) {
        if (lien == null || lien.isBlank()) {
            return null;
        }
        try {
            return new QRCodeWriter()
                    .encode(
                            lien,
                            BarcodeFormat.QR_CODE,
                            1,
                            1,
                            Map.of(
                                    EncodeHintType.ERROR_CORRECTION, CORRECTION,
                                    EncodeHintType.MARGIN, MARGE_MODULES,
                                    EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name()));
        } catch (WriterException | IllegalArgumentException _) {
            return null;
        }
    }
}
