package com.seedkeepers.transactionservice.order;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.seedkeepers.transactionservice.event.OrderPlaced;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final PurchaseOrderRepository orders;
    private final ApplicationEventPublisher events;

    public OrderService(PurchaseOrderRepository orders, ApplicationEventPublisher events) {
        this.orders = orders;
        this.events = events;
    }

    @Transactional
    public PlacedOrder place(String memberId, OrderRequest request) {
        boolean isNew = orders.insertPending(memberId, request);
        PurchaseOrder order = orders.findById(request.orderId()).orElseThrow();
        if (!isNew && !order.matches(memberId, request)) {
            throw new OrderConflictException("This order id was already used for a different order");
        }
        if (order.status() == OrderStatus.PENDING) {
            events.publishEvent(new OrderPlaced(UUID.randomUUID(), order.orderId(), order.memberId(),
                    order.lotId(), order.packets(), Instant.now()));
        }
        return new PlacedOrder(order, isNew);
    }

    public List<PurchaseOrder> myOrders(String memberId) {
        return orders.findByMember(memberId);
    }

    public PurchaseOrder myOrder(String memberId, UUID orderId) {
        return orders.findById(orderId)
                .filter(order -> order.memberId().equals(memberId))
                .orElseThrow(() -> new OrderNotFoundException(orderId));
    }
}