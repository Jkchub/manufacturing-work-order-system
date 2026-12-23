package com.example.manufacturing.workorder;

import java.time.LocalDateTime;

public record WorkOrderReport(long id, long workOrderId, long quantity,
                              String reportedBy, LocalDateTime reportedAt) {
}
