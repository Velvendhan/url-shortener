-- ═══════════════════════════════════════════════════════════════════════════
--  URL Shortener — PostgreSQL schema initialisation
--  Run once at container startup via docker-entrypoint-initdb.d
-- ═══════════════════════════════════════════════════════════════════════════

-- Sequences (allocationSize=50/100 in JPA for batch allocation)
CREATE SEQUENCE IF NOT EXISTS url_id_seq
    START WITH 1
    INCREMENT BY 50
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

CREATE SEQUENCE IF NOT EXISTS analytics_id_seq
    START WITH 1
    INCREMENT BY 100
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

-- ── urls table ───────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS urls (
    id           BIGINT       PRIMARY KEY DEFAULT nextval('url_id_seq'),
    short_code   VARCHAR(20)  NOT NULL,
    long_url     VARCHAR(2048) NOT NULL,
    custom_alias VARCHAR(50),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at   TIMESTAMPTZ,
    click_count  BIGINT       NOT NULL DEFAULT 0,

    CONSTRAINT uq_short_code   UNIQUE (short_code),
    CONSTRAINT uq_custom_alias UNIQUE (custom_alias)
);

-- Index for the primary lookup path (redirect)
CREATE UNIQUE INDEX IF NOT EXISTS idx_urls_short_code
    ON urls (short_code);

-- Index for idempotency check (duplicate long URL detection)
CREATE INDEX IF NOT EXISTS idx_urls_long_url
    ON urls (long_url);

-- Partial index: active (non-expired) links
CREATE INDEX IF NOT EXISTS idx_urls_active
    ON urls (short_code)
    WHERE expires_at IS NULL OR expires_at > NOW();

-- ── analytics table ──────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS analytics (
    id           BIGINT      PRIMARY KEY DEFAULT nextval('analytics_id_seq'),
    short_code   VARCHAR(20) NOT NULL,
    clicked_at   TIMESTAMPTZ NOT NULL,
    ip_address   VARCHAR(45),
    user_agent   VARCHAR(512),
    referer      VARCHAR(1024)
);

-- Primary analytics query: all events for a given short code
CREATE INDEX IF NOT EXISTS idx_analytics_short_code
    ON analytics (short_code, clicked_at DESC);

-- Time-range queries (dashboards, reports)
CREATE INDEX IF NOT EXISTS idx_analytics_clicked_at
    ON analytics (clicked_at DESC);

-- ── Helpful views ─────────────────────────────────────────────────────────────

-- Per-shortcode click summary
CREATE OR REPLACE VIEW url_click_summary AS
SELECT
    u.short_code,
    u.long_url,
    u.created_at,
    u.expires_at,
    u.click_count,
    MAX(a.clicked_at) AS last_clicked_at,
    COUNT(DISTINCT a.ip_address) AS unique_ips
FROM urls u
LEFT JOIN analytics a ON a.short_code = u.short_code
GROUP BY u.id, u.short_code, u.long_url, u.created_at, u.expires_at, u.click_count;

-- Top URLs by click count
CREATE OR REPLACE VIEW top_urls AS
SELECT short_code, long_url, click_count, created_at
FROM urls
ORDER BY click_count DESC
LIMIT 100;
