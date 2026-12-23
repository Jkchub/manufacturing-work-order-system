package com.example.manufacturing.inventory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class InventoryService {

    private final InventoryRepository inventoryRepository;

    public InventoryService(InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    public List<Inventory> findAll() {
        return inventoryRepository.findAll();
    }

    public List<InventoryReceipt> findReceipts(long productId) {
        if (productId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品编号无效");
        }
        return inventoryRepository.findReceipts(productId);
    }
}
