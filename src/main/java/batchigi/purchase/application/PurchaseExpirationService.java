package batchigi.purchase.application;

import batchigi.purchase.domain.Purchase;
import batchigi.purchase.domain.PurchaseStatus;
import batchigi.purchase.repository.PurchaseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseExpirationService {

    private final PurchaseRepository purchaseRepository;
    private final PurchaseExpirationProcessor processor;

    @Transactional(readOnly = true)
    public ExpirationResult expireOverduePurchases(final LocalDateTime cutoff) {
        final List<Purchase> overdue = purchaseRepository.findAllByStatusAndPaymentDueAtBefore(
                PurchaseStatus.PENDING_PAYMENT, cutoff);

        int expired = 0;
        int skipped = 0;
        final List<Long> failedIds = new ArrayList<>();

        for (final Purchase purchase : overdue) {
            final Long purchaseId = purchase.getId();
            try {
                if (processor.expire(purchaseId)) {
                    expired++;
                } else {
                    skipped++;
                }
            } catch (RuntimeException e) {
                failedIds.add(purchaseId);
                log.error("주문 만료 실패, purchaseId={}", purchaseId, e);
            }
        }

        log.info("주문 만료 처리 완료, 대상={}, 만료={}, 상태 변경으로 건너뜀={}, 실패={}, 실패 ID={}",
                overdue.size(), expired, skipped, failedIds.size(), failedIds);
        return new ExpirationResult(expired, skipped, List.copyOf(failedIds));
    }

    public record ExpirationResult(int expired, int skipped, List<Long> failedIds) {
    }
}
