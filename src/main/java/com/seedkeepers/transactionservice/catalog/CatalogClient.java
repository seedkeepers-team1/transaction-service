package com.seedkeepers.transactionservice.catalog;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class CatalogClient {

    private final RestClient rest;

    public CatalogClient(RestClient catalogRestClient) {
        this.rest = catalogRestClient;
    }

    public AllocationOutcome allocate(long lotId, UUID orderId, int packets) {
        String token = currentToken();
        AllocationReceipt receipt;
        try {
            receipt = rest.post()
                    .uri("/internal/lots/{lotId}/allocations", lotId)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("orderId", orderId, "packets", packets))
                    .retrieve()
                    .body(AllocationReceipt.class);
        } catch (HttpClientErrorException e) {
            return outcomeOf(e);
        } catch (RestClientException e) {
            throw new CatalogUnavailableException("Catalog did not answer", e);
        }
        boolean matches = receipt != null
                && orderId.equals(receipt.orderId())
                && receipt.lotId() == lotId
                && receipt.packets() == packets;
        if (!matches) {
            throw new CatalogUnavailableException("Catalog's receipt did not match the order", null);
        }
        return AllocationOutcome.ALLOCATED;
    }

    private static AllocationOutcome outcomeOf(HttpClientErrorException e) {
        String code = codeOf(e);
        int status = e.getStatusCode().value();
        if (status == 404 && "LOT_NOT_FOUND".equals(code)) {
            return AllocationOutcome.LOT_NOT_FOUND;
        }
        if (status == 409 && "INSUFFICIENT_STOCK".equals(code)) {
            return AllocationOutcome.INSUFFICIENT_STOCK;
        }
        if (status == 409 && "ALLOCATION_CONFLICT".equals(code)) {
            return AllocationOutcome.CONFLICT;
        }
        throw new CatalogUnavailableException("Catalog refused the call with " + status, e);
    }

    private static String codeOf(HttpClientErrorException e) {
        try {
            ProblemDetail problem = e.getResponseBodyAs(ProblemDetail.class);
            if (problem != null && problem.getProperties() != null) {
                Object code = problem.getProperties().get("code");
                return code == null ? null : code.toString();
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private static String currentToken() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        throw new IllegalStateException("No member token to pass on to Catalog");
    }
}