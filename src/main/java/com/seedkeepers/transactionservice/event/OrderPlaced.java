package com.seedkeepers.transactionservice.event;

import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonFormat;

public record OrderPlaced(UUID eventId, UUID orderId, String memberId, long lotId, int packets,
                          @JsonFormat(shape = JsonFormat.Shape.STRING) Instant placedAt) {
}