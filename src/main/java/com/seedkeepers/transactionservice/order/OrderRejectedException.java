package com.seedkeepers.transactionservice.order;

public class OrderRejectedException extends RuntimeException {

    private final String failureCode;

    public OrderRejectedException(String failureCode) {
        super("Order rejected: " + failureCode);
        this.failureCode = failureCode;
    }

    public String failureCode() {
        return failureCode;
    }
}