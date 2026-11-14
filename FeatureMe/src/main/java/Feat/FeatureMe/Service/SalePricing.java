package Feat.FeatureMe.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The money for one sale, all in US cents.
 *
 * The buyer pays the creator's price plus a service fee. The service fee is
 * sized so it covers Stripe's card fee even for an international card, which
 * means FeatureMe's cut and the creator's share are never eaten by card fees:
 *
 *   buyer pays   = price + serviceFee
 *   creator gets = price - cut          (cut = platformFeePercent of price)
 *   FeatureMe    = cut + serviceFee - Stripe's fee
 */
@Component
public class SalePricing {

    private final int platformFeePercent;
    private final long minPriceCents;
    private final long maxPriceCents;
    private final BigDecimal cardFeePercent;
    private final long cardFeeFixedCents;

    public SalePricing(
            @Value("${payments.platform-fee-percent:15}") int platformFeePercent,
            @Value("${payments.min-price-cents:300}") long minPriceCents,
            @Value("${payments.max-price-cents:500000}") long maxPriceCents,
            // Stripe US: 2.9% + 30c, plus 1.5% for international cards. Sizing for the worst case.
            @Value("${payments.card-fee-percent:4.4}") BigDecimal cardFeePercent,
            @Value("${payments.card-fee-fixed-cents:30}") long cardFeeFixedCents) {
        this.platformFeePercent = platformFeePercent;
        this.minPriceCents = minPriceCents;
        this.maxPriceCents = maxPriceCents;
        this.cardFeePercent = cardFeePercent;
        this.cardFeeFixedCents = cardFeeFixedCents;
    }

    /** What one sale costs and where the money goes */
    public record Quote(long priceCents, long serviceFeeCents, long totalCents, long platformCutCents,
            long sellerCents, String currency) {
        /** What FeatureMe keeps from the payment before Stripe's fee (Stripe's application fee) */
        public long applicationFeeCents() {
            return platformCutCents + serviceFeeCents;
        }
    }

    public Quote quote(long priceCents) {
        long cut = BigDecimal.valueOf(priceCents).multiply(BigDecimal.valueOf(platformFeePercent))
            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
        long fee = serviceFeeCents(priceCents);
        return new Quote(priceCents, fee, priceCents + fee, cut, priceCents - cut, "usd");
    }

    /**
     * The smallest fee where the card fee on (price + fee) is still covered:
     * total = (price + fixed) / (1 - percent), rounded up to the cent.
     */
    long serviceFeeCents(long priceCents) {
        BigDecimal keep = BigDecimal.ONE.subtract(cardFeePercent.movePointLeft(2));
        long total = BigDecimal.valueOf(priceCents + cardFeeFixedCents)
            .divide(keep, 0, RoundingMode.CEILING).longValueExact();
        return total - priceCents;
    }

    /**
     * Turns the dollar price a creator typed into cents and checks it's
     * allowed. 0 means "not for sale".
     *
     * @throws IllegalArgumentException with a message fit to show the creator
     */
    public long toValidPriceCents(double dollars) {
        if (Double.isNaN(dollars) || Double.isInfinite(dollars) || dollars < 0) {
            throw new IllegalArgumentException("Enter a valid price.");
        }
        long cents = BigDecimal.valueOf(dollars).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
        if (cents == 0) {
            return 0;
        }
        if (cents < minPriceCents || cents > maxPriceCents) {
            throw new IllegalArgumentException("Prices must be between " + dollars(minPriceCents)
                + " and " + dollars(maxPriceCents) + ".");
        }
        return cents;
    }

    public long minPriceCents() {
        return minPriceCents;
    }

    public long maxPriceCents() {
        return maxPriceCents;
    }

    public int platformFeePercent() {
        return platformFeePercent;
    }

    static String dollars(long cents) {
        return "$" + BigDecimal.valueOf(cents).movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }
}
