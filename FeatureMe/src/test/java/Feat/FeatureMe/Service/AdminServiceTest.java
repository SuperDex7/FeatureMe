package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;

import com.mongodb.client.result.UpdateResult;
import com.stripe.exception.ApiConnectionException;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.PurchaseReport;
import Feat.FeatureMe.Entity.SaleShare;
import Feat.FeatureMe.Entity.User;

@DisplayName("Admin page data")
class AdminServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final PostPurchaseService purchases = mock(PostPurchaseService.class);
    private final StripeConnectGateway stripe = mock(StripeConnectGateway.class);
    private final AdminService service = new AdminService(mongo, purchases, stripe, 7);
    private final Instant now = Instant.parse("2026-12-02T12:00:00Z");

    private static User boss() {
        User u = new User();
        u.setId("boss-id");
        u.setUserName("boss");
        return u;
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((SaleException) e).status();
    }

    @Test
    @DisplayName("closing a report needs resolved or dismissed, and only works once")
    void closeReport() {
        assertThatThrownBy(() -> service.closeReport("r1", "DELETED", "", boss()))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(PurchaseReport.class)))
            .thenReturn(UpdateResult.acknowledged(1, 1L, null), UpdateResult.acknowledged(0, 0L, null));
        service.closeReport("r1", PurchaseReport.RESOLVED, "  Refunded in Stripe  ", boss());

        when(mongo.exists(any(Query.class), eq(PurchaseReport.class))).thenReturn(true);
        assertThatThrownBy(() -> service.closeReport("r1", PurchaseReport.DISMISSED, "", boss()))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    private static PostPurchase sale(String id, String status, Instant at, SaleShare... shares) {
        PostPurchase p = new PostPurchase();
        p.setId(id);
        p.setPostTitle("Night Drive");
        p.setStatus(status);
        p.setCreatedAt(at);
        p.setUpdatedAt(at);
        p.setPriceCents(5000);
        p.setServiceFeeCents(260);
        p.setPlatformCutCents(750);
        p.setShares(new ArrayList<>(List.of(shares)));
        return p;
    }

    private static SaleShare share(String user, long cents, String transferId, boolean reversed) {
        SaleShare s = new SaleShare(user, user, "acct_" + user, cents);
        s.setTransferId(transferId);
        s.setReversed(reversed);
        return s;
    }

    @Test
    @DisplayName("lists payments a day past the hold, refunds not taken back after an hour, and 30-day totals")
    void money() throws Exception {
        PostPurchase late = sale("p1", PostPurchase.PAID, now.minus(Duration.ofDays(9)),
            share("author", 3000, null, false), share("feat", 1250, "tr_1", false));
        when(purchases.sharesDue(now.minus(Duration.ofDays(8)))).thenReturn(List.of(late));
        PostPurchase fresh = sale("p2", PostPurchase.PAID, now.minus(Duration.ofDays(2)), share("author", 4250, null, false));
        when(purchases.sharesDue(now)).thenReturn(List.of(late, fresh));

        PostPurchase stuck = sale("p3", PostPurchase.REFUNDED, now.minus(Duration.ofHours(3)),
            share("author", 4250, "tr_2", false));
        PostPurchase justRefunded = sale("p4", PostPurchase.REFUNDED, now.minus(Duration.ofMinutes(5)),
            share("author", 4250, "tr_3", false));
        when(purchases.sharesToTakeBack()).thenReturn(List.of(stuck, justRefunded));
        when(stripe.recentDisputes()).thenThrow(new ApiConnectionException("down"));
        when(mongo.find(any(Query.class), eq(PostPurchase.class))).thenReturn(List.of(late, fresh, stuck));

        AdminService.Money money = service.money(now);

        assertThat(money.overdue()).extracting(AdminService.StuckShare::userName).containsExactly("author");
        assertThat(money.notTakenBack()).extracting(AdminService.StuckShare::purchaseId).containsExactly("p3");
        assertThat(money.disputesUnavailable()).isTrue();
        assertThat(money.last30Days().sales()).isEqualTo(2);
        assertThat(money.last30Days().refunds()).isEqualTo(1);
        assertThat(money.last30Days().buyersPaidCents()).isEqualTo(2 * 5260);
        assertThat(money.last30Days().creatorsCents()).isEqualTo(4250 + 4250);
        assertThat(money.last30Days().featureMeCents()).isEqualTo(1500);
        assertThat(money.last30Days().onHoldCents()).isEqualTo(3000 + 4250);
    }

    @Test
    @DisplayName("only listed user ids are admins, and others are told it doesn't exist")
    void access() {
        AdminAccess access = new AdminAccess(" boss-id , ,other ");
        assertThat(access.isAdmin(boss())).isTrue();
        User fan = new User();
        fan.setId("fan-id");
        assertThat(access.isAdmin(fan)).isFalse();
        assertThat(access.isAdmin(null)).isFalse();
        assertThat(new AdminAccess("").isAdmin(boss())).isFalse();
        assertThatThrownBy(() -> access.require(fan)).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
