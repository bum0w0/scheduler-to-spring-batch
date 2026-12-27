package benchmark;

import batchigi.BatchigiApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = {BatchigiApplication.class, BenchmarkConfig.class},
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.datasource.url=jdbc:h2:mem:benchmark;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
@DirtiesContext
class ExpirationBenchmarkTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void measuresAndResetsBurst() {
        final var buffer = new StringWriter();
        final var benchmark = new ExpirationBenchmark(context, new PrintWriter(buffer));
        benchmark.warmUp();
        benchmark.burst(12, 2);
        final var rows = buffer.toString().lines().toList();
        assertThat(rows).hasSize(3);
        assertThat(rows.get(1)).startsWith("burst,12,1,").contains(",12,12,0,0,0,0,").endsWith(",true");
        assertThat(rows.get(2)).startsWith("burst,12,2,").contains(",12,12,0,0,0,0,").endsWith(",true");
    }

    @Test
    void includesIdleTimeInSteadyLoad() throws InterruptedException {
        final var buffer = new StringWriter();
        final var benchmark = new ExpirationBenchmark(context, new PrintWriter(buffer));
        benchmark.steady(2, 2, 6, Duration.ofMillis(500));
        assertThat(context.getBean(JdbcTemplate.class).queryForObject("SELECT COUNT(*) FROM purchase", Integer.class))
                .isEqualTo(12);
        final var rows = buffer.toString().lines().toList();
        assertThat(rows).hasSize(3);
        final String[] last = rows.getLast().split(",");
        assertThat(Double.parseDouble(last[3])).isGreaterThanOrEqualTo(1000);
        assertThat(Integer.parseInt(last[7])).isGreaterThanOrEqualTo(4);
        assertThat(Double.parseDouble(last[13])).isGreaterThanOrEqualTo(375);
        assertThat(last[14]).isEqualTo("true");
    }

    @Test
    void rejectsInsufficientOrOversizedInputsBeforeDatabaseSetup() {
        for (String minutes : new String[]{"5", "34", "2147483647"}) {
            assertThatThrownBy(() -> ExpirationBenchmark.main(new String[]{"steady", "30000", "5", minutes}))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("준비 시간");
        }
    }
}
