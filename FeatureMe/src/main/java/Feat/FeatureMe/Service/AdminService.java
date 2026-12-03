package Feat.FeatureMe.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.stripe.Stripe;
import com.stripe.exception.StripeException;
import com.stripe.model.Dispute;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.PurchaseReport;
import Feat.FeatureMe.Entity.SaleShare;
import Feat.FeatureMe.Entity.User;

/** What the admin page shows: buyer reports, and money that needs a look */
@Service
public class AdminService {

    /** Statuses of a dispute that still needs answering or a decision */
    private static final Set<String> OPEN_DISPUTES = Set.of("needs_response", "warning_needs_response",
        "under_review", "warning_under_review");

    private final MongoTemplate mongoTemplate;
    private final PostPurchaseService purchases;
    private final StripeConnectGateway stripe;
    private final int payoutHoldDays;

    public AdminService(MongoTemplate mongoTemplate, PostPurchaseService purchases, StripeConnectGateway stripe,
            @Value("${payments.payout-hold-days:7}") int payoutHoldDays) {
        this.mongoTemplate = mongoTemplate;
        this.purchases = purchases;
        this.stripe = stripe;
        this.payoutHoldDays = payoutHoldDays;
    }

    // ---- Reports -----------------------------------------------------------

    /** A report with what the buyer paid, to judge it and find it in Stripe */
    public record AdminReport(String id, String postId, String postTitle, String reporterUserName,
            String sellerUserName, String reason, String details, String status, String createdAt,
            String purchaseId, String tier, long paidCents, String saleStatus, String paymentIntentId,
            String note, String closedBy, String closedAt) { }

    public List<AdminReport> reports(boolean open, int page, int size) {
        Criteria which = open ? Criteria.where("status").is(PurchaseReport.OPEN)
            : Criteria.where("status").ne(PurchaseReport.OPEN);
        Query query = new Query(which).with(Sort.by(open ? Sort.Direction.ASC : Sort.Direction.DESC,
            open ? "createdAt" : "closedAt")).skip((long) page * size).limit(size);
        List<AdminReport> out = new ArrayList<>();
        for (PurchaseReport r : mongoTemplate.find(query, PurchaseReport.class)) {
            PostPurchase p = mongoTemplate.findOne(new Query(Criteria.where("buyerId").is(r.getReporterId())
                .and("postId").is(r.getPostId())).with(Sort.by(Sort.Direction.DESC, "createdAt")), PostPurchase.class);
            out.add(new AdminReport(r.getId(), r.getPostId(), r.getPostTitle(), r.getReporterUserName(),
                r.getSellerUserName(), r.getReason(), r.getDetails(), r.getStatus(), text(r.getCreatedAt()),
                p == null ? null : p.getId(), p == null ? null : p.getTier(),
                p == null ? 0 : p.getPriceCents() + p.getServiceFeeCents(), p == null ? null : p.getStatus(),
                p == null ? null : p.getPaymentIntentId(), r.getNote(), r.getClosedBy(), text(r.getClosedAt())));
        }
        return out;
    }

    public long openReportCount() {
        return mongoTemplate.count(new Query(Criteria.where("status").is(PurchaseReport.OPEN)), PurchaseReport.class);
    }

    /** Resolved (acted on, e.g. refunded) or dismissed (nothing wrong), with a note for later */
    public void closeReport(String reportId, String outcome, String note, User admin) {
        if (!PurchaseReport.RESOLVED.equals(outcome) && !PurchaseReport.DISMISSED.equals(outcome)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Choose resolved or dismissed.");
        }
        String text = note == null ? "" : note.strip();
        long changed = mongoTemplate.updateFirst(
            new Query(Criteria.where("_id").is(reportId).and("status").is(PurchaseReport.OPEN)),
            new Update().set("status", outcome).set("note", text.length() > 1000 ? text.substring(0, 1000) : text)
                .set("closedBy", admin.getUserName()).set("closedAt", Instant.now()),
            PurchaseReport.class).getModifiedCount();
        if (changed == 0) {
            boolean exists = mongoTemplate.exists(new Query(Criteria.where("_id").is(reportId)), PurchaseReport.class);
            throw exists ? new SaleException(HttpStatus.CONFLICT, "This report was already closed.")
                : new SaleException(HttpStatus.NOT_FOUND, "Report not found.");
        }
    }

    // ---- Money -------------------------------------------------------------

    /** A creator's part of a sale that should have been sent, or taken back, by now */
    public record StuckShare(String purchaseId, String postId, String postTitle, String userName, long cents,
            String soldAt, String paymentIntentId) { }

    public record OpenDispute(String id, long amountCents, String reason, String status, String dueBy,
            String paymentIntentId, String postTitle, String buyerUserName) { }

