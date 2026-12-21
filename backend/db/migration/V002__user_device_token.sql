-- 12. User Device Tokens (FCM Push Routing, §16)
CREATE TABLE user_device_token (
    id          UUID NOT NULL PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    device_id   TEXT NOT NULL,
    fcm_token   TEXT NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_user_device UNIQUE (user_id, device_id)
);
CREATE INDEX idx_user_device_token_user ON user_device_token (user_id);
