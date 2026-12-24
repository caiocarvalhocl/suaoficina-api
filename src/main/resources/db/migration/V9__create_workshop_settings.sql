CREATE TABLE workshop_settings (
    id BIGINT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    document VARCHAR(14),
    phone VARCHAR(20),
    email VARCHAR(120),
    address VARCHAR(200),
    city VARCHAR(80),
    state VARCHAR(2),
    CONSTRAINT chk_workshop_settings_singleton CHECK (id = 1)
);