    public record Totals(long sales, long refunds, long disputes, long buyersPaidCents, long creatorsCents,
            long featureMeCents, long onHoldCents) { }

    public record Money(List<StuckShare> overdue, List<StuckShare> notTakenBack, List<OpenDispute> disputes,
            boolean disputesUnavailable, Totals last30Days, int payoutHoldDays, String stripeDashboard) { }

    public Money money(Instant now) {
        // Paying runs hourly once the hold is over, so a day past it means something's wrong
        Instant overdueBefore = now.minus(Duration.ofDays(payoutHoldDays + 1L));
        List<StuckShare> overdue = new ArrayList<>();
        for (PostPurchase p : purchases.sharesDue(overdueBefore)) {
            for (SaleShare s : p.getShares()) {
                if (s.getTransferId() == null && s.getCents() > 0) overdue.add(stuck(p, s));
            }
        }
        List<StuckShare> notTakenBack = new ArrayList<>();
        for (PostPurchase p : purchases.sharesToTakeBack()) {
            // Taken back as soon as the refund comes in; only ones that failed for an hour are a problem
            if (p.getUpdatedAt() != null && p.getUpdatedAt().isAfter(now.minus(Duration.ofHours(1)))) continue;
            for (SaleShare s : p.getShares()) {
                if (s.getTransferId() != null && !s.isReversed()) notTakenBack.add(stuck(p, s));
            }
        }

        List<OpenDispute> disputes = new ArrayList<>();
        boolean disputesUnavailable = false;
        try {
            for (Dispute d : stripe.recentDisputes()) {
                if (!OPEN_DISPUTES.contains(d.getStatus())) continue;
                PostPurchase p = d.getPaymentIntent() == null ? null
                    : purchases.byPaymentIntent(d.getPaymentIntent()).stream().findFirst().orElse(null);
                Long due = d.getEvidenceDetails() == null ? null : d.getEvidenceDetails().getDueBy();
                disputes.add(new OpenDispute(d.getId(), d.getAmount() == null ? 0 : d.getAmount(), d.getReason(),
                    d.getStatus(), due == null ? null : Instant.ofEpochSecond(due).toString(), d.getPaymentIntent(),
                    p == null ? null : p.getPostTitle(), p == null ? null : p.getBuyerUserName()));
            }
            disputes.sort((a, b) -> String.valueOf(a.dueBy()).compareTo(String.valueOf(b.dueBy())));
        } catch (StripeException | RuntimeException e) {
            System.err.println("Admin: couldn't list disputes: " + e.getMessage());
            disputesUnavailable = true;
        }

        return new Money(overdue, notTakenBack, disputes, disputesUnavailable, totals(now), payoutHoldDays,
            dashboardBase());
    }

    private Totals totals(Instant now) {
        List<PostPurchase> recent = mongoTemplate.find(new Query(Criteria.where("createdAt")
            .gte(now.minus(Duration.ofDays(30)))), PostPurchase.class);
        long sales = 0, refunds = 0, disputes = 0, paid = 0, creators = 0, featureMe = 0;
        for (PostPurchase p : recent) {
            switch (String.valueOf(p.getStatus())) {
                case PostPurchase.REFUNDED -> refunds++;
                case PostPurchase.DISPUTED -> disputes++;
                case PostPurchase.PAID -> {
                    sales++;
                    paid += p.getPriceCents() + p.getServiceFeeCents();
                    creators += creatorsCents(p);
                    featureMe += p.getPlatformCutCents();
                }
                default -> { }
            }
        }
        // Creators' money not sent yet, from any date (sent once the hold is over; disputed sales wait too)
        long onHold = 0;
        for (PostPurchase p : purchases.sharesDue(now)) {
            for (SaleShare s : p.getShares()) if (s.getTransferId() == null) onHold += s.getCents();
        }
        return new Totals(sales, refunds, disputes, paid, creators, featureMe, onHold);
    }

    private static long creatorsCents(PostPurchase p) {
        if (p.getShares() == null || p.getShares().isEmpty()) return p.getSellerCents();
        return p.getShares().stream().mapToLong(SaleShare::getCents).sum();
    }

    private static StuckShare stuck(PostPurchase p, SaleShare s) {
        return new StuckShare(p.getId(), p.getPostId(), p.getPostTitle(), s.getUserName(), s.getCents(),
            text(p.getCreatedAt()), p.getPaymentIntentId());
    }

    /** Links go to the dashboard for the keys the server runs with (test or live) */
    static String dashboardBase() {
        String key = Stripe.apiKey == null ? "" : Stripe.apiKey;
        boolean live = key.startsWith("sk_live_") || key.startsWith("rk_live_");
        return live ? "https://dashboard.stripe.com" : "https://dashboard.stripe.com/test";
    }

    private static String text(Instant time) {
        return time == null ? null : time.toString();
    }
}
