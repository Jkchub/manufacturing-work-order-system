package com.example.manufacturing.inventory;

import java.time.LocalDateTime;

public record InventoryReceipt(long id, long productId, String productCode, String productName,
                               long workOrderId, String workOrderNumber, long quantity,
                               LocalDateTime createdAt) {
}
