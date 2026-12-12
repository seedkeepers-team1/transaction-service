package com.seedkeepers.transactionservice.order;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PurchaseOrder> place(@Valid @RequestBody OrderRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        PlacedOrder placed = service.place(jwt.getSubject(), request);
        HttpStatus status = placed.created() ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(placed.order());
    }

    @GetMapping
    public List<PurchaseOrder> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.myOrders(jwt.getSubject());
    }

    @GetMapping("/{orderId}")
    public PurchaseOrder one(@PathVariable("orderId") UUID orderId, @AuthenticationPrincipal Jwt jwt) {
        return service.myOrder(jwt.getSubject(), orderId);
    }
}