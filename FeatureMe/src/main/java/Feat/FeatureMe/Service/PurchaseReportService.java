package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.resend.Resend;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.model.CreateEmailOptions;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.PurchaseReport;
import Feat.FeatureMe.Entity.User;

/**
 * "Not as described" reports from buyers. Stored for review and, if
 * app.reports-email is set, emailed there. Creators are paid a week
 * after the sale (SellingService.PAYOUT_HOLD_DAYS), so a refund before then
 * has nothing to take back.
 */
@Service
public class PurchaseReportService {

    public static final Set<String> REASONS = Set.of("WRONG_FILE", "BAD_QUALITY", "NOT_THEIR_BEAT", "OTHER");

    private final MongoTemplate mongoTemplate;
    private final PostPurchaseService purchases;
    private final String reportsEmail;
    private final String resendKey;

    public PurchaseReportService(MongoTemplate mongoTemplate, PostPurchaseService purchases,
            @Value("${app.reports-email:}") String reportsEmail,
            @Value("${resend.api.key:}") String resendKey) {
        this.mongoTemplate = mongoTemplate;
        this.purchases = purchases;
        this.reportsEmail = reportsEmail;
        this.resendKey = resendKey;
    }

    public void report(String postId, String reason, String details, User buyer) {
        if (reason == null || !REASONS.contains(reason)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Pick what's wrong.");
        }
        List<PostPurchase> bought = purchases.paidPurchases(buyer.getId(), postId);
        if (bought.isEmpty()) {
            throw new SaleException(HttpStatus.FORBIDDEN, "Only buyers can report a purchase.");
        }
        PostPurchase p = bought.get(0);
        PurchaseReport report = new PurchaseReport();
        report.setPostId(postId);
        report.setPostTitle(p.getPostTitle());
        report.setReporterId(buyer.getId());
        report.setReporterUserName(buyer.getUserName());
        report.setSellerId(p.getSellerId());
        report.setSellerUserName(p.getSellerUserName());
        report.setReason(reason);
        String text = details == null ? "" : details.strip();
        report.setDetails(text.length() > 2000 ? text.substring(0, 2000) : text);
        report.setStatus(PurchaseReport.OPEN);
        report.setCreatedAt(Instant.now());
        try {
            mongoTemplate.insert(report);
        } catch (DuplicateKeyException e) {
            throw new SaleException(HttpStatus.CONFLICT, "You've already reported this. We'll be in touch.");
        }
        System.out.println("Report: " + buyer.getUserName() + " reported post " + postId + " (" + reason + ")");
        email(report);
    }

    private void email(PurchaseReport r) {
        if (reportsEmail.isBlank() || resendKey.isBlank()) return;
        String body = "<p><b>" + esc(r.getReporterUserName()) + "</b> reported <b>" + esc(r.getPostTitle())
            + "</b> by " + esc(r.getSellerUserName()) + " (post " + esc(r.getPostId()) + ").</p>"
            + "<p>Reason: " + esc(r.getReason()) + "</p><p>" + esc(r.getDetails()) + "</p>"
            + "<p>Refund from the Stripe dashboard if it's valid. If the creator has been paid, "
            + "their part is taken back automatically.</p>";
        try {
            new Resend(resendKey).emails().send(CreateEmailOptions.builder()
                .from("Reports@featureme.co").to(reportsEmail)
                .subject("Purchase report: " + r.getPostTitle()).html(body).build());
        } catch (ResendException | RuntimeException e) {
            System.err.println("Report email failed: " + e.getMessage());
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
