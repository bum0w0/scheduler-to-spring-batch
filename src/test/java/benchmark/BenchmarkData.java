package benchmark;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.stream.IntStream;

final class BenchmarkData {

    // DB의 시각과 JVM의 시계 차이가 측정에 들어가지 않도록 결제 기한과 조회 기준을 같은 축에 둔다.
    static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0);
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final BenchmarkConfig.Schema schema;

    BenchmarkData(final JdbcTemplate jdbc, final TransactionTemplate transaction, final BenchmarkConfig.Schema schema) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.schema = schema;
        if (!schema.name.equals(jdbc.queryForObject("SELECT current_schema()", String.class))) {
            throw new IllegalStateException("측정 전용 스키마 연결 실패");
        }
    }

    void seed(final long[] dueMicros) {
        transaction.executeWithoutResult(status -> {
            if (schema.source.getUrl().startsWith("jdbc:postgresql:")) {
                jdbc.execute("TRUNCATE TABLE " + schema.name + ".purchase, " + schema.name + ".product");
            } else {
                // H2는 외래 키로 연결된 두 테이블의 동시 TRUNCATE를 지원하지 않는다.
                jdbc.update("DELETE FROM " + schema.name + ".purchase");
                jdbc.update("DELETE FROM " + schema.name + ".product");
            }
            final var ids = IntStream.rangeClosed(1, dueMicros.length).boxed().toList();
            jdbc.batchUpdate("INSERT INTO product (id, seller_id, status) VALUES (?, 2, 'TRADING')",
                    ids, 1000, (ps, id) -> ps.setInt(1, id));
            jdbc.batchUpdate("""
                    INSERT INTO purchase (id, version, buyer_id, seller_id, product_id, status,
                                          purchased_at, payment_due_at)
                    VALUES (?, 0, 1, 2, ?, 'PENDING_PAYMENT', ?, ?)
                    """, ids, 1000, (ps, id) -> {
                final LocalDateTime due = BASE.plusNanos(dueMicros[id - 1] * 1_000);
                ps.setInt(1, id);
                ps.setInt(2, id);
                ps.setObject(3, due.minusMinutes(5));
                ps.setObject(4, due);
            });
        });
    }

    Counts counts(final LocalDateTime at) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS total,
                       COUNT(CASE WHEN p.status = 'EXPIRED' THEN 1 END) AS expired,
                       COUNT(CASE WHEN p.status = 'EXPIRED' AND i.status = 'ON_SALE' THEN 1 END) AS resumed,
                       COUNT(CASE WHEN p.status = 'PENDING_PAYMENT' AND p.payment_due_at < ? THEN 1 END) AS backlog
                  FROM purchase p JOIN product i ON p.product_id = i.id
                """, (rs, row) -> new Counts(rs.getInt("total"), rs.getInt("expired"),
                rs.getInt("resumed"), rs.getInt("backlog")), at);
    }

    record Counts(int total, int expired, int resumed, int backlog) {
    }
}
