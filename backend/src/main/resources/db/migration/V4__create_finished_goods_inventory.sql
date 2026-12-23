CREATE TABLE product_inventory (
    product_id BIGINT NOT NULL,
    quantity BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (product_id),
    CONSTRAINT fk_product_inventory_product
        FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE stock_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_id BIGINT NOT NULL,
    work_order_id BIGINT NOT NULL,
    quantity BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_stock_receipts_work_order UNIQUE (work_order_id),
    CONSTRAINT fk_stock_receipts_product
        FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_stock_receipts_work_order
        FOREIGN KEY (work_order_id) REFERENCES work_orders (id)
);

CREATE INDEX idx_stock_receipts_product_time
    ON stock_receipts (product_id, created_at, id);
