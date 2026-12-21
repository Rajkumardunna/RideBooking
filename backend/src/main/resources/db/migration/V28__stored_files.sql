-- Uploaded files (ad photos, ad payment screenshots, driver/vehicle documents) kept inside PostgreSQL, so they
-- survive every backend redeploy on hosts whose disk is wiped (Render). Used when RB_STORAGE_PROVIDER=DATABASE
-- (the default). The key is the server-made name, e.g. "ad-images/<32 hex>.jpg"; the API URLs do not change.
-- Undo (only if needed): DROP TABLE stored_files;
CREATE TABLE stored_files (
    file_key     VARCHAR(200) PRIMARY KEY,
    content_type VARCHAR(100) NOT NULL,
    size_bytes   INT          NOT NULL,
    data         BYTEA        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
