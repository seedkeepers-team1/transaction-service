package com.seedkeepers.transactionservice.event;

import java.util.function.Consumer;
import com.seedkeepers.transactionservice.order.OrderOutcomes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EventConsumers {

    private static final Logger log = LoggerFactory.getLogger(EventConsumers.class);

    @Bean
    Consumer<SeedPacketsReserved> seedPacketsReserved(ProcessedEvents processed) {
        return event -> {
            if (!processed.firstTime(event.eventId())) {
                log.info("Duplicate event {}: ignored", event.eventId());
                return;
            }
            log.info("SeedPacketsReserved received: {}", event);
        };
    }

    @Bean
    Consumer<StockAllocated> stockAllocated(OrderOutcomes outcomes) {
        return outcomes::allocated;
    }

    @Bean
    Consumer<StockRejected> stockRejected(OrderOutcomes outcomes) {
        return outcomes::rejected;
    }
}