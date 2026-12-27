package batchigi.purchase.application;

import batchigi.purchase.domain.Purchase;
import batchigi.purchase.event.CanceledPurchaseEvent;
import batchigi.purchase.event.ReleaseReason;
import batchigi.purchase.repository.PurchaseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class PurchaseExpirationProcessor {

    private final PurchaseRepository purchaseRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expire(final Long purchaseId) {
        final Purchase purchase = purchaseRepository.findById(purchaseId)
                .orElseThrow(() -> new IllegalStateException("주문을 찾을 수 없습니다. purchaseId=" + purchaseId));

        if (purchaseRepository.expireIfPending(purchaseId) == 0) {
            return false;
        }

        eventPublisher.publishEvent(new CanceledPurchaseEvent(
                purchaseId,
                purchase.getBuyerId(),
                purchase.getSellerId(),
                purchase.getProductId(),
                ReleaseReason.EXPIRED
        ));
        return true;
    }
}
