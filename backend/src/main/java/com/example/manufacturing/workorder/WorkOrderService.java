package com.example.manufacturing.workorder;

import com.example.manufacturing.product.Product;
import com.example.manufacturing.product.ProductRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class WorkOrderService {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final DateTimeFormatter NUMBER_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final WorkOrderRepository workOrderRepository;
    private final ProductRepository productRepository;

    public WorkOrderService(WorkOrderRepository workOrderRepository, ProductRepository productRepository) {
        this.workOrderRepository = workOrderRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public WorkOrder create(WorkOrderCreateRequest request, String createdBy) {
        if (request == null || request.productId() == null || request.plannedQuantity() == null
                || request.requiredCompletionDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品、计划数量和要求完成日期均为必填项");
        }
        long plannedQuantity;
        try {
            plannedQuantity = request.plannedQuantity().longValueExact();
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "计划数量必须为整数且在支持范围内");
        }
        if (plannedQuantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "计划数量必须大于零");
        }
        if (request.requiredCompletionDate().isBefore(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "要求完成日期不能早于创建日期");
        }
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品不存在"));
        if (!product.enabled()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "禁用产品不能创建工单");
        }

        long id = workOrderRepository.insert(request.productId(), plannedQuantity,
                request.requiredCompletionDate(), createdBy);
        String number = "WO-" + LocalDate.now().format(NUMBER_DATE_FORMAT) + "-" + id;
        workOrderRepository.setWorkOrderNumber(id, number);
        return workOrderRepository.findById(id).orElseThrow();
    }

    @Transactional
    public void delete(long id) {
        if (id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工单编号无效");
        }
        WorkOrderStatus status = workOrderRepository.findStatusForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在"));
        if (status == WorkOrderStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已完成工单不能删除");
        }
        if (workOrderRepository.hasStockReceipt(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已有入库记录的工单不能删除");
        }
        workOrderRepository.deleteReports(id);
        if (!workOrderRepository.deleteWorkOrder(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "工单状态已变化，请刷新后重试");
        }
    }

    public WorkOrderPage findPage(Integer page, Integer size, Long productId, WorkOrderStatus status) {
        int pageNumber = page == null ? DEFAULT_PAGE : page;
        int pageSize = size == null ? DEFAULT_SIZE : size;
        if (pageNumber < 0 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "分页参数无效");
        }
        if (productId != null && productId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品筛选条件无效");
        }
        long totalItems = workOrderRepository.count(productId, status);
        long offset = (long) pageNumber * pageSize;
        List<WorkOrder> items = offset >= totalItems ? List.of()
                : workOrderRepository.findPage(productId, status, pageSize, offset);
        int totalPages = totalItems == 0 ? 0 : (int) ((totalItems + pageSize - 1) / pageSize);
        return new WorkOrderPage(items, pageNumber, pageSize, totalItems, totalPages);
    }

    public WorkOrderDashboard dashboard() {
        return workOrderRepository.findDashboard(LocalDate.now());
    }

    public WorkOrder findById(long id) {
        if (id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工单编号无效");
        }
        return workOrderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在"));
    }

    @Transactional
    public WorkOrder start(long id) {
        if (id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工单编号无效");
        }
        if (workOrderRepository.start(id)) {
            return findById(id);
        }
        WorkOrderStatus status = workOrderRepository.findStatus(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在"));
        throw new ResponseStatusException(HttpStatus.CONFLICT, "当前工单状态不允许开始生产：" + status);
    }

    @Transactional
    public WorkOrder report(long id, WorkOrderReportRequest request, String reportedBy) {
        if (id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工单编号无效");
        }
        if (request == null || request.quantity() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报工数量不能为空");
        }
        long quantity;
        try {
            quantity = request.quantity().longValueExact();
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报工数量必须为正整数");
        }
        if (quantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "报工数量必须大于零");
        }
        if (!workOrderRepository.addReport(id, quantity)) {
            WorkOrderStatus status = workOrderRepository.findStatus(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在"));
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "当前工单状态或报工数量不允许：" + status);
        }
        workOrderRepository.insertReport(id, quantity, reportedBy);
        WorkOrder workOrder = findById(id);
        if (workOrder.status() == WorkOrderStatus.COMPLETED) {
            workOrderRepository.increaseInventory(workOrder.productId(), workOrder.plannedQuantity());
            workOrderRepository.insertStockReceipt(workOrder.productId(), workOrder.id(),
                    workOrder.plannedQuantity());
        }
        return workOrder;
    }

    public List<WorkOrderReport> findReports(long id) {
        if (id < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "工单编号无效");
        }
        if (workOrderRepository.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在");
        }
        return workOrderRepository.findReports(id);
    }
}
