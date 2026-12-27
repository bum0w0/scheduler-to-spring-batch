package benchmark;

import batchigi.BatchigiApplication;
import batchigi.purchase.application.PurchaseExpirationService;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static benchmark.BenchmarkData.BASE;

public final class ExpirationBenchmark {

    private static final Duration DELAY = Duration.ofSeconds(60);
    private static final int MAX_ORDERS = 1_000_000;

    private final BenchmarkData data;
    private final SaleTimes times;
    private final PurchaseExpirationService service;
    private final PrintWriter csv;

    ExpirationBenchmark(final ApplicationContext context, final PrintWriter csv) {
        this.data = new BenchmarkData(context.getBean(JdbcTemplate.class), context.getBean(TransactionTemplate.class),
                context.getBean(BenchmarkConfig.Schema.class));
        this.times = context.getBean(SaleTimes.class);
        this.service = context.getBean(PurchaseExpirationService.class);
        this.csv = csv;
        csv.println("mode,size_or_rate,run,elapsed_ms,job_ms,last_sale_ms,expired,resumed,unrestored,"
                + "backlog,skipped_in_run,failed_in_run,resumed_per_min,p95_ms,valid");
    }

    public static void main(final String[] args) throws Exception {
        final boolean steady = args.length > 0 && "steady".equals(args[0]);
        if (steady ? args.length < 3 || args.length > 4
                : args.length == 0 || !"burst".equals(args[0]) || args.length > 3) {
            throw new IllegalArgumentException(
                    "burst [건수] [반복 횟수] 또는 steady <분당 만료 건수> <실행 횟수> [준비할 주문 분량(분)]");
        }
        final int size = args.length >= 2 ? Integer.parseInt(args[1]) : 100;
        final int runs = args.length >= 3 ? Integer.parseInt(args[2]) : 3;
        if (size < 1 || size > MAX_ORDERS || runs < 1 || runs > 100) {
            throw new IllegalArgumentException("준비 데이터는 1~100만 건, 실행 횟수는 1~100회로 지정하세요.");
        }
        final int minutes = args.length == 4 ? Integer.parseInt(args[3]) : 2 * runs;
        if (steady && (minutes <= runs || (long) size * minutes > MAX_ORDERS)) {
            throw new IllegalArgumentException("준비 시간은 조회 횟수보다 길고 총 주문 수는 100만 건 이하여야 합니다.");
        }

        try (var context = new SpringApplicationBuilder(BatchigiApplication.class, BenchmarkConfig.class)
                .web(WebApplicationType.NONE)
                .run("--spring.profiles.active=local", "--purchase.expiration.scheduling-enabled=false",
                        "--spring.sql.init.mode=always", "--spring.jpa.hibernate.ddl-auto=validate")) {
            final Path directory = Files.createDirectories(Path.of("build", "benchmarks"));
            final Path file = Files.createTempFile(directory, String.join("-", args) + "-", ".csv");
            System.out.println("결과 파일 " + file.toAbsolutePath());
            try (var csv = new PrintWriter(Files.newBufferedWriter(file))) {
                final var benchmark = new ExpirationBenchmark(context, csv);
                benchmark.warmUp();
                if (steady) {
                    System.out.printf("만료 대상 준비 %d분 분량, 총 %d건%n", minutes, size * minutes);
                    benchmark.steady(size, runs, minutes, DELAY);
                } else {
                    for (int count : args.length == 1 ? new int[]{100, 1000, 10000} : new int[]{size}) {
                        benchmark.burst(count, runs);
                    }
                }
            }
        }
    }

    private static long[] overdue(final int size) {
        final long[] due = new long[size];
        Arrays.fill(due, -1);
        return due;
    }

    void warmUp() {
        final long[] due = overdue(100);
        prepare(due);
        service.expireOverduePurchases(BASE);
        if (times.count() != due.length || data.counts(BASE).resumed() != due.length) {
            throw new IllegalStateException("워밍업 중 상품 복구 건수가 일치하지 않습니다.");
        }
    }

    private void prepare(final long[] due) {
        data.seed(due);
        times.reset(due.length);
        if (data.counts(BASE).total() != due.length) {
            throw new IllegalStateException("초기 주문과 상품 건수가 일치하지 않습니다.");
        }
    }

    void burst(final int size, final int repeats) {
        final long[] due = overdue(size);
        for (int run = 1; run <= repeats; run++) {
            prepare(due);
            measure("burst", size, run, due, System.nanoTime(), 0);
        }
    }

    void steady(final int rate, final int cycles, final int minutes, final Duration interval) throws InterruptedException {
        final long period = interval.toNanos();
        final long[] due = new long[rate * minutes];
        for (int i = 0; i < due.length; i++) {
            due[i] = (long) ((i + 0.5) * interval.toMillis() * 1_000 / rate);
        }
        prepare(due);
        final long start = System.nanoTime();
        long finished = start;
        for (int cycle = 1; cycle <= cycles; cycle++) {
            // 집계 시간은 60초 대기에 포함한다.
            TimeUnit.NANOSECONDS.sleep(finished + period - System.nanoTime());
            finished = measure("steady", rate, cycle, due, start, period);
        }
    }

    private static String decimal(final double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private long measure(final String mode, final int size, final int run, final long[] due,
                         final long start, final long period) {
        final int previouslyResumed = times.count();
        final long jobStart = System.nanoTime();
        final long cutoffMicros = (jobStart - start) / 1_000;
        final var result = service.expireOverduePurchases(BASE.plusNanos(cutoffMicros * 1_000));
        final long finish = System.nanoTime();
        final long elapsed = finish - start;
        final var counts = data.counts(BASE.plusNanos(elapsed / 1_000 * 1_000));
        final boolean exhausted = period > 0 && elapsed >= period * (due.length / size);
        final int missing = counts.expired() - counts.resumed();
        final boolean valid = !exhausted && counts.resumed() == times.count() && missing == 0
                && result.expired() == times.count() - previouslyResumed
                && result.failedIds().isEmpty() && result.skipped() == 0
                && (period > 0 || counts.resumed() == size);

        final String lastSale = period == 0 ? decimal(times.lastSaleMillis(start)) : "";
        final String throughput = period > 0 ? decimal(counts.resumed() * (double) DELAY.toNanos() / elapsed) : "";
        final String p95 = period > 0 ? decimal(times.p95Millis(start, due)) : "";
        csv.printf(Locale.ROOT, "%s,%d,%d,%.3f,%.3f,%s,%d,%d,%d,%d,%d,%d,%s,%s,%b%n",
                mode, size, run, elapsed / 1e6, (finish - jobStart) / 1e6, lastSale,
                counts.expired(), counts.resumed(), missing, counts.backlog(), result.skipped(),
                result.failedIds().size(), throughput, p95, valid);
        if (csv.checkError()) {
            throw new IllegalStateException("측정 결과 파일 쓰기 실패");
        }
        final String metric = period == 0 ? "마지막 판매 재개 " + lastSale + "ms"
                : "처리량 " + throughput + "건/분  p95 " + p95 + "ms";
        System.out.printf(Locale.ROOT, "%s %d / %d회차  만료 %d건  판매 재개 %d건  미처리 %d건  %s%n",
                mode, size, run, counts.expired(), counts.resumed(), counts.backlog(), metric);
        if (!valid) {
            throw new IllegalStateException(exhausted ? "준비한 주문 소진. steady의 마지막 인자에 더 긴 준비 시간(분)을 지정하세요."
                    : "만료 처리 또는 판매 재개 결과가 일치하지 않습니다. CSV와 오류 로그를 확인하세요.");
        }
        return finish;
    }
}
