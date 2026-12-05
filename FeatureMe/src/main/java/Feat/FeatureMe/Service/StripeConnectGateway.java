package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.stripe.exception.StripeException;
import com.stripe.model.Account;
import com.stripe.model.AccountLink;
import com.stripe.model.LoginLink;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.Transfer;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.AccountCreateParams;
import com.stripe.param.AccountLinkCreateParams;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.TransferCreateParams;
import com.stripe.param.TransferListParams;
import com.stripe.param.TransferReversalCollectionCreateParams;
import com.stripe.param.checkout.SessionCreateParams;

/**
 * The Stripe calls behind selling, kept in one place so the rest can be
 * tested without Stripe.
 *
 * Creators get Stripe Express accounts: Stripe runs their sign-up (identity,
 * bank details, tax forms) and their payouts. Sales are separate
 * charges and transfers: the payment is made on FeatureMe's account, and after
 * the hold each person's part is transferred to theirs. FeatureMe keeps the rest.
 */
@Component
public class StripeConnectGateway {

    /** Whether Stripe will let us send this account money */
    public record AccountState(boolean canReceive, boolean detailsSubmitted, boolean payoutsEnabled) { }

    public record Checkout(String id, String url) { }

    public String createExpressAccount(String email, String userId, String profileUrl) throws StripeException {
        AccountCreateParams.BusinessProfile.Builder profile = AccountCreateParams.BusinessProfile.builder()
            .setMcc("5815") // digital goods: music
            .setProductDescription("Music sold on FeatureMe");
        // Stripe rejects URLs it can't reach (e.g. localhost while testing); the description covers it then
        if (isPublicUrl(profileUrl)) {
            profile.setUrl(profileUrl);
        }
        AccountCreateParams params = AccountCreateParams.builder()
            .setType(AccountCreateParams.Type.EXPRESS)
            .setCountry("US")
            .setEmail(email)
            .setCapabilities(AccountCreateParams.Capabilities.builder()
                .setTransfers(AccountCreateParams.Capabilities.Transfers.builder().setRequested(true).build())
                .build())
            .setBusinessProfile(profile.build())
            .putMetadata("featuremeUserId", userId)
            .build();
        return Account.create(params).getId();
    }

    static boolean isPublicUrl(String url) {
        if (url == null || !url.startsWith("https://")) return false;
        String host = java.net.URI.create(url).getHost();
        return host != null && !host.equals("localhost") && !host.startsWith("127.") && host.contains(".");
    }

    public String onboardingLink(String accountId, String refreshUrl, String returnUrl) throws StripeException {
        return AccountLink.create(AccountLinkCreateParams.builder()
            .setAccount(accountId)
            .setRefreshUrl(refreshUrl)
            .setReturnUrl(returnUrl)
            .setType(AccountLinkCreateParams.Type.ACCOUNT_ONBOARDING)
            .build()).getUrl();
    }

    /** One-time link to the creator's Stripe Express dashboard (payouts, bank details, tax forms) */
    public String dashboardLink(String accountId) throws StripeException {
        return LoginLink.createOnAccount(accountId).getUrl();
    }

    public AccountState accountState(String accountId) throws StripeException {
        return accountState(Account.retrieve(accountId));
    }

    public static AccountState accountState(Account account) {
        boolean transfers = account.getCapabilities() != null
            && "active".equals(account.getCapabilities().getTransfers());
        return new AccountState(transfers,
            Boolean.TRUE.equals(account.getDetailsSubmitted()),
            Boolean.TRUE.equals(account.getPayoutsEnabled()));
    }

    /** How long a buyer has to pay; Stripe's minimum is 30 minutes */
    public static final long CHECKOUT_LIFETIME_SECONDS = 31 * 60;

    /**
     * Checkout for one licence of a post. The buyer sees two lines (the
     * licence and the service fee). The whole payment goes to FeatureMe, and
     * transferShare pays each person their part once the hold is over. With a termsMessage the buyer has to
     * tick it before paying (Stripe refuses this unless a terms of service URL
     * is set in its dashboard).
     */
    public Checkout createPostCheckout(SalePricing.Quote quote, String postTitle,
            String licenseName, String sellerUserName, String buyerEmail, Map<String, String> metadata,
            String successUrl, String cancelUrl, String termsMessage) throws StripeException {
        SessionCreateParams.PaymentIntentData.Builder payment = SessionCreateParams.PaymentIntentData.builder()
            .setDescription("FeatureMe: " + postTitle + " by " + sellerUserName + " (" + licenseName + ")");
        // The payment only carries ids; the full details stay on the session
        for (String key : new String[] { "kind", "postId", "tier", "buyerId", "sellerId" }) {
            if (metadata.get(key) != null) payment.putMetadata(key, metadata.get(key));
        }

        SessionCreateParams.Builder session = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            // Cards (and Apple/Google Pay) only: the service fee is sized for card fees, and others can cost more
            .addAllowedPaymentMethodType(SessionCreateParams.AllowedPaymentMethodType.CARD)
            .setSuccessUrl(successUrl)
            .setCancelUrl(cancelUrl)
            .setCustomerEmail(buyerEmail)
            .setClientReferenceId(metadata.get("buyerId"))
            .setExpiresAt(Instant.now().plusSeconds(CHECKOUT_LIFETIME_SECONDS).getEpochSecond())
            .addLineItem(lineItem(quote.priceCents(), quote.currency(), postTitle + " (" + licenseName + ")",
                "By " + sellerUserName))
            .addLineItem(lineItem(quote.serviceFeeCents(), quote.currency(), "Service fee",
                "FeatureMe service fee"))
            .setPaymentIntentData(payment.build());
        metadata.forEach(session::putMetadata);
        if (termsMessage != null) {
            session
                .setConsentCollection(SessionCreateParams.ConsentCollection.builder()
                    .setTermsOfService(SessionCreateParams.ConsentCollection.TermsOfService.REQUIRED)
                    .build())
                .setCustomText(SessionCreateParams.CustomText.builder()
                    .setTermsOfServiceAcceptance(SessionCreateParams.CustomText.TermsOfServiceAcceptance.builder()
                        .setMessage(termsMessage).build())
                    .build());
        }

        Session created = Session.create(session.build());
        return new Checkout(created.getId(), created.getUrl());
    }

