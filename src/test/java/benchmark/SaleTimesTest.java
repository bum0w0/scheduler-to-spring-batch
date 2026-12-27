package benchmark;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SaleTimesTest {

    @Test
    void calculatesNearestRankUsingEachProductsDeadline() {
        final SaleTimes times = new SaleTimes();
        final long[] deadlines = new long[21];
        final long start = 10_000_000L;
        times.reset(21);
        // 20개는 기한보다 1~20ms 늦게 복구하고 나머지 한 상품은 복구되지 않은 상태다.
        for (int i = 1; i <= 20; i++) {
            deadlines[i - 1] = i * 1000L;
            times.record(i, start + i * 2_000_000L);
        }

        assertThat(times.count()).isEqualTo(20);
        assertThat(times.lastSaleMillis(start)).isEqualTo(40);
        assertThat(times.p95Millis(start, deadlines)).isEqualTo(19);
    }
}
