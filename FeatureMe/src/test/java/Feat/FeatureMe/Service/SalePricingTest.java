package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Sale pricing")
class SalePricingTest {

    private final SalePricing pricing = new SalePricing(15, 300, 50000, new BigDecimal("4.4"), 30);

    @Test
    @DisplayName("a $3 sale: buyer pays $3.46, creator gets $2.55, FeatureMe keeps the cut after card fees")
    void minimumSale() {
        SalePricing.Quote q = pricing.quote(300);
        assertThat(q.serviceFeeCents()).isEqualTo(46);
        assertThat(q.totalCents()).isEqualTo(346);
        assertThat(q.platformCutCents()).isEqualTo(45);
        assertThat(q.sellerCents()).isEqualTo(255);
        assertThat(q.applicationFeeCents()).isEqualTo(91);
        // US card: 2.9% + 30c of $3.46 = 40c, so FeatureMe nets 51c (its 45c cut and 6c spare)
        long usCardFee = Math.round(346 * 0.029) + 30;
        assertThat(q.applicationFeeCents() - usCardFee).isEqualTo(51);
    }

    @Test
    @DisplayName("the service fee covers even an international card fee at every price, so the 15% cut is never eaten")
    void feeAlwaysCoversCardFee() {
        for (long price = 300; price <= 50000; price++) {
            SalePricing.Quote q = pricing.quote(price);
            double worstCardFee = q.totalCents() * 0.044 + 30;
            assertThat((double) q.serviceFeeCents()).as("price %d", price).isGreaterThanOrEqualTo(worstCardFee);
            assertThat(q.sellerCents() + q.platformCutCents()).isEqualTo(price);
            assertThat(q.applicationFeeCents()).isLessThan(q.totalCents());
        }
    }

    @Test
    @DisplayName("the cut rounds to the nearest cent")
    void cutRounding() {
        assertThat(pricing.quote(333).platformCutCents()).isEqualTo(50); // 49.95
        assertThat(pricing.quote(1000).platformCutCents()).isEqualTo(150);
        assertThat(pricing.quote(1999).sellerCents()).isEqualTo(1699); // cut 299.85 -> 300
    }

    @Test
    @DisplayName("prices: 0 means free, otherwise $3 to $500, rounded to the cent")
    void priceValidation() {
        assertThat(pricing.toValidPriceCents(0)).isZero();
        assertThat(pricing.toValidPriceCents(3)).isEqualTo(300);
        assertThat(pricing.toValidPriceCents(4.99)).isEqualTo(499);
        assertThat(pricing.toValidPriceCents(4.999)).isEqualTo(500);
        assertThat(pricing.toValidPriceCents(500)).isEqualTo(50000);
        assertThatThrownBy(() -> pricing.toValidPriceCents(2.99)).hasMessageContaining("$3.00 and $500.00");
        assertThatThrownBy(() -> pricing.toValidPriceCents(500.01)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pricing.toValidPriceCents(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pricing.toValidPriceCents(Double.NaN)).isInstanceOf(IllegalArgumentException.class);
    }
}
