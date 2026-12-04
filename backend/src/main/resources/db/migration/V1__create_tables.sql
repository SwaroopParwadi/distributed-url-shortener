-- ==========================================
-- USERS TABLE
-- ==========================================

CREATE TABLE users (

    id BIGSERIAL PRIMARY KEY,

    email VARCHAR(255) NOT NULL UNIQUE,

    role VARCHAR(20) NOT NULL DEFAULT 'USER',

    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_user_role
        CHECK (role IN ('USER', 'ADMIN')),

    CONSTRAINT chk_user_status
        CHECK (status IN ('ACTIVE', 'BLOCKED')),

    CONSTRAINT chk_email_normalized
        CHECK (email = LOWER(TRIM(email)))
);


-- ==========================================
-- SHORT LINKS TABLE
-- ==========================================

CREATE TABLE short_links (

    id BIGSERIAL PRIMARY KEY,

    user_id BIGINT,

    short_code VARCHAR(32) NOT NULL UNIQUE,

    original_url TEXT NOT NULL,

    title VARCHAR(255),

    is_active BOOLEAN NOT NULL DEFAULT TRUE,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    expires_at TIMESTAMPTZ,

    CONSTRAINT fk_short_links_user

        FOREIGN KEY (user_id)

        REFERENCES users(id)

        ON DELETE RESTRICT
);


-- ==========================================
-- CLICK EVENTS TABLE
-- ==========================================

CREATE TABLE click_events (

    id BIGSERIAL PRIMARY KEY,

    short_link_id BIGINT NOT NULL,

    clicked_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    referrer TEXT,

    user_agent TEXT,

    country_code VARCHAR(2),

    request_id UUID NOT NULL UNIQUE,

    CONSTRAINT fk_click_events_link

        FOREIGN KEY (short_link_id)

        REFERENCES short_links(id)

        ON DELETE CASCADE
);


-- ==========================================
-- DAILY ANALYTICS TABLE
-- ==========================================

CREATE TABLE daily_link_stats (

    short_link_id BIGINT NOT NULL,

    stat_date DATE NOT NULL,

    click_count BIGINT NOT NULL DEFAULT 0,

    PRIMARY KEY (short_link_id, stat_date),

    CONSTRAINT chk_click_count
        CHECK (click_count >= 0),

    CONSTRAINT fk_daily_stats_link

        FOREIGN KEY (short_link_id)

        REFERENCES short_links(id)

        ON DELETE CASCADE
);


-- ==========================================
-- CONSUMED VERIFICATION TOKENS
-- ==========================================

CREATE TABLE consumed_verification_tokens (

    token_hash VARCHAR(64) PRIMARY KEY,

    consumed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    expires_at TIMESTAMPTZ NOT NULL
);


-- ==========================================
-- INDEXES
-- ==========================================

CREATE INDEX idx_short_links_user_created

    ON short_links(user_id, created_at DESC);


CREATE INDEX idx_short_links_expires

    ON short_links(expires_at);


CREATE INDEX idx_click_events_link_time

    ON click_events(short_link_id, clicked_at);


CREATE INDEX idx_consumed_tokens_expiry

    ON consumed_verification_tokens(expires_at);