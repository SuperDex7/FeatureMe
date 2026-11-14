package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.stripe.exception.StripeException;
import com.stripe.model.Account;
import com.stripe.model.AccountLink;
import com.stripe.model.LoginLink;
import com.stripe.model.checkout.Session;
import com.stripe.param.AccountCreateParams;
import com.stripe.param.AccountLinkCreateParams;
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

    /**
     * Checkout for one post. The buyer sees two lines (the post and the service
     * fee); the creator's share goes to their account and the rest stays with
     * FeatureMe.
     */
    public Checkout createPostCheckout(SalePricing.Quote quote, String sellerAccountId, String postTitle,
            String sellerUserName, String buyerEmail, Map<String, String> metadata,
            String successUrl, String cancelUrl) throws StripeException {
        SessionCreateParams.PaymentIntentData.Builder payment = SessionCreateParams.PaymentIntentData.builder()
            .setApplicationFeeAmount(quote.applicationFeeCents())
            .setTransferData(SessionCreateParams.PaymentIntentData.TransferData.builder()
                .setDestination(sellerAccountId).build())
            .setDescription("FeatureMe: " + postTitle + " by " + sellerUserName);
        // The payment only carries ids; the full details stay on the session
        for (String key : new String[] { "kind", "postId", "buyerId", "sellerId" }) {
            if (metadata.get(key) != null) payment.putMetadata(key, metadata.get(key));
        }

        SessionCreateParams.Builder session = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.PAYMENT)
            .setSuccessUrl(successUrl)
            .setCancelUrl(cancelUrl)
            .setCustomerEmail(buyerEmail)
            .setClientReferenceId(metadata.get("buyerId"))
            .setExpiresAt(Instant.now().plusSeconds(60 * 60).getEpochSecond())
            .addLineItem(lineItem(quote.priceCents(), quote.currency(), postTitle, "By " + sellerUserName))
            .addLineItem(lineItem(quote.serviceFeeCents(), quote.currency(), "Service fee",
                "Covers card processing"))
            .setPaymentIntentData(payment.build());
        metadata.forEach(session::putMetadata);

        Session created = Session.create(session.build());
        return new Checkout(created.getId(), created.getUrl());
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
