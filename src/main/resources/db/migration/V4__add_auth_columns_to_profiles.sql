ALTER TABLE profile_profiles
    ADD COLUMN password VARCHAR(255),
    ADD COLUMN role     VARCHAR(20) NOT NULL DEFAULT 'PUBLISHER',
    ADD CONSTRAINT ck_profile_profiles_role
        CHECK (role IN ('PUBLISHER', 'ADVERTISER', 'ADMIN'));
