package com.seedkeepers.transactionservice.order;

import java.util.UUID;

public class OrderPendingException extends RuntimeException {

    private final UUID orderId;

    public OrderPendingException(UUID orderId, Throwable cause) {
        super("Catalog did not confirm order " + orderId, cause);
        this.orderId = orderId;
    }

    public UUID orderId() {
        return orderId;
    }
}