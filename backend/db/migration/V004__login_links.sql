-- Login without a phone number or a code.
-- Owners sign in with a Google account, so an app_user may have no phone.
ALTER TABLE app_user ALTER COLUMN phone DROP NOT NULL;
ALTER TABLE app_user ADD COLUMN firebase_uid TEXT UNIQUE;
ALTER TABLE membership ALTER COLUMN phone DROP NOT NULL;

-- Households and helpers open a link from the owner. One link connects one phone to one membership.
-- Only the hash is stored, so the table cannot be used to log in.
CREATE TABLE login_link (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES membership(id) ON DELETE CASCADE,
    token_hash TEXT NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_by UUID REFERENCES app_user(id) ON DELETE CASCADE,
    used_device_id TEXT,
    used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_login_link_membership ON login_link (membership_id);
CREATE INDEX idx_login_link_used_by ON login_link (used_by);
