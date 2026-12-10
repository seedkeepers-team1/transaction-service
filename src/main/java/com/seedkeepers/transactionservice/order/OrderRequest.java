package com.seedkeepers.transactionservice.order;

import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderRequest(
        @NotNull UUID orderId,
        @NotNull @Positive Long lotId,
        @NotNull @Positive Integer packets,
        @NotBlank @Size(max = 1000) String growingPlan) {
}