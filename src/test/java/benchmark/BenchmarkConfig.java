package benchmark;

import batchigi.product.application.ProductService;
import com.zaxxer.hikari.HikariDataSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.NameMatchMethodPointcut;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

@Configuration(proxyBeanMethods = false)
class BenchmarkConfig {

    @Bean
    Schema schema(final Environment env) {
        final String url = env.getRequiredProperty("spring.datasource.url");
        if (!url.startsWith("jdbc:postgresql://127.0.0.1:") && !url.startsWith("jdbc:h2:mem:")) {
            throw new IllegalArgumentException("측정에는 로컬 PostgreSQL 또는 테스트용 H2만 사용할 수 있습니다.");
        }
        return new Schema(new DriverManagerDataSource(url,
                env.getRequiredProperty("spring.datasource.username"),
                env.getRequiredProperty("spring.datasource.password")));
    }

    @Bean
    HikariDataSource dataSource(final Schema schema) {
        final HikariDataSource pool = new HikariDataSource();
        pool.setJdbcUrl(schema.source.getUrl());
        pool.setUsername(schema.source.getUsername());
        pool.setPassword(schema.source.getPassword());
        pool.setSchema(schema.name);
        return pool;
    }

    // 트랜잭션 인터셉터 바깥에서 정상 반환을 관찰하므로 상품 커밋 실패는 집계되지 않는다.
    @Bean
    static DefaultPointcutAdvisor saleCommitAdvisor(final SaleTimes times) {
        final NameMatchMethodPointcut pointcut = new NameMatchMethodPointcut();
        pointcut.setClassFilter(ProductService.class::isAssignableFrom);
        pointcut.setMappedName("resumeSale");
        final MethodInterceptor interceptor = invocation -> {
            final Object result = invocation.proceed();
            times.record((Long) invocation.getArguments()[0], System.nanoTime());
            return result;
        };
        final DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(pointcut, interceptor);
        advisor.setOrder(0);
        return advisor;
    }

    @Bean
    static SaleTimes saleTimes() {
        return new SaleTimes();
    }

    // 매 실행마다 새 스키마를 소유한다. 풀을 닫은 뒤 이번에 생성한 스키마만 제거한다.
    static final class Schema implements AutoCloseable {
        final String name = "bench_" + UUID.randomUUID().toString().replace("-", "");
        final DriverManagerDataSource source;

        Schema(final DriverManagerDataSource source) {
            this.source = source;
            new JdbcTemplate(source).execute("CREATE SCHEMA " + name);
            System.out.println("측정 전용 스키마 " + name);
        }

        @Override
        public void close() {
            new JdbcTemplate(source).execute("DROP SCHEMA " + name + " CASCADE");
        }
    }
}
