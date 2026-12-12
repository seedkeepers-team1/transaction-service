package com.seedkeepers.transactionservice.event;

import java.time.Instant;
import java.util.UUID;

public record StockAllocated(UUID eventId, UUID orderId, long lotId, int packets, Instant allocatedAt) {
}