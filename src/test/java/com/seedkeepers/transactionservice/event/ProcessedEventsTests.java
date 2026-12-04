package com.seedkeepers.transactionservice.event;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.jdbc.DataJdbcTest;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@DataJdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Import(ProcessedEvents.class)
class ProcessedEventsTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Autowired
    ProcessedEvents processed;

    @Autowired
    JdbcClient jdbc;

    @Test
    void sameEventHasOneEffect() {
        UUID id = UUID.randomUUID();
        assertThat(processed.firstTime(id)).isTrue();
        assertThat(processed.firstTime(id)).isFalse();
        long count = jdbc.sql("SELECT count(*) FROM processed_event WHERE event_id = :id")
                .param("id", id)
                .query(Long.class)
                .single();
        assertThat(count).isEqualTo(1);
    }
}