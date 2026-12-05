package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import Feat.FeatureMe.Entity.LicenseText;
import Feat.FeatureMe.Entity.PostPurchase;

@DisplayName("Licence PDF")
class LicensePdfTest {

    private static PostPurchase purchase() {
        PostPurchase p = new PostPurchase();
        p.setId("pur_1");
        p.setPostTitle("Night Drive 🌙");
        p.setTier("PREMIUM");
        p.setSellerUserName("seller");
        p.setBuyerUserName("buyer");
        p.setBuyerName("Jane Doe");
        p.setPriceCents(5000);
        p.setServiceFeeCents(262);
        p.setMp3Key("k1");
        p.setWavKey("k2");
        p.setCreatedAt(Instant.parse("2026-11-14T12:00:00Z"));
        return p;
    }

    private static String text(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }

    @Test
    @DisplayName("prints the wording saved at purchase, not today's template")
    void usesSavedWording() throws Exception {
        PostPurchase p = purchase();
        p.setLicense(new LicenseText("Old template v0", "Premium lease", false, "Old intro:",
            List.of("Up to 100 streams (old term)"), "Old closing."));
        String text = text(LicensePdf.render(p));
        assertThat(text).contains("Up to 100 streams (old term)").contains("Old template v0")
            .doesNotContain("Up to 500,000 streams");
        assertThat(text).contains("Jane Doe").contains("$50.00").contains("MP3, WAV");
    }

    @Test
    @DisplayName("purchases without a saved copy fall back to the current template")
    void fallsBack() throws Exception {
        String text = text(LicensePdf.render(purchase()));
        assertThat(text).contains("Up to 500,000 streams").contains("Prod. by seller")
            .contains(LicenseTier.TEMPLATE_VERSION).contains("Non-exclusive licence agreement");
    }

    @Test
    @DisplayName("refunded and disputed licences say so at the top")
    void marksInvalid() throws Exception {
        PostPurchase p = purchase();
        assertThat(text(LicensePdf.render(p))).doesNotContain("REFUNDED").doesNotContain("ON HOLD");
        p.setStatus(PostPurchase.REFUNDED);
        assertThat(text(LicensePdf.render(p))).contains("REFUNDED: this purchase was refunded");
        p.setStatus(PostPurchase.DISPUTED);
        assertThat(text(LicensePdf.render(p))).contains("ON HOLD: the payment is disputed");
    }
}
