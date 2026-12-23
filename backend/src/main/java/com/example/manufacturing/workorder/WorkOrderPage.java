package com.example.manufacturing.workorder;

import java.util.List;

public record WorkOrderPage(List<WorkOrder> items, int page, int size, long totalItems,
                            int totalPages) {
}
