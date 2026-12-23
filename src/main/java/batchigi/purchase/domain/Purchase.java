package batchigi.purchase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "purchase")
public class Purchase {

    private static final Duration PAYMENT_WINDOW = Duration.ofMinutes(5);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private Long buyerId;

    @Column(nullable = false)
    private Long sellerId;

    @Column(nullable = false)
    private Long productId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PurchaseStatus status;

    @Column(nullable = false)
    private LocalDateTime purchasedAt;

    @Column(nullable = false)
    private LocalDateTime paymentDueAt;

    private LocalDateTime paidAt;

    public static Purchase create(
            final Long buyerId,
            final Long sellerId,
            final Long productId,
            final LocalDateTime purchasedAt
    ) {
        final Purchase purchase = new Purchase();
        purchase.buyerId = Objects.requireNonNull(buyerId);
        purchase.sellerId = Objects.requireNonNull(sellerId);
        purchase.productId = Objects.requireNonNull(productId);
        purchase.purchasedAt = Objects.requireNonNull(purchasedAt);
        purchase.paymentDueAt = purchasedAt.plus(PAYMENT_WINDOW);
        purchase.status = PurchaseStatus.PENDING_PAYMENT;
        return purchase;
    }

    public void pay(final LocalDateTime paidAt) {
        if (status != PurchaseStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("결제 대기 중인 주문만 결제할 수 있습니다.");
        }
        this.paidAt = Objects.requireNonNull(paidAt);
        this.status = PurchaseStatus.PAID;
    }
}
