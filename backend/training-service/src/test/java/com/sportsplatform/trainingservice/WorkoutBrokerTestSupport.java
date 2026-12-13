package com.sportsplatform.trainingservice;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
abstract class WorkoutBrokerTestSupport {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");
    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0")
            .withEnv("KAFKA_MESSAGE_MAX_BYTES", "4194304");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("TRAINING_DB_URL", POSTGRES::getJdbcUrl);
        registry.add("TRAINING_DB_USERNAME", POSTGRES::getUsername);
        registry.add("TRAINING_DB_PASSWORD", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }
}
