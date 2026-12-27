package benchmark;

import java.util.Arrays;

final class SaleTimes {

    private long[] completion;
    private int count;
    private long last;

    void reset(final int orders) {
        completion = new long[orders];
        count = 0;
        last = 0;
    }

    void record(final long productId, final long now) {
        final int index = Math.toIntExact(productId - 1);
        if (completion[index] != 0) {
            throw new IllegalStateException("중복 판매 재개, productId=" + productId);
        }
        completion[index] = now;
        last = now;
        count++;
    }

    int count() {
        return count;
    }

    double lastSaleMillis(final long start) {
        return count == 0 ? Double.NaN : (last - start) / 1_000_000.0;
    }

    double p95Millis(final long start, final long[] dueMicros) {
        if (count == 0) {
            return Double.NaN;
        }
        final long[] delays = new long[count];
        int next = 0;
        for (int i = 0; i < completion.length; i++) {
            if (completion[i] != 0) {
                delays[next++] = completion[i] - start - dueMicros[i] * 1_000;
            }
        }
        Arrays.sort(delays);
        return delays[(int) Math.ceil(count * 0.95) - 1] / 1_000_000.0;
    }
}
