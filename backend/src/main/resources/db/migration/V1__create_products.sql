CREATE TABLE products (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_code VARCHAR(64) NOT NULL,
    product_code_normalized VARCHAR(64) NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    unit VARCHAR(32) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT uk_products_code_normalized UNIQUE (product_code_normalized)
);
