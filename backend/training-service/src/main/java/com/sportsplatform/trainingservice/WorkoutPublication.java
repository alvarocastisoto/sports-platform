package com.sportsplatform.trainingservice;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.support.ProducerListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class WorkoutPublication {
    @Bean
    ProducerListener<Object, Object> producerListener() {
        // Spring's default error listener can log the record value. The relay handles its future.
        return new ProducerListener<>() {};
    }

    @Bean
    @ConditionalOnProperty(name = "training.outbox.scheduling-enabled", matchIfMissing = true)
    PublicationJob workoutPublicationJob(WorkoutRelay relay, JdbcClient jdbc) {
        return new PublicationJob(relay, jdbc);
    }

    record PublicationJob(WorkoutRelay relay, JdbcClient jdbc) implements HealthIndicator {
        @Scheduled(fixedDelay = 1000)
        void publish() {
            for (int i = 0; i < 50; i++) {
                if (!relay.publishNext()) break;
            }
        }

        @Scheduled(fixedDelay = 3600000)
        void expirePublished() {
            jdbc.sql("DELETE FROM workout_outbox WHERE published_at < now() - interval '7 days'").update();
        }

        @Override
        public Health health() {
            return jdbc.sql("""
                    SELECT count(*) AS pending, count(*) FILTER (WHERE quarantined) AS quarantined,
                           coalesce(extract(epoch FROM now() - min(created_at)), 0) AS age,
                           bool_or(attempts > 0) AS failed
                    FROM workout_outbox WHERE published_at IS NULL
                    """).query((rs, row) -> {
                long age = rs.getLong("age");
                var status = rs.getBoolean("failed") || age > 300 ? Health.status("DEGRADED") : Health.up();
                return status.withDetail("pending", rs.getLong("pending"))
                        .withDetail("quarantined", rs.getLong("quarantined"))
                        .withDetail("oldestSeconds", age).build();
            }).single();
        }
    }
}
