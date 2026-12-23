package com.example.manufacturing.product;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

@Service
public class ProductService {

    private static final int CODE_MAX_LENGTH = 64;
    private static final int NAME_MAX_LENGTH = 200;
    private static final int UNIT_MAX_LENGTH = 32;

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public List<Product> findAll() {
        return productRepository.findAll();
    }

    public Product create(ProductRequest request) {
        ProductFields fields = validate(request);
        try {
            return productRepository.insert(fields.code(), normalizeCode(fields.code()),
                    fields.name(), fields.unit(), fields.enabled());
        } catch (DuplicateKeyException exception) {
            throw duplicateCodeException();
        }
    }

    public Product update(long id, ProductRequest request) {
        ProductFields fields = validate(request);
        if (productRepository.findById(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "产品不存在");
        }
        try {
            productRepository.update(id, fields.code(), normalizeCode(fields.code()),
                    fields.name(), fields.unit(), fields.enabled());
        } catch (DuplicateKeyException exception) {
            throw duplicateCodeException();
        }
        return new Product(id, fields.code(), fields.name(), fields.unit(), fields.enabled());
    }

    private ProductFields validate(ProductRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品信息不能为空");
        }
        String code = normalizeText(request.code());
        String name = normalizeText(request.name());
        String unit = normalizeText(request.unit());
        if (code.isEmpty() || name.isEmpty() || unit.isEmpty() || request.enabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品编码、名称、单位和启用状态均为必填项");
        }
        if (code.length() > CODE_MAX_LENGTH || name.length() > NAME_MAX_LENGTH
                || unit.length() > UNIT_MAX_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "产品字段长度超出限制");
        }
        return new ProductFields(code, name, unit, request.enabled());
    }

    private String normalizeCode(String code) {
        return code.toLowerCase(Locale.ROOT);
    }

    private String normalizeText(String value) {
        return value == null ? "" : value.strip();
    }

    private ResponseStatusException duplicateCodeException() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "产品编码已存在");
    }

    private record ProductFields(String code, String name, String unit, boolean enabled) {
    }
}
