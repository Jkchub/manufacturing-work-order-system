package com.example.manufacturing.workorder;

import java.time.LocalDateTime;

public record StockReceipt(long id, long productId, long workOrderId,
                           long quantity, LocalDateTime createdAt) {
}
