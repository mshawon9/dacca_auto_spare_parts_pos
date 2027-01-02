-- Run against the application's MySQL database after taking a backup.
-- Widen audit columns without modifying their existing contents.
ALTER TABLE sale_revisions
    MODIFY COLUMN before_snapshot LONGTEXT NOT NULL,
    MODIFY COLUMN after_snapshot LONGTEXT NOT NULL;
