package com.seedkeepers.transactionservice.event;

import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonFormat;

public record SeedPacketsReserved(UUID eventId, long reservationId, long lotId,
                                  String memberId, int packets,
                                  @JsonFormat(shape = JsonFormat.Shape.STRING) Instant reservedAt) {
}