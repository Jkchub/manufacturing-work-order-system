package com.example.manufacturing.product;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void createTrimsFieldsAndUsesCaseInsensitiveCodeKey() {
        when(productRepository.insert("Ab-01", "ab-01", "零件 A", "件", true))
                .thenReturn(new Product(1L, "Ab-01", "零件 A", "件", true));

        Product product = productService.create(new ProductRequest(" Ab-01 ", " 零件 A ", " 件 ", true));

        assertEquals("Ab-01", product.code());
        verify(productRepository).insert("Ab-01", "ab-01", "零件 A", "件", true);
    }

    @Test
    void duplicateCodeIsReportedAsConflict() {
        when(productRepository.insert(anyString(), anyString(), anyString(), anyString(), eq(true)))
                .thenThrow(new DuplicateKeyException("duplicate"));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> productService.create(new ProductRequest("P-1", "产品", "件", true)));

        assertEquals(409, exception.getStatusCode().value());
    }

    @Test
    void requiredFieldsAreValidatedBeforePersistence() {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> productService.create(new ProductRequest(" ", "产品", "件", true)));

        assertEquals(400, exception.getStatusCode().value());
        verify(productRepository, never()).insert(anyString(), anyString(), anyString(), anyString(), eq(true));
    }

    @Test
    void updateOfMissingProductIsReportedAsNotFound() {
        when(productRepository.findById(8L)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> productService.update(8L, new ProductRequest("P-1", "产品", "件", true)));

        assertEquals(404, exception.getStatusCode().value());
        verify(productRepository, never()).update(eq(8L), anyString(), anyString(), anyString(), anyString(), eq(true));
    }
}
