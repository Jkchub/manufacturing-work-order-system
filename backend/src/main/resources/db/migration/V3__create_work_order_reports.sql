CREATE TABLE work_order_reports (
    id BIGINT NOT NULL AUTO_INCREMENT,
    work_order_id BIGINT NOT NULL,
    report_quantity BIGINT NOT NULL,
    reported_by VARCHAR(128) NOT NULL,
    reported_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_work_order_reports_work_order
        FOREIGN KEY (work_order_id) REFERENCES work_orders (id)
);

CREATE INDEX idx_work_order_reports_work_order_time
    ON work_order_reports (work_order_id, reported_at, id);
