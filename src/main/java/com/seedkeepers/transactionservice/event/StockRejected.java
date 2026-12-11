package com.seedkeepers.transactionservice.event;

import java.time.Instant;
import java.util.UUID;

public record StockRejected(UUID eventId, UUID orderId, long lotId, String reason, Instant rejectedAt) {
}