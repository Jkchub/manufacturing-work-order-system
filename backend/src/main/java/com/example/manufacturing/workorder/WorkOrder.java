package com.example.manufacturing.workorder;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record WorkOrder(long id, String workOrderNumber, long productId, String productCode,
                        String productName, String unit, long plannedQuantity,
                        long completedQuantity, LocalDate requiredCompletionDate,
                        String createdBy, WorkOrderStatus status, LocalDateTime createdAt) {
}
