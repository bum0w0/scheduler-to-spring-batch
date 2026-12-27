package batchigi.purchase.application;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "purchase.expiration.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class PurchaseExpirationScheduler {

    private final PurchaseExpirationService expirationService;

    @Scheduled(fixedDelay = 60_000)
    public void expireOverduePurchases() {
        expirationService.expireOverduePurchases(LocalDateTime.now());
    }
}
