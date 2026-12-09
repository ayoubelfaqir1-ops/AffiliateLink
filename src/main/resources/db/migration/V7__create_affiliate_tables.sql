-- 1. Table: affiliate_participations
CREATE TABLE affiliate_participations (
    id            BIGSERIAL    PRIMARY KEY,
    publisher_id  BIGINT       NOT NULL,
    campaign_id   BIGINT       NOT NULL,
    advertiser_id BIGINT       NOT NULL,
    code          VARCHAR(64)  NOT NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    joined_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_affiliate_participations_pub_camp UNIQUE (publisher_id, campaign_id),
    CONSTRAINT uk_affiliate_participations_code UNIQUE (code)
);

CREATE INDEX idx_affiliate_participations_campaign_id ON affiliate_participations (campaign_id);
CREATE INDEX idx_affiliate_participations_advertiser_id ON affiliate_participations (advertiser_id);

-- 2. Table: affiliate_clicks
CREATE TABLE affiliate_clicks (
    id               BIGSERIAL   PRIMARY KEY,
    click_id         UUID        NOT NULL,
    participation_id BIGINT      NOT NULL,
    campaign_id      BIGINT      NOT NULL,
    ip_hash          CHAR(64)    NOT NULL,
    billable         BOOLEAN     NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_affiliate_clicks_click_id UNIQUE (click_id),
    CONSTRAINT fk_affiliate_clicks_participation
        FOREIGN KEY (participation_id) REFERENCES affiliate_participations (id) ON DELETE CASCADE
);

CREATE INDEX idx_affiliate_clicks_dedup
    ON affiliate_clicks (participation_id, ip_hash, created_at)
    WHERE billable;
CREATE INDEX idx_affiliate_clicks_campaign_id ON affiliate_clicks (campaign_id);

-- 3. Table: affiliate_conversions
CREATE TABLE affiliate_conversions (
    id            BIGSERIAL      PRIMARY KEY,
    click_id      BIGINT         NOT NULL,
    advertiser_id BIGINT         NOT NULL,
    order_id      VARCHAR(120)   NOT NULL,
    type          VARCHAR(20)    NOT NULL,
    amount        NUMERIC(12, 2),
    created_at    TIMESTAMPTZ    NOT NULL,
    CONSTRAINT fk_affiliate_conversions_click
        FOREIGN KEY (click_id) REFERENCES affiliate_clicks (id) ON DELETE CASCADE,
    CONSTRAINT uk_affiliate_conversions_adv_order UNIQUE (advertiser_id, order_id),
    CONSTRAINT ck_affiliate_conversions_type
        CHECK (type IN ('SIGNUP', 'SALE'))
);

CREATE INDEX idx_affiliate_conversions_click_id ON affiliate_conversions (click_id);

-- 4. Table: affiliate_campaign_budgets
CREATE TABLE affiliate_campaign_budgets (
    campaign_id  BIGINT         PRIMARY KEY,
    total_budget NUMERIC(12, 2) NOT NULL,
    committed    NUMERIC(12, 2) NOT NULL DEFAULT 0,
    exhausted    BOOLEAN        NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_affiliate_campaign_budgets_total
        CHECK (total_budget > 0),
    CONSTRAINT ck_affiliate_campaign_budgets_committed
        CHECK (committed >= 0 AND committed <= total_budget)
);

-- 5. Table: affiliate_commissions
CREATE TABLE affiliate_commissions (
    id               BIGSERIAL      PRIMARY KEY,
    participation_id BIGINT         NOT NULL,
    publisher_id     BIGINT         NOT NULL,
    campaign_id      BIGINT         NOT NULL,
    advertiser_id    BIGINT         NOT NULL,
    click_id         BIGINT,
    conversion_id    BIGINT,
    amount           NUMERIC(12, 2) NOT NULL,
    status           VARCHAR(20)    NOT NULL,
    motif            VARCHAR(255),
    version          BIGINT         NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_affiliate_commissions_click
        FOREIGN KEY (click_id) REFERENCES affiliate_clicks (id),
    CONSTRAINT fk_affiliate_commissions_conversion
        FOREIGN KEY (conversion_id) REFERENCES affiliate_conversions (id),
    CONSTRAINT fk_affiliate_commissions_budget
        FOREIGN KEY (campaign_id) REFERENCES affiliate_campaign_budgets (campaign_id),
    CONSTRAINT uk_affiliate_commissions_conversion UNIQUE (conversion_id),
    CONSTRAINT ck_affiliate_commissions_source
        CHECK (
            (click_id IS NOT NULL AND conversion_id IS NULL)
            OR (click_id IS NULL AND conversion_id IS NOT NULL)
        ),
    CONSTRAINT ck_affiliate_commissions_status
        CHECK (status IN ('EN_ATTENTE', 'VALIDEE', 'REFUSEE')),
    CONSTRAINT ck_affiliate_commissions_amount
        CHECK (amount > 0)
);

CREATE INDEX idx_affiliate_commissions_participation_id ON affiliate_commissions (participation_id);
CREATE INDEX idx_affiliate_commissions_publisher_id ON affiliate_commissions (publisher_id);
CREATE INDEX idx_affiliate_commissions_campaign_id ON affiliate_commissions (campaign_id);
CREATE INDEX idx_affiliate_commissions_advertiser_id ON affiliate_commissions (advertiser_id);
