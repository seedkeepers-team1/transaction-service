package com.seedkeepers.transactionservice.order;

import java.util.List;
import java.util.UUID;
import com.seedkeepers.transactionservice.catalog.AllocationOutcome;
import com.seedkeepers.transactionservice.catalog.CatalogClient;
import com.seedkeepers.transactionservice.catalog.CatalogUnavailableException;
import org.springframework.stereotype.Service;

@Service
public class OrderService {

    private final PurchaseOrderRepository orders;
    private final CatalogClient catalog;

    public OrderService(PurchaseOrderRepository orders, CatalogClient catalog) {
        this.orders = orders;
        this.catalog = catalog;
    }

    public PlacedOrder place(String memberId, OrderRequest request) {
        UUID orderId = request.orderId();

        boolean isNew = orders.insertPending(memberId, request);
        PurchaseOrder order = orders.findById(orderId).orElseThrow();
        if (!isNew && !order.matches(memberId, request)) {
            throw new OrderConflictException("This order id was already used for a different order");
        }
        if (order.status() == OrderStatus.CONFIRMED) {
            return new PlacedOrder(order, false);
        }
        if (order.status() == OrderStatus.REJECTED) {
            throw new OrderRejectedException(order.failureCode());
        }

        AllocationOutcome outcome;
        try {
            outcome = catalog.allocate(order.lotId(), orderId, order.packets());
        } catch (CatalogUnavailableException e) {
            throw new OrderPendingException(orderId, e);
        }

        if (outcome == AllocationOutcome.ALLOCATED) {
            boolean confirmedNow = orders.markConfirmed(orderId);
            return new PlacedOrder(orders.findById(orderId).orElseThrow(), confirmedNow);
        }
        if (outcome == AllocationOutcome.CONFLICT) {
            throw new OrderConflictException("Catalog holds a different allocation for this order id; the order stays PENDING");
        }
        orders.markRejected(orderId, outcome.name());
        PurchaseOrder after = orders.findById(orderId).orElseThrow();
        if (after.status() == OrderStatus.CONFIRMED) {
            return new PlacedOrder(after, false);
        }
        throw new OrderRejectedException(after.failureCode());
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