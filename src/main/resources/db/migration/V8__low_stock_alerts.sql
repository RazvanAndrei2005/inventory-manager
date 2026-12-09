-- Event-driven low-stock alert settings and delivery audit history

CREATE TABLE low_stock_alert_settings (
    id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    threshold INT NOT NULL DEFAULT 5,
    webhook_url VARCHAR(512),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO low_stock_alert_settings (id, enabled, threshold, webhook_url)
VALUES (1, TRUE, 5, NULL);

CREATE TABLE low_stock_alerts (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT,
    product_name VARCHAR(100) NOT NULL,
    product_sku VARCHAR(50) NOT NULL,
    previous_quantity INT NOT NULL,
    current_quantity INT NOT NULL,
    threshold INT NOT NULL,
    trigger_type VARCHAR(30) NOT NULL,
    reason VARCHAR(255),
    delivery_status VARCHAR(20) NOT NULL,
    http_status INT,
    error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_low_stock_alerts_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE SET NULL
);

CREATE INDEX idx_low_stock_alerts_created_at ON low_stock_alerts(created_at DESC);
CREATE INDEX idx_low_stock_alerts_product_id ON low_stock_alerts(product_id);
