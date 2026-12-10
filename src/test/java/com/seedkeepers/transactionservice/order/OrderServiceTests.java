package com.seedkeepers.transactionservice.order;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import com.seedkeepers.transactionservice.catalog.AllocationOutcome;
import com.seedkeepers.transactionservice.catalog.CatalogClient;
import com.seedkeepers.transactionservice.catalog.CatalogUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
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
    @Autowired PurchaseOrderRepository orders;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean CatalogClient catalog;
    @MockitoBean JwtDecoder decoder;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM purchase_order");
        when(catalog.allocate(anyLong(), any(UUID.class), anyInt())).thenReturn(AllocationOutcome.ALLOCATED);
    }

    private static OrderRequest order(UUID id, int packets) {
        return new OrderRequest(id, 1L, packets, "Home garden");
    }

    private OrderStatus statusOf(UUID id) {
        return orders.findById(id).orElseThrow().status();
    }

    @Test
    void catalogSaysYesSoTheOrderIsConfirmed() {
        UUID id = UUID.randomUUID();
        PlacedOrder placed = service.place("maya-sub", order(id, 2));
        assertThat(placed.created()).isTrue();
        assertThat(placed.order().status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(placed.order().memberId()).isEqualTo("maya-sub");
        verify(catalog).allocate(1L, id, 2);
    }

    @Test
    void pendingIsSavedBeforeCatalogIsCalled() {
        UUID id = UUID.randomUUID();
        AtomicReference<OrderStatus> duringCall = new AtomicReference<>();
        when(catalog.allocate(1L, id, 2)).thenAnswer(call -> {
            duringCall.set(statusOf(id));
            return AllocationOutcome.ALLOCATED;
        });
        service.place("maya-sub", order(id, 2));
        assertThat(duringCall.get()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    void notEnoughStockRejectsAndRemembersWhy() {
        UUID id = UUID.randomUUID();
        when(catalog.allocate(1L, id, 9)).thenReturn(AllocationOutcome.INSUFFICIENT_STOCK);
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 9)))
                .isInstanceOf(OrderRejectedException.class);
        PurchaseOrder saved = orders.findById(id).orElseThrow();
        assertThat(saved.status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(saved.failureCode()).isEqualTo("INSUFFICIENT_STOCK");
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 9)))
                .isInstanceOf(OrderRejectedException.class);
        verify(catalog, times(1)).allocate(1L, id, 9);
    }

    @Test
    void unknownLotRejects() {
        UUID id = UUID.randomUUID();
        when(catalog.allocate(1L, id, 1)).thenReturn(AllocationOutcome.LOT_NOT_FOUND);
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 1)))
                .isInstanceOf(OrderRejectedException.class);
        assertThat(orders.findById(id).orElseThrow().failureCode()).isEqualTo("LOT_NOT_FOUND");
    }

    @Test
    void catalogDownLeavesTheOrderPending() {
        UUID id = UUID.randomUUID();
        when(catalog.allocate(1L, id, 2)).thenThrow(new CatalogUnavailableException("Catalog did not answer", null));
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 2)))
                .isInstanceOf(OrderPendingException.class);
        assertThat(statusOf(id)).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    void sendingTheSameOrderAgainFinishesAPendingOrder() {
        UUID id = UUID.randomUUID();
        when(catalog.allocate(1L, id, 2))
                .thenThrow(new CatalogUnavailableException("Catalog did not answer", null))
                .thenReturn(AllocationOutcome.ALLOCATED);
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 2)))
                .isInstanceOf(OrderPendingException.class);
        PlacedOrder retried = service.place("maya-sub", order(id, 2));
        assertThat(retried.created()).isTrue();
        assertThat(retried.order().status()).isEqualTo(OrderStatus.CONFIRMED);
        verify(catalog, times(2)).allocate(1L, id, 2);
    }

    @Test
    void repeatingAConfirmedOrderDoesNotCallCatalogAgain() {
        UUID id = UUID.randomUUID();
        service.place("maya-sub", order(id, 2));
        PlacedOrder again = service.place("maya-sub", order(id, 2));
        assertThat(again.created()).isFalse();
        verify(catalog, times(1)).allocate(1L, id, 2);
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
    void aCatalogConflictLeavesTheOrderPending() {
        UUID id = UUID.randomUUID();
        when(catalog.allocate(1L, id, 2)).thenReturn(AllocationOutcome.CONFLICT);
        assertThatThrownBy(() -> service.place("maya-sub", order(id, 2)))
                .isInstanceOf(OrderConflictException.class);
        assertThat(statusOf(id)).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    void aConfirmedOrderCannotBeRejectedLater() {
        UUID id = UUID.randomUUID();
        assertThat(orders.insertPending("maya-sub", order(id, 2))).isTrue();
        assertThat(orders.insertPending("maya-sub", order(id, 2))).isFalse();
        assertThat(orders.markConfirmed(id)).isTrue();
        assertThat(orders.markRejected(id, "INSUFFICIENT_STOCK")).isFalse();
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