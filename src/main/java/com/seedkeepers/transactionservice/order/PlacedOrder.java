package com.seedkeepers.transactionservice.order;

public record PlacedOrder(PurchaseOrder order, boolean created) {
}