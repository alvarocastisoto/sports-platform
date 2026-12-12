package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
                "spring.liquibase.enabled=false"
        }
)
class TrainingServiceApplicationTest {

    @Test
    void contextLoads() {
    }
}