    /** Ends an unpaid checkout early (a buyer backing out of an exclusive frees it for others) */
    /** The 100 newest disputes on the platform account (the admin page shows the open ones) */
    public List<com.stripe.model.Dispute> recentDisputes() throws StripeException {
        return com.stripe.model.Dispute.list(com.stripe.param.DisputeListParams.builder().setLimit(100L).build()).getData();
    }

    public void expireCheckout(String sessionId) throws StripeException {
        Session session = Session.retrieve(sessionId);
        if ("open".equals(session.getStatus())) {
            session.expire();
        }
    }

    /**
     * Gives the buyer all their money back. Asking twice for the same payment
     * refunds it once. Sales made before everyone was paid by transfers took the
     * creator's share with the charge, so theirs (and the fee) comes back here;
     * later sales' transfers are reversed one by one.
     */
    public void refundInFull(String paymentIntentId, String reason, boolean byTransfers) throws StripeException {
        RefundCreateParams.Builder refund = RefundCreateParams.builder()
            .setPaymentIntent(paymentIntentId)
            .putMetadata("reason", reason);
        if (!byTransfers) {
            refund.setReverseTransfer(true).setRefundApplicationFee(true);
        }
        Refund.create(refund.build(), RequestOptions.builder().setIdempotencyKey("refund-" + paymentIntentId).build());
    }

    /** The charge behind a payment, which the shares' transfers are tied to */
    public String chargeOf(String paymentIntentId) throws StripeException {
        return PaymentIntent.retrieve(paymentIntentId).getLatestCharge();
    }

    /**
     * Pays one person's part of a sale out of the buyer's payment. Asking twice
     * for the same payment and person pays once: Stripe's idempotency keys
     * only last a day or so, so past transfers are looked up too.
     *
     * @param chargeId the buyer's charge, or null for an in-app (Apple) sale
     * @param soldAt when the buyer paid
     * @return the transfer's id
     */
    public String transferShare(String paymentIntentId, String chargeId, String accountId, String userId, long cents,
            String currency, Instant soldAt) throws StripeException {
        TransferListParams since = TransferListParams.builder().setDestination(accountId).setLimit(100L)
            .setCreated(TransferListParams.Created.builder().setGte(soldAt.getEpochSecond()).build()).build();
        for (Transfer earlier : Transfer.list(since).autoPagingIterable()) {
            boolean sameSale = chargeId != null ? chargeId.equals(earlier.getSourceTransaction())
                : paymentIntentId.equals(earlier.getMetadata().get("sale"));
            if (sameSale && userId.equals(earlier.getMetadata().get("userId"))) {
                return earlier.getId();
            }
        }
        TransferCreateParams.Builder transfer = TransferCreateParams.builder()
            .setAmount(cents)
            .setCurrency(currency)
            .setDestination(accountId)
            .putMetadata("userId", userId)
            .putMetadata("sale", paymentIntentId);
        // Card sales pay out of the buyer's charge; in-app (Apple) sales have none, so they come from
        // FeatureMe's Stripe balance, which must have the money in it (Apple pays FeatureMe's bank, not Stripe)
        if (chargeId != null) transfer.setSourceTransaction(chargeId);
        return Transfer.create(transfer.build(),
            RequestOptions.builder().setIdempotencyKey("share-" + paymentIntentId + "-" + userId).build()).getId();
    }

    /** Takes a share back after a refund or lost dispute */
    public void reverseTransfer(String transferId) throws StripeException {
        Transfer transfer = Transfer.retrieve(transferId);
        if (Boolean.TRUE.equals(transfer.getReversed())) return; // already done (e.g. by hand)
        transfer.getReversals().create(TransferReversalCollectionCreateParams.builder().build(),
            RequestOptions.builder().setIdempotencyKey("reverse-" + transferId).build());
    }

    private static SessionCreateParams.LineItem lineItem(long cents, String currency, String name, String description) {
        return SessionCreateParams.LineItem.builder()
            .setQuantity(1L)
            .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                .setCurrency(currency)
                .setUnitAmount(cents)
                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                    .setName(name)
                    .setDescription(description)
                    .build())
                .build())
            .build();
    }
}
