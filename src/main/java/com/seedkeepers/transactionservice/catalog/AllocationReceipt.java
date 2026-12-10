package com.seedkeepers.transactionservice.catalog;

import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AllocationReceipt(UUID orderId, long lotId, int packets) {
}