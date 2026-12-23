package batchigi.purchase;

import batchigi.product.domain.Product;
import batchigi.product.repository.ProductRepository;
import batchigi.purchase.domain.Purchase;
import batchigi.purchase.domain.PurchaseStatus;
import batchigi.purchase.repository.PurchaseRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class PurchaseRepositoryTest {

    private static final LocalDateTime CUTOFF = LocalDateTime.of(2026, 1, 1, 12, 0);

    @Autowired
    private PurchaseRepository purchases;

    @Autowired
    private ProductRepository products;

    @Test
    @DisplayName("결제 기한이 조회 시각보다 이른 결제 대기 주문만 찾는다")
    void selectsOnlyOverduePendingPurchases() {
        final Purchase overdue = createPurchase(CUTOFF.minusMinutes(6));
        createPurchase(CUTOFF.minusMinutes(5));
        createPurchase(CUTOFF.minusMinutes(4));
        final Purchase paid = createPurchase(CUTOFF.minusMinutes(8));
        paid.pay(CUTOFF.minusMinutes(7));

        assertThat(findOverdue()).extracting(Purchase::getId).containsExactly(overdue.getId());
    }

    @Test
    @DisplayName("조회 후 결제가 완료된 주문은 만료 대상에서 제외한다")
    void skipsPaymentCompletedAfterLookup() {
        final Purchase purchase = createPurchase(CUTOFF.minusMinutes(6));
        final Long id = findOverdue().getFirst().getId();
        purchase.pay(CUTOFF.plusSeconds(1));
        purchases.flush();

        assertThat(purchases.expireIfPending(id)).isZero();
        assertThat(purchases.findById(id).orElseThrow().getStatus()).isEqualTo(PurchaseStatus.PAID);
    }

    @Test
    @DisplayName("만료는 한 번만 성공하고 버전도 한 번만 증가한다")
    void expiresOnceAndRejectsPayment() {
        final Purchase purchase = createPurchase(CUTOFF.minusMinutes(6));
        final Long id = purchase.getId();
        final long version = purchase.getVersion();

        assertThat(purchases.expireIfPending(id)).isOne();
        assertThat(purchases.expireIfPending(id)).isZero();

        final Purchase expired = purchases.findById(id).orElseThrow();
        assertThat(expired.getVersion()).isEqualTo(version + 1);
        assertThat(expired.getStatus()).isEqualTo(PurchaseStatus.EXPIRED);
        assertThatIllegalStateException().isThrownBy(() -> expired.pay(CUTOFF));
        assertThat(findOverdue()).isEmpty();
    }

    @Test
    @DisplayName("만료 전에 읽은 주문으로 뒤늦게 결제를 저장하면 버전 충돌이 발생한다")
    void rejectsStalePaymentAfterExpiration() {
        final Purchase beforeExpiration = createPurchase(CUTOFF.minusMinutes(6));

        assertThat(purchases.expireIfPending(beforeExpiration.getId())).isOne();
        // 벌크 UPDATE로 영속성 컨텍스트가 비워져 기존 객체에는 이전 버전이 남아 있다.
        beforeExpiration.pay(CUTOFF);

        assertThatThrownBy(() -> purchases.saveAndFlush(beforeExpiration))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    private Purchase createPurchase(final LocalDateTime purchasedAt) {
        final Product product = Product.create(2L);
        product.startTrading();
        products.save(product);
        return purchases.save(Purchase.create(1L, product.getSellerId(), product.getId(), purchasedAt));
    }

    private List<Purchase> findOverdue() {
        return purchases.findAllByStatusAndPaymentDueAtBefore(PurchaseStatus.PENDING_PAYMENT, CUTOFF);
    }
}
