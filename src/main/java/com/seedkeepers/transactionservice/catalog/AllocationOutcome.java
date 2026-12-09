package com.seedkeepers.transactionservice.catalog;

public enum AllocationOutcome {
    ALLOCATED,
    LOT_NOT_FOUND,
    INSUFFICIENT_STOCK,
    CONFLICT
}