-- Product image metadata on products + separate binary fallback table (keeps product queries lightweight)

ALTER TABLE products
    ADD COLUMN image_url VARCHAR(512),
    ADD COLUMN image_key VARCHAR(255);

CREATE TABLE product_images (
    product_id BIGINT PRIMARY KEY,
    content_type VARCHAR(64) NOT NULL,
    data BYTEA NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_product_images_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE
);
