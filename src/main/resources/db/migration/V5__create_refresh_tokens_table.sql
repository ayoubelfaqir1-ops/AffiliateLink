CREATE TABLE security_refresh_tokens (
    id          BIGSERIAL    PRIMARY KEY,
    token       VARCHAR(255) NOT NULL,
    profile_id  BIGINT       NOT NULL,
    expires_at  TIMESTAMP    NOT NULL,
    revoked     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL,
    CONSTRAINT uk_security_refresh_tokens_token UNIQUE (token),
    CONSTRAINT fk_security_refresh_tokens_profile
        FOREIGN KEY (profile_id) REFERENCES profile_profiles (id)
);

CREATE INDEX idx_security_refresh_tokens_profile_id
    ON security_refresh_tokens (profile_id);
