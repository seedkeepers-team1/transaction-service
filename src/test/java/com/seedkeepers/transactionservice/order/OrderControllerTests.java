package com.seedkeepers.transactionservice.order;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import com.seedkeepers.transactionservice.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import(SecurityConfig.class)
class OrderControllerTests {

    private static final UUID ORDER = UUID.fromString("9a7b3c1d-2e4f-4a6b-8c0d-1e2f3a4b5c6d");
    private static final String BODY = """
            {"orderId":"9a7b3c1d-2e4f-4a6b-8c0d-1e2f3a4b5c6d","lotId":1,"packets":2,"growingPlan":"Home garden"}
            """;
    private static final PurchaseOrder CONFIRMED = new PurchaseOrder(ORDER, "maya-sub", 1L, 2, "Home garden",
            OrderStatus.CONFIRMED, null,
            OffsetDateTime.parse("2026-12-09T12:00:00Z"), OffsetDateTime.parse("2026-12-09T12:00:01Z"));

    @Autowired
    MockMvc mvc;

    @MockitoBean
    OrderService service;

    @MockitoBean
    JwtDecoder decoder;

    private static RequestPostProcessor maya() {
        return jwt().jwt(token -> token.subject("maya-sub"))
                .authorities(new SimpleGrantedAuthority("ROLE_member"));
    }

    private static RequestPostProcessor milo() {
        return jwt().jwt(token -> token.subject("milo-sub"))
                .authorities(new SimpleGrantedAuthority("ROLE_member"));
    }

    private static RequestPostProcessor lena() {
        return jwt().jwt(token -> token.subject("lena-sub"))
                .authorities(new SimpleGrantedAuthority("ROLE_librarian"));
    }

    @Test
    void memberPlacesOrderWithTokenIdentity() throws Exception {
        when(service.place(eq("maya-sub"), any())).thenReturn(new PlacedOrder(CONFIRMED, true));
        mvc.perform(post("/orders").with(maya())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"9a7b3c1d-2e4f-4a6b-8c0d-1e2f3a4b5c6d","lotId":1,"packets":2,
                                 "growingPlan":"Home garden","memberId":"milo"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.memberId").value("maya-sub"));
        verify(service).place("maya-sub", new OrderRequest(ORDER, 1L, 2, "Home garden"));
    }

    @Test
    void sameOrderAgainReturns200() throws Exception {
        when(service.place(eq("maya-sub"), any())).thenReturn(new PlacedOrder(CONFIRMED, false));
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
    }

    @Test
    void librarianCannotOrder() throws Exception {
        mvc.perform(post("/orders").with(lena()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void noTokenReturns401() throws Exception {
        mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void missingOrderIdReturns400() throws Exception {
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lotId\":1,\"packets\":2,\"growingPlan\":\"Home garden\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verifyNoInteractions(service);
    }

    @Test
    void badOrderIdReturns400() throws Exception {
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"abc\",\"lotId\":1,\"packets\":2,\"growingPlan\":\"Home garden\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void zeroPacketsReturns400() throws Exception {
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"9a7b3c1d-2e4f-4a6b-8c0d-1e2f3a4b5c6d\",\"lotId\":1,\"packets\":0,\"growingPlan\":\"Home garden\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void catalogDownReturns503WithOrderId() throws Exception {
        when(service.place(eq("maya-sub"), any())).thenThrow(new OrderPendingException(ORDER, null));
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.orderId").value(ORDER.toString()));
    }

    @Test
    void notEnoughStockReturns409() throws Exception {
        when(service.place(eq("maya-sub"), any())).thenThrow(new OrderRejectedException("INSUFFICIENT_STOCK"));
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void unknownLotReturns404() throws Exception {
        when(service.place(eq("maya-sub"), any())).thenThrow(new OrderRejectedException("LOT_NOT_FOUND"));
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void reusedOrderIdReturns409() throws Exception {
        when(service.place(eq("maya-sub"), any())).thenThrow(new OrderConflictException("used"));
        mvc.perform(post("/orders").with(maya()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void memberListsOwnOrders() throws Exception {
        when(service.myOrders("maya-sub")).thenReturn(List.of(CONFIRMED));
        mvc.perform(get("/orders").with(maya()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderId").value(ORDER.toString()));
    }

    @Test
    void miloCannotSeeMayasOrder() throws Exception {
        when(service.myOrder("milo-sub", ORDER)).thenThrow(new OrderNotFoundException(ORDER));
        mvc.perform(get("/orders/" + ORDER).with(milo()))
                .andExpect(status().isNotFound());
    }

    @Test
    void librarianCannotListOrders() throws Exception {
        mvc.perform(get("/orders").with(lena()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
}