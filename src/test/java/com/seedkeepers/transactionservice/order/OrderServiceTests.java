package com.seedkeepers.transactionservice.order;

import java.time.Instant;
import java.util.UUID;
import com.seedkeepers.transactionservice.event.OrderPlaced;
import com.seedkeepers.transactionservice.event.StockAllocated;
import com.seedkeepers.transactionservice.event.StockRejected;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@Testcontainers
class OrderServiceTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:4-management");

    @Autowired OrderService service;
    @Autowired OrderOutcomes outcomes;
    @Autowired PurchaseOrderRepository orders;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;

    @MockitoBean StreamBridge streamBridge;
    @MockitoBean JwtDecoder decoder;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM purchase_order");
        jdbc.update("DELETE FROM processed_event");
        when(streamBridge.send(anyString(), any())).thenReturn(true);
    }

    private static OrderRequest order(UUID id, int packets) {
        return new OrderRequest(id, 1L, packets, "Home garden");
    }

    private OrderStatus statusOf(UUID id) {
        return orders.findById(id).orElseThrow().status();
    }

    private static StockAllocated allocated(UUID id) {
        return new StockAllocated(UUID.randomUUID(), id, 1L, 2, Instant.now());
    }

    @Test
    void newOrderIsSavedPendingAndPublishedAfterCommit() {
        UUID id = UUID.randomUUID();
        PlacedOrder placed = transactions.execute(status -> {
            PlacedOrder inside = service.place("maya-sub", order(id, 2));
            verify(streamBridge, never()).send(anyString(), any());
            return inside;
        });
        assertThat(placed.created()).isTrue();
        assertThat(placed.order().status()).isEqualTo(OrderStatus.PENDING);
        verify(streamBridge).send(eq("orderPlaced-out-0"),
                argThat((OrderPlaced e) -> e.orderId().equals(id) && e.memberId().equals("maya-sub") && e.packets() == 2));
    }

    @Test
    void aPendingOrderSentAgainIsPublishedAgain() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        PlacedOrder again = service.place("maya-sub", order(id, 2));
        assertThat(again.created()).isFalse();
        verify(streamBridge, times(2)).send(eq("orderPlaced-out-0"), any());
    }

    @Test
    void aConfirmedOrderSentAgainIsNotPublishedAgain() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        outcomes.allocated(allocated(id));
        PlacedOrder again = service.place("maya-sub", order(id, 2));
        assertThat(again.order().status()).isEqualTo(OrderStatus.CONFIRMED);
        verify(streamBridge, times(1)).send(eq("orderPlaced-out-0"), any());
    }

    @Test
    void reusingAnIdForADifferentOrderIsRefused() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 3)))
                .isInstanceOf(OrderConflictException.class);
        assertThatThrownBy(() -> service.place("milo-sub", order(id, 2)))
                .isInstanceOf(OrderConflictException.class);
    }

    @Test
    void stockAllocatedConfirmsTheOrder() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        outcomes.allocated(allocated(id));
        assertThat(statusOf(id)).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void stockRejectedRejectsTheOrderWithItsReason() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 9));
        outcomes.rejected(new StockRejected(UUID.randomUUID(), id, 1L, "INSUFFICIENT_STOCK", Instant.now()));
        PurchaseOrder saved = orders.findById(id).orElseThrow();
        assertThat(saved.status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(saved.failureCode()).isEqualTo("INSUFFICIENT_STOCK");
    }

    @Test
    void theSameEventDeliveredTwiceIsIgnored() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        StockAllocated event = allocated(id);
        outcomes.allocated(event);
        outcomes.allocated(event);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_event", Integer.class)).isEqualTo(1);
        assertThat(statusOf(id)).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void aLateRejectionCannotUndoAConfirmation() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        outcomes.allocated(allocated(id));
        outcomes.rejected(new StockRejected(UUID.randomUUID(), id, 1L, "INSUFFICIENT_STOCK", Instant.now()));
        assertThat(statusOf(id)).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void membersOnlySeeTheirOwnOrders() {
        UUID mayas = UUID.randomUUID();
        UUID milos = UUID.randomUUID();
        service.place("maya-sub", order(mayas, 1));
        service.place("milo-sub", order(milos, 1));
        assertThat(service.myOrders("maya-sub")).extracting(PurchaseOrder::orderId).containsExactly(mayas);
        assertThatThrownBy(() -> service.myOrder("maya-sub", milos))
                .isInstanceOf(OrderNotFoundException.class);
    }
}