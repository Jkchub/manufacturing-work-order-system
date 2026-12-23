package com.example.manufacturing.workorder;

import java.util.List;

public record WorkOrderDashboard(long pendingCount, long inProgressCount, long completedCount,
                                 long overdueCount, List<WorkOrder> overdueWorkOrders) {
}
