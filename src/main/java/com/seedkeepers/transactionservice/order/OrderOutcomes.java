package com.seedkeepers.transactionservice.order;

import com.seedkeepers.transactionservice.event.ProcessedEvents;
import com.seedkeepers.transactionservice.event.StockAllocated;
import com.seedkeepers.transactionservice.event.StockRejected;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OrderOutcomes {

    private static final Logger log = LoggerFactory.getLogger(OrderOutcomes.class);

    private final PurchaseOrderRepository orders;
    private final ProcessedEvents processed;

    public OrderOutcomes(PurchaseOrderRepository orders, ProcessedEvents processed) {
        this.orders = orders;
        this.processed = processed;
    }

    @Transactional
    public void allocated(StockAllocated event) {
        if (!processed.firstTime(event.eventId())) {
            log.info("Duplicate event {}: ignored", event.eventId());
            return;
        }
        if (orders.markConfirmed(event.orderId())) {
            log.info("Order {} CONFIRMED", event.orderId());
        }
    }

    @Transactional
    public void rejected(StockRejected event) {
        if (!processed.firstTime(event.eventId())) {
            log.info("Duplicate event {}: ignored", event.eventId());
            return;
        }
        if (orders.markRejected(event.orderId(), event.reason())) {
            log.info("Order {} REJECTED ({})", event.orderId(), event.reason());
        }
    }
}