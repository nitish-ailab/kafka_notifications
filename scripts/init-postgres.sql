-- ===================================
-- PayCraft Platform PostgreSQL Initialization
-- ===================================
-- This script runs when the postgres container starts
-- It creates databases and schemas for all microservices

-- ===================================
-- Create Databases
-- ===================================

CREATE DATABASE payment_service;
CREATE DATABASE notification_service;
CREATE DATABASE audit_service;
CREATE DATABASE query_service;

-- ===================================
-- PAYMENT SERVICE DATABASE
-- ===================================

\c payment_service;

-- Payments table (Core write model)
CREATE TABLE IF NOT EXISTS payments (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  payer_id VARCHAR(255) NOT NULL,
  payee_id VARCHAR(255) NOT NULL,
  amount DECIMAL(19, 2) NOT NULL CHECK (amount > 0),
  currency VARCHAR(3) NOT NULL DEFAULT 'USD',
  status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
  payment_method VARCHAR(50),
  description TEXT,
  correlation_id VARCHAR(255),
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  version BIGINT DEFAULT 0
);

-- Outbox table (Transactional Outbox pattern for reliable event publishing)
CREATE TABLE IF NOT EXISTS outbox (
  id BIGSERIAL PRIMARY KEY,
  event_id UUID NOT NULL,
  aggregate_id UUID NOT NULL,
  aggregate_type VARCHAR(100) NOT NULL,
  event_type VARCHAR(255) NOT NULL,
  payload JSONB NOT NULL,
  headers JSONB,
  timestamp TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  published BOOLEAN DEFAULT FALSE,
  published_at TIMESTAMP WITH TIME ZONE,
  retry_count INT DEFAULT 0,
  last_error VARCHAR(500)
);

-- Idempotency store (Prevent duplicate processing)
CREATE TABLE IF NOT EXISTS idempotency_keys (
  idempotency_key VARCHAR(255) PRIMARY KEY,
  aggregate_id UUID NOT NULL,
  request_hash VARCHAR(64),
  response JSONB,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  expires_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP + INTERVAL '24 hours'
);

