package com.example.manufacturing.inventory;

import java.time.LocalDateTime;

public record Inventory(long productId, String productCode, String productName,
                        String unit, long quantity, LocalDateTime updatedAt) {
}
