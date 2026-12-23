package batchigi.purchase.repository;

import batchigi.purchase.domain.Purchase;
import batchigi.purchase.domain.PurchaseStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PurchaseRepository extends JpaRepository<Purchase, Long> {

    List<Purchase> findAllByStatusAndPaymentDueAtBefore(PurchaseStatus status, LocalDateTime cutoff);

    // 만료 대상 조회 후 결제가 완료된 주문은 건너뛴다. 벌크 UPDATE에서는 버전도 직접 증가시킨다.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Purchase p
               set p.status = batchigi.purchase.domain.PurchaseStatus.EXPIRED,
                   p.version = p.version + 1
             where p.id = :purchaseId
               and p.status = batchigi.purchase.domain.PurchaseStatus.PENDING_PAYMENT
            """)
    int expireIfPending(@Param("purchaseId") Long purchaseId);
}
