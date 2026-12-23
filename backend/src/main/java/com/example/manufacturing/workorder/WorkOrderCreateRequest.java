package com.example.manufacturing.workorder;

import java.math.BigDecimal;
import java.time.LocalDate;

public record WorkOrderCreateRequest(Long productId, BigDecimal plannedQuantity,
                                     LocalDate requiredCompletionDate) {
}
