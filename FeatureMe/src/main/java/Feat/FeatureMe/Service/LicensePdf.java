package Feat.FeatureMe.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import Feat.FeatureMe.Entity.LicenseText;
import Feat.FeatureMe.Entity.PostPurchase;

/**
 * The licence a buyer gets for a purchase, as a PDF. The wording is a
 * standard template (LicenseTier holds the terms) filled in with the
 * purchase's details.
 */
public final class LicensePdf {

    private static final float MARGIN = 56;
    private static final float WIDTH = PDRectangle.LETTER.getWidth() - 2 * MARGIN;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
        .withZone(ZoneOffset.UTC);

    private LicensePdf() { }

    public static byte[] render(PostPurchase p) throws IOException {
        String producer = p.getSellerUserName();
        // The wording saved when it was bought; only very early purchases fall back to today's template
        LicenseText license = p.getLicense();
        if (license == null) {
            LicenseTier tier = LicenseTier.parse(p.getTier());
            license = (tier == null ? LicenseTier.BASIC : tier).text(producer);
        }
        String licensee = p.getBuyerName() != null && !p.getBuyerName().isBlank()
            ? p.getBuyerName() + " (@" + p.getBuyerUserName() + " on FeatureMe)"
            : "@" + p.getBuyerUserName() + " on FeatureMe";
        List<String> files = new ArrayList<>();
        if (p.getMp3Key() != null) files.add("MP3");
        if (p.getWavKey() != null) files.add("WAV");
        if (p.getStemsKey() != null) files.add("Stems (ZIP)");

        try (PDDocument doc = new PDDocument()) {
            Writer w = new Writer(doc);
            w.text(Standard14Fonts.FontName.HELVETICA_BOLD, 20, (license.isExclusive() ? "Exclusive" : "Non-exclusive")
                + " licence agreement", 8);
            w.text(Standard14Fonts.FontName.HELVETICA, 10, "Licence " + p.getId()
                + (p.getCreatedAt() == null ? "" : " · " + DATE.format(p.getCreatedAt())), 18);
            // Sellers can still open these; make sure an old copy can't pass as valid
            if (PostPurchase.REFUNDED.equals(p.getStatus())) {
                w.text(Standard14Fonts.FontName.HELVETICA_BOLD, 13,
                    "REFUNDED: this purchase was refunded, so this licence is no longer valid.", 14);
            } else if (PostPurchase.DISPUTED.equals(p.getStatus())) {
                w.text(Standard14Fonts.FontName.HELVETICA_BOLD, 13,
                    "ON HOLD: the payment is disputed, so this licence doesn't apply while the dispute is open.", 14);
            }

            w.field("Beat", "\"" + p.getPostTitle() + "\" by " + producer);
            w.field("Licence", license.getName());
            w.field("Producer (licensor)", producer + " on FeatureMe");
            w.field("Artist (licensee)", licensee);
            w.field("Price paid", p.paidThroughApple()
                // Apple charges in the buyer's own currency; this is the US price of the product
                ? "Bought in the FeatureMe iPhone app (App Store price " + dollars(p.getPriceCents() + p.getServiceFeeCents()) + " in the US)"
                : dollars(p.getPriceCents()) + " (plus " + dollars(p.getServiceFeeCents()) + " service fee)");
            w.field("Files", String.join(", ", files));
            w.gap(10);

            w.paragraph(license.getIntro());
            for (String term : license.getTerms()) w.bullet(term);
            w.gap(10);
            w.paragraph(license.getClosing());
            if (license.getVersion() != null) {
                w.gap(6);
                w.text(Standard14Fonts.FontName.HELVETICA, 9, license.getVersion(), 0);
            }
            w.close();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    static String dollars(long cents) {
        return "$" + BigDecimal.valueOf(cents).movePointLeft(2).setScale(2).toPlainString();
    }

    /** Only characters the built-in PDF fonts can draw */
    static String printable(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c == '‘' || c == '’') out.append('\'');
            else if (c == '“' || c == '”') out.append('"');
            else if (c == '–' || c == '—') out.append('-');
            else if (c == '·' || (c >= 0x20 && c < 0x7F) || (c >= 0xA0 && c <= 0xFF)) out.append(c);
            else if (Character.isWhitespace(c)) out.append(' ');
            else if (!Character.isLowSurrogate(c)) out.append('?');
        }
        return out.toString();
    }

    /** Writes wrapped lines top to bottom, starting new pages as needed */
    private static final class Writer {
        private final PDDocument doc;
        private PDPageContentStream stream;
        private float y;

        Writer(PDDocument doc) throws IOException {
            this.doc = doc;
            newPage();
        }

        private void newPage() throws IOException {
            if (stream != null) stream.close();
            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            stream = new PDPageContentStream(doc, page);
            y = page.getMediaBox().getHeight() - MARGIN;
        }

        void text(Standard14Fonts.FontName fontName, float size, String text, float after) throws IOException {
            write(new PDType1Font(fontName), size, 0, text);
            y -= after;
        }

        void field(String label, String value) throws IOException {
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            write(bold, 10, 0, label);
            write(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 0, value);
            y -= 6;
        }

        void paragraph(String text) throws IOException {
            write(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11, 0, text);
            y -= 6;
        }

        void bullet(String text) throws IOException {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            float lineTop = y;
            write(font, 11, 14, text);
            stream.beginText();
            stream.setFont(font, 11);
            stream.newLineAtOffset(MARGIN + 2, lineTop - 11);
            stream.showText("-");
            stream.endText();
            y -= 3;
        }

        void gap(float points) {
            y -= points;
        }

        private void write(PDType1Font font, float size, float indent, String text) throws IOException {
            float leading = size * 1.35f;
            for (String line : wrap(font, size, WIDTH - indent, printable(text))) {
                if (y - leading < MARGIN) newPage();
                stream.beginText();
                stream.setFont(font, size);
                stream.newLineAtOffset(MARGIN + indent, y - size);
                stream.showText(line);
                stream.endText();
                y -= leading;
            }
        }

        private static List<String> wrap(PDType1Font font, float size, float width, String text) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (font.getStringWidth(candidate) / 1000 * size <= width || line.isEmpty()) {
                    line.setLength(0);
                    line.append(candidate);
                } else {
                    lines.add(line.toString());
                    line.setLength(0);
                    line.append(word);
                }
            }
            if (!line.isEmpty()) lines.add(line.toString());
            return lines;
        }

        void close() throws IOException {
            stream.close();
        }
    }
}
