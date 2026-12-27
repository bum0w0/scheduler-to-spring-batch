package batchigi.product.application;

import batchigi.purchase.event.CanceledPurchaseEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventListener {

    private final ProductService productService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleCanceledPurchase(final CanceledPurchaseEvent event) {
        try {
            productService.resumeSale(event.productId());
        } catch (RuntimeException e) {
            log.error("주문 커밋 후 상품 판매 재개 실패, purchaseId={}, productId={}",
                    event.purchaseId(), event.productId(), e);
        }
    }
}
