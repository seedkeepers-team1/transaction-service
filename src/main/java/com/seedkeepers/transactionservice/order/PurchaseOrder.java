package com.seedkeepers.transactionservice.order;

import java.time.OffsetDateTime;
import java.util.UUID;

public record PurchaseOrder(UUID orderId, String memberId, long lotId, int packets, String growingPlan,
                            OrderStatus status, String failureCode,
                            OffsetDateTime createdAt, OffsetDateTime updatedAt) {
    public boolean matches(String memberId, OrderRequest request) {
        return this.memberId.equals(memberId)
                && lotId == request.lotId()
                && packets == request.packets()
                && growingPlan.equals(request.growingPlan());
    }
}