package batchigi.purchase;

import batchigi.purchase.domain.Purchase;
import batchigi.purchase.domain.PurchaseStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class PurchaseTest {

    private static final LocalDateTime ORDERED_AT = LocalDateTime.of(2026, 1, 1, 23, 58);

    @Test
    @DisplayName("주문은 결제 대기로 시작하고 결제 기한은 주문 시각으로부터 5분 뒤다")
    void createsPendingPurchase() {
        final Purchase purchase = Purchase.create(1L, 2L, 3L, ORDERED_AT);

        assertThat(purchase.getStatus()).isEqualTo(PurchaseStatus.PENDING_PAYMENT);
        assertThat(purchase.getPaymentDueAt()).isEqualTo(ORDERED_AT.plusMinutes(5));
        assertThat(purchase.getPaidAt()).isNull();
    }

    @Test
    @DisplayName("이미 결제한 주문은 다시 결제해도 결제 시각이 바뀌지 않는다")
    void rejectsDuplicatePayment() {
        final Purchase purchase = Purchase.create(1L, 2L, 3L, ORDERED_AT);
        purchase.pay(ORDERED_AT.plusMinutes(2));

        assertThatIllegalStateException().isThrownBy(() -> purchase.pay(ORDERED_AT.plusMinutes(3)));
        assertThat(purchase.getStatus()).isEqualTo(PurchaseStatus.PAID);
        assertThat(purchase.getPaidAt()).isEqualTo(ORDERED_AT.plusMinutes(2));
    }
}
