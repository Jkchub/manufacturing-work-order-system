package com.example.manufacturing.workorder;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/work-orders")
public class WorkOrderController {

    private final WorkOrderService workOrderService;

    public WorkOrderController(WorkOrderService workOrderService) {
        this.workOrderService = workOrderService;
    }

    @GetMapping
    public WorkOrderPage findPage(@RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size,
                                  @RequestParam(required = false) Long productId,
                                  @RequestParam(required = false) WorkOrderStatus status) {
        return workOrderService.findPage(page, size, productId, status);
    }

    @GetMapping("/dashboard")
    public WorkOrderDashboard dashboard() {
        return workOrderService.dashboard();
    }

    @GetMapping("/{id}")
    public WorkOrder findById(@PathVariable long id) {
        return workOrderService.findById(id);
    }

    @PostMapping
    public WorkOrder create(@RequestBody WorkOrderCreateRequest request, Authentication authentication) {
        return workOrderService.create(request, authentication.getName());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        workOrderService.delete(id);
    }

    @PostMapping("/{id}/start")
    public WorkOrder start(@PathVariable long id) {
        return workOrderService.start(id);
    }

    @PostMapping("/{id}/reports")
    public WorkOrder report(@PathVariable long id, @RequestBody WorkOrderReportRequest request,
                            Authentication authentication) {
        return workOrderService.report(id, request, authentication.getName());
    }

    @GetMapping("/{id}/reports")
    public List<WorkOrderReport> findReports(@PathVariable long id) {
        return workOrderService.findReports(id);
    }
}
