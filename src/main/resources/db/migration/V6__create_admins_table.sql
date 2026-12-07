CREATE TABLE profile_admins (
    id BIGINT PRIMARY KEY,
    CONSTRAINT fk_admins_profile
        FOREIGN KEY (id) REFERENCES profile_profiles (id)
);

CREATE EXTENSION IF NOT EXISTS pgcrypto;

WITH inserted_admin AS (
    INSERT INTO profile_profiles (email, password, role, status, created_at)
    VALUES (
        'admin@affiliatelink.local',
        crypt('Admin123!', gen_salt('bf', 10)),
        'ADMIN',
        'ACTIVE',
        NOW()
    )
    ON CONFLICT (email) DO NOTHING
    RETURNING id
)
INSERT INTO profile_admins (id)
SELECT id FROM inserted_admin;
