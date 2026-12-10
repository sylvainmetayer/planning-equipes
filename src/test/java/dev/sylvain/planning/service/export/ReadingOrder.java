package dev.sylvain.planning.service.export;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkedContentReference;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureNode;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDMarkedContent;
import org.apache.pdfbox.text.PDFMarkedContentExtractor;
import org.apache.pdfbox.text.TextPosition;

/**
 * A tagged PDF read the way a screen reader reads it: its structure tree in
 * order, one line per element that holds text, with the element's type —
 * {@code H2 Vos journées}, {@code TH 09:00}. Not the page's geometry: a
 * letter-spaced title stays one word, and a bar drawn last on the page is read
 * where its row is.
 */
final class ReadingOrder {

    /** One element of the tree that holds text of its own, and the page (from 1) it is printed on. */
    record Line(String type, String text, int page) {
        @Override
        public String toString() {
            return type + " " + text;
        }
    }

    private ReadingOrder() {}

    static boolean isTagged(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getDocumentCatalog().getStructureTreeRoot() != null;
        }
    }

    /**
     * What a reader skips: the text marked as an artifact — the foot of every
     * page and its counter — one line per piece, in the order it is drawn.
     */
    static List<Line> furniture(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            List<Line> lines = new ArrayList<>();
            int number = 0;
            for (PDPage page : document.getPages()) {
                number++;
                PDFMarkedContentExtractor extractor = new PDFMarkedContentExtractor();
                extractor.processPage(page);
                for (PDMarkedContent content : extractor.getMarkedContents()) {
                    if ("Artifact".equals(content.getTag())) {
                        for (String text : text(content).split("\n")) {
                            String line = text.replaceAll("[\\s\\u00A0]+", " ").strip();
                            if (!line.isEmpty()) {
                                lines.add(new Line("Artifact", line, number));
                            }
                        }
                    }
                }
            }
            return lines;
        }
    }

    /** The text of a piece of furniture, a line break wherever the text moves to another baseline. */
    private static String text(PDMarkedContent content) {
        StringBuilder text = new StringBuilder();
        float baseline = Float.NaN;
        for (Object item : content.getContents()) {
            if (item instanceof TextPosition position) {
                if (!Float.isNaN(baseline) && Math.abs(position.getY() - baseline) > 1f) {
                    text.append('\n');
                }
                baseline = position.getY();
                text.append(position.getUnicode());
            } else if (item instanceof PDMarkedContent nested) {
                text.append('\n').append(text(nested));
                baseline = Float.NaN;
            }
        }
        return text.toString();
    }

    static List<Line> of(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            Map<PDPage, Map<Integer, String>> texts = new HashMap<>();
            for (PDPage page : document.getPages()) {
                PDFMarkedContentExtractor extractor = new PDFMarkedContentExtractor();
                extractor.processPage(page);
                Map<Integer, String> byMcid = new HashMap<>();
                for (PDMarkedContent content : extractor.getMarkedContents()) {
                    collect(content, byMcid);
                }
                texts.put(page, byMcid);
            }
            List<Line> lines = new ArrayList<>();
            walk(document, document.getDocumentCatalog().getStructureTreeRoot(), null, texts, lines);
            return lines;
        }
    }

    private static void collect(PDMarkedContent content, Map<Integer, String> byMcid) {
        StringBuilder text = new StringBuilder();
        for (Object item : content.getContents()) {
            if (item instanceof TextPosition position) {
                text.append(position.getUnicode());
            } else if (item instanceof PDMarkedContent nested) {
                collect(nested, byMcid);
            }
        }
        if (content.getMCID() >= 0) {
            byMcid.merge(content.getMCID(), text.toString(), String::concat);
        }
    }

    private static void walk(
            PDDocument document,
            PDStructureNode node,
            PDPage page,
            Map<PDPage, Map<Integer, String>> texts,
            List<Line> lines) {
        PDPage here =
                node instanceof PDStructureElement element && element.getPage() != null ? element.getPage() : page;
        StringBuilder own = new StringBuilder();
        PDPage printedOn = here;
        for (Object kid : node.getKids()) {
            if (kid instanceof Integer mcid && here != null) {
                own.append(texts.getOrDefault(here, Map.of()).getOrDefault(mcid, ""));
            } else if (kid instanceof PDMarkedContentReference reference) {
                PDPage target = reference.getPage() != null ? reference.getPage() : here;
                printedOn = target;
                own.append(texts.getOrDefault(target, Map.of()).getOrDefault(reference.getMCID(), ""));
            } else if (kid instanceof PDStructureNode child) {
                flush(document, node, own, printedOn, lines);
                walk(document, child, here, texts, lines);
            }
        }
        flush(document, node, own, printedOn, lines);
    }

    private static void flush(
            PDDocument document, PDStructureNode node, StringBuilder own, PDPage page, List<Line> lines) {
        String text = own.toString().replaceAll("[\\s\\u00A0]+", " ").strip();
        if (!text.isEmpty() && node instanceof PDStructureElement element) {
            lines.add(new Line(
                    element.getStructureType(), text, document.getPages().indexOf(page) + 1));
        }
        own.setLength(0);
    }
}
