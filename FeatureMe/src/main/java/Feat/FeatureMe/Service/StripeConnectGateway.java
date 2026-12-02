package Feat.FeatureMe.Service;

import java.time.Instant;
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
import com.stripe.param.AccountUpdateParams;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.TransferCreateParams;
import com.stripe.param.TransferReversalCollectionCreateParams;
import com.stripe.param.checkout.SessionCreateParams;

/**
 * The Stripe calls behind selling, kept in one place so the rest can be
 * tested without Stripe.
 *
 * Creators get Stripe Express accounts: Stripe runs their sign-up (identity,
 * bank details, tax forms) and their payouts. Sales are destination charges:
 * the payment is made on FeatureMe's account, Stripe moves the creator's share
 * to their account, and FeatureMe keeps the application fee.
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
            .setSettings(AccountCreateParams.Settings.builder()
                .setPayouts(AccountCreateParams.Settings.Payouts.builder()
                    .setSchedule(AccountCreateParams.Settings.Payouts.Schedule.builder()
                        .setDelayDays(PAYOUT_DELAY_DAYS)
                        .setInterval(AccountCreateParams.Settings.Payouts.Schedule.Interval.DAILY)
                        .build())
                    .build())
                .build())
            .putMetadata("featuremeUserId", userId)
            .build();
        return Account.create(params).getId();
    }

    /**
     * Creators' money waits this many days before it's paid out, so a refund
     * for a scam or a bad file can still come out of the sale.
     */
    public static final long PAYOUT_DELAY_DAYS = 7;

    /** Puts the payout hold on an account made before it existed */
    public void ensurePayoutDelay(String accountId) throws StripeException {
        Account account = Account.retrieve(accountId);
        Long current = account.getSettings() == null || account.getSettings().getPayouts() == null
            || account.getSettings().getPayouts().getSchedule() == null
            ? null : account.getSettings().getPayouts().getSchedule().getDelayDays();
        if (current != null && current >= PAYOUT_DELAY_DAYS) return;
        account.update(AccountUpdateParams.builder()
            .setSettings(AccountUpdateParams.Settings.builder()
                .setPayouts(AccountUpdateParams.Settings.Payouts.builder()
                    .setSchedule(AccountUpdateParams.Settings.Payouts.Schedule.builder()
                        .setDelayDays(PAYOUT_DELAY_DAYS)
                        .setInterval(AccountUpdateParams.Settings.Payouts.Schedule.Interval.DAILY)
                        .build())
                    .build())
                .build())
            .build());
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
     * licence and the service fee); the creator's share goes to their account
     * and the rest stays with FeatureMe. When a sale is split, sellerAccountId
     * is null: the whole payment goes to FeatureMe, and transferShare pays each
     * person their part afterwards. With a termsMessage the buyer has to
     * tick it before paying (Stripe refuses this unless a terms of service URL
     * is set in its dashboard).
     */
    public Checkout createPostCheckout(SalePricing.Quote quote, String sellerAccountId, String postTitle,
            String licenseName, String sellerUserName, String buyerEmail, Map<String, String> metadata,
            String successUrl, String cancelUrl, String termsMessage) throws StripeException {
        SessionCreateParams.PaymentIntentData.Builder payment = SessionCreateParams.PaymentIntentData.builder()
            .setDescription("FeatureMe: " + postTitle + " by " + sellerUserName + " (" + licenseName + ")");
        if (sellerAccountId != null) {
            payment.setApplicationFeeAmount(quote.applicationFeeCents())
                .setTransferData(SessionCreateParams.PaymentIntentData.TransferData.builder()
                    .setDestination(sellerAccountId).build());
        }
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
    public void expireCheckout(String sessionId) throws StripeException {
        Session session = Session.retrieve(sessionId);
        if ("open".equals(session.getStatus())) {
            session.expire();
        }
    }

    /**
     * Gives the buyer all their money back, taking the creator's share and
     * FeatureMe's fee back too. Asking twice for the same payment refunds it once.
     * A split payment has neither on it; its transfers are reversed one by one.
     */
    public void refundInFull(String paymentIntentId, String reason, boolean split) throws StripeException {
        RefundCreateParams.Builder refund = RefundCreateParams.builder()
            .setPaymentIntent(paymentIntentId)
            .putMetadata("reason", reason);
        if (!split) {
            refund.setReverseTransfer(true).setRefundApplicationFee(true);
        }
        Refund.create(refund.build(), RequestOptions.builder().setIdempotencyKey("refund-" + paymentIntentId).build());
    }

    /** The charge behind a payment, which the shares' transfers are tied to */
    public String chargeOf(String paymentIntentId) throws StripeException {
        return PaymentIntent.retrieve(paymentIntentId).getLatestCharge();
    }

    /**
     * Pays one person's part of a split sale out of the buyer's payment.
     * Asking twice for the same payment and person pays once.
     *
     * @return the transfer's id
     */
    public String transferShare(String paymentIntentId, String chargeId, String accountId, String userId, long cents,
            String currency) throws StripeException {
        return Transfer.create(TransferCreateParams.builder()
            .setAmount(cents)
            .setCurrency(currency)
            .setDestination(accountId)
            .setSourceTransaction(chargeId)
            .putMetadata("userId", userId)
            .build(), RequestOptions.builder().setIdempotencyKey("share-" + paymentIntentId + "-" + userId).build()).getId();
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
