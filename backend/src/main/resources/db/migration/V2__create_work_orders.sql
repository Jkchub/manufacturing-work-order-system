CREATE TABLE work_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    work_order_number VARCHAR(32) NOT NULL,
    product_id BIGINT NOT NULL,
    planned_quantity BIGINT NOT NULL,
    completed_quantity BIGINT NOT NULL DEFAULT 0,
    required_completion_date DATE NOT NULL,
    created_by VARCHAR(128) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_work_orders_number UNIQUE (work_order_number),
    CONSTRAINT fk_work_orders_product FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE INDEX idx_work_orders_created_at ON work_orders (created_at, id);
CREATE INDEX idx_work_orders_status_created_at ON work_orders (status, created_at, id);
