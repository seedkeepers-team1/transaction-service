package com.seedkeepers.transactionservice.order;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PurchaseOrderRepository {

    private static final String COLUMNS = """
            order_id, member_id, lot_id, packets, growing_plan, status, failure_code, created_at, updated_at
            """;

    private final JdbcClient jdbc;

    public PurchaseOrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean insertPending(String memberId, OrderRequest request) {
        return jdbc.sql("""
                        INSERT INTO purchase_order (order_id, member_id, lot_id, packets, growing_plan, status)
                        VALUES (:orderId, :memberId, :lotId, :packets, :growingPlan, 'PENDING')
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                .param("orderId", request.orderId())
                .param("memberId", memberId)
                .param("lotId", request.lotId())
                .param("packets", request.packets())
                .param("growingPlan", request.growingPlan())
                .update() == 1;
    }

    public Optional<PurchaseOrder> findById(UUID orderId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM purchase_order WHERE order_id = :orderId")
                .param("orderId", orderId)
                .query(PurchaseOrder.class)
                .optional();
    }

    public List<PurchaseOrder> findByMember(String memberId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM purchase_order WHERE member_id = :memberId ORDER BY created_at DESC")
                .param("memberId", memberId)
                .query(PurchaseOrder.class)
                .list();
    }

    public boolean markConfirmed(UUID orderId) {
        return jdbc.sql("""
                        UPDATE purchase_order SET status = 'CONFIRMED', updated_at = now()
                        WHERE order_id = :orderId AND status = 'PENDING'
                        """)
                .param("orderId", orderId)
                .update() == 1;
    }

    public boolean markRejected(UUID orderId, String failureCode) {
        return jdbc.sql("""
                        UPDATE purchase_order SET status = 'REJECTED', failure_code = :failureCode, updated_at = now()
                        WHERE order_id = :orderId AND status = 'PENDING'
                        """)
                .param("failureCode", failureCode)
                .param("orderId", orderId)
                .update() == 1;
    }
}