-- Indexes for optimal query performance
CREATE INDEX IF NOT EXISTS idx_payments_status ON payments(status);
CREATE INDEX IF NOT EXISTS idx_payments_payer ON payments(payer_id);
CREATE INDEX IF NOT EXISTS idx_payments_created_at ON payments(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_correlation_id ON payments(correlation_id);

CREATE INDEX IF NOT EXISTS idx_outbox_published ON outbox(published, timestamp) WHERE published = FALSE;
CREATE INDEX IF NOT EXISTS idx_outbox_aggregate ON outbox(aggregate_id, aggregate_type);
CREATE INDEX IF NOT EXISTS idx_outbox_event_type ON outbox(event_type);
CREATE INDEX IF NOT EXISTS idx_outbox_timestamp ON outbox(timestamp DESC);

CREATE INDEX IF NOT EXISTS idx_idempotency_expires ON idempotency_keys(expires_at);
CREATE INDEX IF NOT EXISTS idx_idempotency_aggregate ON idempotency_keys(aggregate_id);

-- ===================================
-- NOTIFICATION SERVICE DATABASE
-- ===================================

\c notification_service;

CREATE TABLE IF NOT EXISTS notifications (
  id BIGSERIAL PRIMARY KEY,
  notification_id UUID NOT NULL DEFAULT gen_random_uuid() UNIQUE,
  payment_id UUID NOT NULL,
  event_id UUID,
  recipient VARCHAR(255) NOT NULL,
  notification_type VARCHAR(50) NOT NULL,
  status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
  channel VARCHAR(50),
  subject VARCHAR(255),
  body TEXT,
  metadata JSONB,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  sent_at TIMESTAMP WITH TIME ZONE,
  retry_count INT DEFAULT 0
);

CREATE TABLE IF NOT EXISTS notification_log (
  id BIGSERIAL PRIMARY KEY,
  notification_id UUID NOT NULL,
  event_type VARCHAR(50),
  message TEXT,
  timestamp TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_notifications_payment ON notifications(payment_id);
CREATE INDEX IF NOT EXISTS idx_notifications_status ON notifications(status);
CREATE INDEX IF NOT EXISTS idx_notifications_event_id ON notifications(event_id);
CREATE INDEX IF NOT EXISTS idx_notifications_created_at ON notifications(created_at DESC);

-- ===================================
-- AUDIT SERVICE DATABASE
-- ===================================

\c audit_service;

CREATE TABLE IF NOT EXISTS audit_logs (
  id BIGSERIAL PRIMARY KEY,
  event_id UUID NOT NULL DEFAULT gen_random_uuid() UNIQUE,
  aggregate_id UUID NOT NULL,
  aggregate_type VARCHAR(100) NOT NULL,
  event_type VARCHAR(255) NOT NULL,
  payload JSONB NOT NULL,
  source_service VARCHAR(100),
  correlation_id VARCHAR(255),
  user_id VARCHAR(255),
  action VARCHAR(100),
  status VARCHAR(50),
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS audit_trail (
  id BIGSERIAL PRIMARY KEY,
  aggregate_id UUID NOT NULL,
  changes JSONB,
  changed_by VARCHAR(255),
  timestamp TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_aggregate ON audit_logs(aggregate_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_event_type ON audit_logs(event_type);
CREATE INDEX IF NOT EXISTS idx_audit_logs_created_at ON audit_logs(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_correlation ON audit_logs(correlation_id);

CREATE INDEX IF NOT EXISTS idx_audit_trail_aggregate ON audit_trail(aggregate_id);
CREATE INDEX IF NOT EXISTS idx_audit_trail_timestamp ON audit_trail(timestamp DESC);

-- ===================================
-- QUERY SERVICE DATABASE (CQRS Read Models)
-- ===================================

\c query_service;

CREATE TABLE IF NOT EXISTS payment_summaries (
  id BIGSERIAL PRIMARY KEY,
  payment_id UUID NOT NULL UNIQUE,
  payer_id VARCHAR(255) NOT NULL,
  payee_id VARCHAR(255) NOT NULL,
  amount DECIMAL(19, 2) NOT NULL,
  currency VARCHAR(3),
  status VARCHAR(50),
  payment_date DATE,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS user_statistics (
  id BIGSERIAL PRIMARY KEY,
  user_id VARCHAR(255) NOT NULL UNIQUE,
  total_payments_sent INT DEFAULT 0,
  total_payments_received INT DEFAULT 0,
  total_amount_sent DECIMAL(19, 2) DEFAULT 0,
  total_amount_received DECIMAL(19, 2) DEFAULT 0,
  last_payment_date TIMESTAMP WITH TIME ZONE,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS payment_metrics (
  id BIGSERIAL PRIMARY KEY,
  metric_date DATE NOT NULL,
  total_payments INT DEFAULT 0,
  total_amount DECIMAL(19, 2) DEFAULT 0,
  avg_amount DECIMAL(19, 2) DEFAULT 0,
  max_amount DECIMAL(19, 2) DEFAULT 0,
  created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_payment_summaries_payment_id ON payment_summaries(payment_id);
CREATE INDEX IF NOT EXISTS idx_payment_summaries_payer ON payment_summaries(payer_id);
CREATE INDEX IF NOT EXISTS idx_payment_summaries_payee ON payment_summaries(payee_id);
CREATE INDEX IF NOT EXISTS idx_payment_summaries_status ON payment_summaries(status);

CREATE INDEX IF NOT EXISTS idx_user_statistics_user ON user_statistics(user_id);
CREATE INDEX IF NOT EXISTS idx_user_statistics_last_payment ON user_statistics(last_payment_date DESC);

CREATE INDEX IF NOT EXISTS idx_payment_metrics_date ON payment_metrics(metric_date DESC);

-- ===================================
-- Grant permissions (optional)
-- ===================================

-- Grant all permissions to paycraft user on all databases
GRANT ALL PRIVILEGES ON DATABASE payment_service TO paycraft;
GRANT ALL PRIVILEGES ON DATABASE notification_service TO paycraft;
GRANT ALL PRIVILEGES ON DATABASE audit_service TO paycraft;
GRANT ALL PRIVILEGES ON DATABASE query_service TO paycraft;

-- ===================================
-- Insert seed data (optional - for testing)
-- ===================================

\c payment_service;

-- Insert sample payments for testing
INSERT INTO payments (payer_id, payee_id, amount, currency, status, payment_method, description, correlation_id)
VALUES
  ('user-001', 'merchant-001', 99.99, 'USD', 'COMPLETED', 'CREDIT_CARD', 'Test payment 1', 'corr-001'),
  ('user-002', 'merchant-002', 149.50, 'USD', 'PENDING', 'DEBIT_CARD', 'Test payment 2', 'corr-002'),
  ('user-003', 'merchant-001', 49.99, 'USD', 'FAILED', 'CREDIT_CARD', 'Test payment 3', 'corr-003')
ON CONFLICT DO NOTHING;

-- ===================================
-- Summary
-- ===================================
-- Created databases:
--   - payment_service (payments, outbox, idempotency_keys)
--   - notification_service (notifications, notification_log)
--   - audit_service (audit_logs, audit_trail)
--   - query_service (payment_summaries, user_statistics, payment_metrics)
--
-- Next steps:
--   1. Connect from Java services using datasource config
--   2. Use Liquibase/Flyway for version-controlled migrations
--   3. Monitor with pg_stat_statements extension
-- ===================================

