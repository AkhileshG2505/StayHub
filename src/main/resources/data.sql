-- Insert a test user first (required for hotel owner_id foreign key)
-- Password: "password" (BCrypt hash)
INSERT INTO app_user (id, email, password, name, date_of_birth, gender)
VALUES (1, 'test@example.com', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Test Owner', '1990-01-01', 'MALE');

-- Insert hotel with required NOT NULL columns
INSERT INTO hotel (id, name, city, active, owner_id)
VALUES (1, 'Test Hotel', 'Pune', true, 1);

-- Reset identity sequences to avoid conflicts with auto-generated IDs
ALTER SEQUENCE app_user_id_seq RESTART WITH 2;
ALTER SEQUENCE hotel_id_seq RESTART WITH 2;
