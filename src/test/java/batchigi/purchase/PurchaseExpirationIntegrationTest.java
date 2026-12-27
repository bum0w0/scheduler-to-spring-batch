package batchigi.purchase;

import batchigi.product.domain.Product;
import batchigi.product.domain.ProductStatus;
import batchigi.product.repository.ProductRepository;
import batchigi.purchase.application.PurchaseExpirationProcessor;
import batchigi.purchase.application.PurchaseExpirationService;
import batchigi.purchase.application.PurchaseExpirationService.ExpirationResult;
import batchigi.purchase.domain.Purchase;
import batchigi.purchase.domain.PurchaseStatus;
import batchigi.purchase.event.CanceledPurchaseEvent;
import batchigi.purchase.event.ReleaseReason;
import batchigi.purchase.repository.PurchaseRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.datasource.url=jdbc:h2:mem:expiration;MODE=PostgreSQL")
@ActiveProfiles("test")
@Import(PurchaseExpirationIntegrationTest.EventProbe.class)
class PurchaseExpirationIntegrationTest {

    private static final LocalDateTime CUTOFF = LocalDateTime.of(2026, 1, 1, 12, 0);

    @Autowired
    private PurchaseExpirationService service;

    @Autowired
    private PurchaseExpirationProcessor processor;

    @Autowired
    private PurchaseRepository purchases;

    @Autowired
    private ProductRepository products;

    @Autowired
    private EventProbe probe;

    // 주문별 커밋과 AFTER_COMMIT을 실제로 실행하기 위해 테스트 전체를 트랜잭션으로 감싸지 않는다.
    @AfterEach
    void cleanUp() {
        probe.events.clear();
        probe.failNextCommit = false;
        purchases.deleteAllInBatch();
        products.deleteAllInBatch();
    }

    @Test
    @DisplayName("기한이 지난 주문만 만료하고 상품 판매를 재개한다. 재실행해도 이벤트는 한 번만 발행된다")
    void expiresOnceAndReleasesProduct() {
        final Purchase overdue = createPurchase(6);
        final Purchase atDeadline = createPurchase(5);

        final ExpirationResult result = service.expireOverduePurchases(CUTOFF);

        assertThat(result).isEqualTo(new ExpirationResult(1, 0, List.of()));
        assertState(overdue, PurchaseStatus.EXPIRED, ProductStatus.ON_SALE);
        assertState(atDeadline, PurchaseStatus.PENDING_PAYMENT, ProductStatus.TRADING);
        assertThat(service.expireOverduePurchases(CUTOFF)).isEqualTo(new ExpirationResult(0, 0, List.of()));
        assertThat(probe.events).containsExactly(new CanceledPurchaseEvent(
                overdue.getId(),
                overdue.getBuyerId(),
                overdue.getSellerId(),
                overdue.getProductId(),
                ReleaseReason.EXPIRED
        ));
    }

    @Test
    @DisplayName("만료 대상 조회 후 결제된 주문은 업데이트하지 않고 취소 이벤트도 발행하지 않는다")
    void skipsWhenPaymentWins() {
        final Purchase purchase = createPurchase(6);
        final Long targetId = purchases.findAllByStatusAndPaymentDueAtBefore(
                PurchaseStatus.PENDING_PAYMENT, CUTOFF).getFirst().getId();
        purchase.pay(CUTOFF.plusSeconds(1));
        purchases.save(purchase);

        assertThat(processor.expire(targetId)).isFalse();
        assertThat(probe.events).isEmpty();
        assertThat(purchases.findById(targetId).orElseThrow().getStatus()).isEqualTo(PurchaseStatus.PAID);
    }

    @Test
    @DisplayName("첫 주문의 커밋이 실패하면 해당 주문과 상품만 그대로 남고 다음 주문은 정상 처리된다")
    void isolatesFailureAndRetriesOnNextRun() {
        final List<Purchase> targets = List.of(createPurchase(7), createPurchase(8));
        probe.failNextCommit = true;

        final ExpirationResult result = service.expireOverduePurchases(CUTOFF);

        // DB 조회 순서에 의존하지 않고 실제로 첫 번째 처리된 주문을 확인한다.
        final Long failedId = probe.events.getFirst().purchaseId();
        assertThat(result).isEqualTo(new ExpirationResult(1, 0, List.of(failedId)));
        for (final Purchase purchase : targets) {
            if (purchase.getId().equals(failedId)) {
                assertState(purchase, PurchaseStatus.PENDING_PAYMENT, ProductStatus.TRADING);
            } else {
                assertState(purchase, PurchaseStatus.EXPIRED, ProductStatus.ON_SALE);
            }
        }

        assertThat(service.expireOverduePurchases(CUTOFF.plusMinutes(1)))
                .isEqualTo(new ExpirationResult(1, 0, List.of()));
        targets.forEach(purchase -> assertState(purchase, PurchaseStatus.EXPIRED, ProductStatus.ON_SALE));
    }

    @Test
    @DisplayName("판매 재개가 실패해도 이미 커밋된 주문은 만료 상태로 남는다")
    void releaseFailureDoesNotUndoExpiration() {
        final Purchase purchase = createPurchase(6);
        final Product product = products.findById(purchase.getProductId()).orElseThrow();
        product.completeSale();
        products.save(product);

        assertThat(service.expireOverduePurchases(CUTOFF)).isEqualTo(new ExpirationResult(1, 0, List.of()));
        assertState(purchase, PurchaseStatus.EXPIRED, ProductStatus.SOLD_OUT);
    }

    private Purchase createPurchase(final int minutesAgo) {
        final Product product = Product.create(2L);
        product.startTrading();
        products.save(product);
        final LocalDateTime purchasedAt = CUTOFF.minusMinutes(minutesAgo);
        return purchases.save(Purchase.create(1L, product.getSellerId(), product.getId(), purchasedAt));
    }

    private void assertState(
            final Purchase purchase,
            final PurchaseStatus orderStatus,
            final ProductStatus productStatus
    ) {
        assertThat(purchases.findById(purchase.getId()).orElseThrow().getStatus()).isEqualTo(orderStatus);
        assertThat(products.findById(purchase.getProductId()).orElseThrow().getStatus()).isEqualTo(productStatus);
    }

    static class EventProbe {
        private final List<CanceledPurchaseEvent> events = new ArrayList<>();
        private boolean failNextCommit;

        @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
        public void beforeCommit(final CanceledPurchaseEvent event) {
            events.add(event);
            if (failNextCommit) {
                failNextCommit = false;
                throw new IllegalStateException("테스트용 주문 커밋 실패");
            }
        }
    }
}
