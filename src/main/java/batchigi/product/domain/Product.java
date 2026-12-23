package batchigi.product.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Objects;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long sellerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ProductStatus status;

    public static Product create(final Long sellerId) {
        final Product product = new Product();
        product.sellerId = Objects.requireNonNull(sellerId);
        product.status = ProductStatus.ON_SALE;
        return product;
    }

    public void startTrading() {
        if (status != ProductStatus.ON_SALE) {
            throw new IllegalStateException("판매 중인 상품만 거래를 시작할 수 있습니다.");
        }
        status = ProductStatus.TRADING;
    }

    public void resumeSale() {
        validateTrading();
        status = ProductStatus.ON_SALE;
    }

    public void completeSale() {
        validateTrading();
        status = ProductStatus.SOLD_OUT;
    }

    private void validateTrading() {
        if (status != ProductStatus.TRADING) {
            throw new IllegalStateException("거래 중인 상품만 처리할 수 있습니다.");
        }
    }
}
