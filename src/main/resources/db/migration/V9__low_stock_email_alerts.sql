-- Add email notification settings and per-alert email delivery tracking

ALTER TABLE low_stock_alert_settings
    ADD COLUMN email_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN email_scope VARCHAR(20) NOT NULL DEFAULT 'ALL_USERS';

ALTER TABLE low_stock_alerts
    ADD COLUMN email_status VARCHAR(20) NOT NULL DEFAULT 'SKIPPED',
    ADD COLUMN email_recipient_count INT NOT NULL DEFAULT 0,
    ADD COLUMN email_error_message VARCHAR(500);
