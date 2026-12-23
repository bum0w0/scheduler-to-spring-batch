package batchigi.product;

import batchigi.product.domain.Product;
import batchigi.product.domain.ProductStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class ProductTest {

    @Test
    @DisplayName("거래 중인 상품은 중복 거래할 수 없고 판매 재개 후 다시 거래할 수 있다")
    void allowsNewTradeOnlyAfterRelease() {
        final Product product = Product.create(1L);
        product.startTrading();
        assertThatIllegalStateException().isThrownBy(product::startTrading);

        product.resumeSale();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.ON_SALE);
        product.startTrading();
        assertThat(product.getStatus()).isEqualTo(ProductStatus.TRADING);
    }

    @Test
    @DisplayName("판매 완료된 상품은 만료 처리로 판매가 재개되지 않는다")
    void cannotReleaseSoldProduct() {
        final Product product = Product.create(1L);
        product.startTrading();
        product.completeSale();

        assertThatIllegalStateException().isThrownBy(product::resumeSale);
        assertThat(product.getStatus()).isEqualTo(ProductStatus.SOLD_OUT);
    }
}
