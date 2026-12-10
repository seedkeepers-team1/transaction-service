package com.seedkeepers.transactionservice.catalog;

import java.net.SocketTimeoutException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CatalogClientTests {

    private static final UUID ORDER = UUID.fromString("9a7b3c1d-2e4f-4a6b-8c0d-1e2f3a4b5c6d");
    private static final String URL = "http://catalog/internal/lots/1/allocations";

    MockRestServiceServer catalog;
    CatalogClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://catalog");
        catalog = MockRestServiceServer.bindTo(builder).build();
        client = new CatalogClient(builder.build());
        Jwt jwt = Jwt.withTokenValue("maya-token").header("alg", "none").subject("maya-sub").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    private static String receipt(UUID orderId, long lotId, int packets) {
        return "{\"orderId\":\"" + orderId + "\",\"lotId\":" + lotId + ",\"memberId\":\"maya-sub\",\"packets\":"
                + packets + ",\"allocatedAt\":\"2026-12-09T12:00:00Z\"}";
    }

    private static String problem(int status, String code) {
        return "{\"status\":" + status + ",\"detail\":\"x\",\"code\":\"" + code + "\"}";
    }

    @Test
    void sendsTheMembersTokenAndConfirmsAMatchingReceipt() {
        catalog.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer maya-token"))
                .andExpect(jsonPath("$.orderId").value(ORDER.toString()))
                .andExpect(jsonPath("$.packets").value(2))
                .andRespond(withSuccess(receipt(ORDER, 1, 2), MediaType.APPLICATION_JSON));
        assertThat(client.allocate(1L, ORDER, 2)).isEqualTo(AllocationOutcome.ALLOCATED);
        catalog.verify();
    }

    @Test
    void aReceiptForADifferentOrderIsNotTrusted() {
        catalog.expect(requestTo(URL))
                .andRespond(withSuccess(receipt(UUID.randomUUID(), 1, 2), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.allocate(1L, ORDER, 2))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void notEnoughStock() {
        catalog.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem(409, "INSUFFICIENT_STOCK")));
        assertThat(client.allocate(1L, ORDER, 9)).isEqualTo(AllocationOutcome.INSUFFICIENT_STOCK);
    }

    @Test
    void unknownLot() {
        catalog.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem(404, "LOT_NOT_FOUND")));
        assertThat(client.allocate(1L, ORDER, 1)).isEqualTo(AllocationOutcome.LOT_NOT_FOUND);
    }

    @Test
    void reusedOrderIdIsAConflict() {
        catalog.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem(409, "ALLOCATION_CONFLICT")));
        assertThat(client.allocate(1L, ORDER, 1)).isEqualTo(AllocationOutcome.CONFLICT);
    }

    @Test
    void aBare404IsNotTreatedAsAMissingLot() {
        catalog.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> client.allocate(1L, ORDER, 1))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void forbiddenDoesNotConfirmOrReject() {
        catalog.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> client.allocate(1L, ORDER, 1))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void serverErrorMeansUnavailable() {
        catalog.expect(requestTo(URL)).andRespond(withServerError());
        assertThatThrownBy(() -> client.allocate(1L, ORDER, 1))
                .isInstanceOf(CatalogUnavailableException.class);
    }

    @Test
    void timeoutMeansUnavailable() {
        catalog.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException("Read timed out")));
        assertThatThrownBy(() -> client.allocate(1L, ORDER, 1))
                .isInstanceOf(CatalogUnavailableException.class);
    }
}