package com.seedkeepers.transactionservice.order;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class OrderErrors {

    @ExceptionHandler(OrderNotFoundException.class)
    ProblemDetail notFound(OrderNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(OrderConflictException.class)
    ProblemDetail conflict(OrderConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(OrderRejectedException.class)
    ProblemDetail rejected(OrderRejectedException e) {
        boolean missingLot = "LOT_NOT_FOUND".equals(e.failureCode());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                missingLot ? HttpStatus.NOT_FOUND : HttpStatus.CONFLICT,
                missingLot ? "No seed lot with that id" : "Not enough packets left in that lot");
        problem.setProperty("code", e.failureCode());
        return problem;
    }

    @ExceptionHandler(OrderPendingException.class)
    ProblemDetail pending(OrderPendingException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Catalog did not confirm, so the order is still PENDING and nothing is confirmed. "
                        + "Send the same request again (same orderId) to retry.");
        problem.setProperty("orderId", e.orderId());
        return problem;
    }
}