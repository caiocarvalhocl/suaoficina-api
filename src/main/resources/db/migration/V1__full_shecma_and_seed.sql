-- ============================================================================
-- ============================================================================

-- ============================================================================
-- 1. ESTRUTURA DO BANCO DE DADOS (SCHEMA)
-- ============================================================================

-- Tabela de Usuários (Users)
CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Clientes (Clients)
CREATE TABLE clients (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    document_number VARCHAR(18) UNIQUE, -- CPF/CNPJ
    phone VARCHAR(20),
    email VARCHAR(150),
    address VARCHAR(255),
    city VARCHAR(100),
    state VARCHAR(2),
    zip_code VARCHAR(10),
    notes TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Veículos (Vehicles)
CREATE TABLE vehicles (
    id BIGSERIAL PRIMARY KEY,
    client_id BIGINT NOT NULL REFERENCES clients(id),
    license_plate VARCHAR(10) NOT NULL UNIQUE,
    brand VARCHAR(50) NOT NULL,
    model VARCHAR(50) NOT NULL,
    year VARCHAR(4),
    color VARCHAR(30),
    chassis_number VARCHAR(30) UNIQUE,
    current_mileage INTEGER,
    notes TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Categorias (Categories)
CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(255),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Produtos (Products)
CREATE TABLE products (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    category_id BIGINT REFERENCES categories(id),
    barcode VARCHAR(50) UNIQUE,
    cost_price DECIMAL(10, 2),
    sale_price DECIMAL(10, 2) NOT NULL,
    stock_quantity INTEGER NOT NULL DEFAULT 0,
    minimum_stock INTEGER DEFAULT 0,
    unit VARCHAR(10) DEFAULT 'UN',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Ordens de Serviço (Service Orders)
CREATE TABLE service_orders (
    id BIGSERIAL PRIMARY KEY,
    client_id BIGINT NOT NULL REFERENCES clients(id),
    vehicle_id BIGINT NOT NULL REFERENCES vehicles(id),
    user_id BIGINT NOT NULL REFERENCES users(id),
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN', -- OPEN, IN_PROGRESS, WAITING_PARTS, COMPLETED, CANCELLED
    entry_mileage INTEGER,
    services_amount DECIMAL(10, 2) DEFAULT 0,
    parts_amount DECIMAL(10, 2) DEFAULT 0,
    discount_amount DECIMAL(10, 2) DEFAULT 0,
    total_amount DECIMAL(10, 2) DEFAULT 0,
    notes TEXT,
    completed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Itens da OS (Service Order Items)
CREATE TABLE service_order_items (
    id BIGSERIAL PRIMARY KEY,
    service_order_id BIGINT NOT NULL REFERENCES service_orders(id) ON DELETE CASCADE,
    type VARCHAR(10) NOT NULL, -- SERVICE, PART
    product_id BIGINT REFERENCES products(id),
    description VARCHAR(255) NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 1,
    unit_price DECIMAL(10, 2) NOT NULL,
    total_price DECIMAL(10, 2) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Tabela de Movimentações de Estoque (Stock Movements)
-- CORREÇÃO: Adicionadas colunas previous_quantity e new_quantity
CREATE TABLE stock_movements (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    type VARCHAR(20) NOT NULL, -- IN, OUT, ADJUSTMENT
    quantity INTEGER NOT NULL,
    previous_quantity INTEGER NOT NULL DEFAULT 0,
    new_quantity INTEGER NOT NULL DEFAULT 0,
    reason VARCHAR(255),
    service_order_id BIGINT REFERENCES service_orders(id),
    user_id BIGINT REFERENCES users(id),
    created_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'America/Sao_Paulo'),
    updated_at TIMESTAMP
);

-- Índices para Performance
CREATE INDEX idx_clients_name ON clients(name);
CREATE INDEX idx_clients_document ON clients(document_number);
CREATE INDEX idx_vehicles_plate ON vehicles(license_plate);
CREATE INDEX idx_products_name ON products(name);
CREATE INDEX idx_products_category ON products(category_id);
CREATE INDEX idx_so_status ON service_orders(status);
CREATE INDEX idx_so_created ON service_orders(created_at);
CREATE INDEX idx_stock_product ON stock_movements(product_id);

-- ============================================================================
-- 2. DADOS INICIAIS (SEED DATA)
-- ============================================================================

-- 2.1 Usuários (Admin + Operadores)
INSERT INTO users (name, email, password_hash, role, active) VALUES
('Administrador', 'disabled-seed-1@invalid.local', '!', 'ADMIN', FALSE),
('Maria Santos', 'disabled-seed-2@invalid.local', '!', 'OPERADOR', FALSE),
('João Pereira', 'disabled-seed-3@invalid.local', '!', 'OPERADOR', FALSE),
('Carlos Mecânico', 'disabled-seed-4@invalid.local', '!', 'OPERADOR', FALSE);

-- 2.2 Categorias
INSERT INTO categories (name, description) VALUES
('Filtros', 'Filtros de óleo, ar e combustível'),
('Pneus', 'Pneus e câmaras de ar'),
('Freios', 'Pastilhas, lonas e discos de freio'),
('Motor', 'Peças internas do motor'),
('Transmissão', 'Correntes, coroas e pinhões'),
('Elétrica', 'Componentes elétricos'),
('Suspensão', 'Amortecedores e componentes'),
('Lubrificantes', 'Óleos e graxas'),
('Acessórios', 'Acessórios diversos');

-- 2.3 Produtos
INSERT INTO products (name, description, category_id, barcode, cost_price, sale_price, stock_quantity, minimum_stock, active) VALUES
-- Filtros (category_id = 1)
('Filtro de Óleo Honda CG/Bros/XRE', 'Filtro de óleo original Honda', 1, '7891234567890', 18.50, 35.00, 45, 10, true),
('Filtro de Óleo Yamaha Factor/Fazer', 'Filtro de óleo original Yamaha', 1, '7891234567891', 19.00, 36.00, 32, 10, true),
('Filtro de Ar Honda CG 160', 'Elemento filtrante CG 160', 1, '7891234567892', 25.00, 48.00, 28, 8, true),
('Filtro de Ar Yamaha Factor 150', 'Elemento filtrante Factor', 1, '7891234567893', 27.00, 52.00, 22, 8, true),
('Filtro de Combustível Universal', 'Filtro de combustível inline', 1, '7891234567894', 8.00, 18.00, 60, 15, true),

-- Pneus (category_id = 2)
('Pneu Traseiro 90/90-18 Pirelli', 'Pirelli Super City', 2, '7891234567900', 145.00, 220.00, 12, 4, true),
('Pneu Dianteiro 2.75-18 Pirelli', 'Pirelli Super City', 2, '7891234567901', 125.00, 190.00, 10, 4, true),
('Pneu Traseiro 100/90-18 Michelin', 'Michelin Street', 2, '7891234567902', 180.00, 280.00, 8, 3, true),
('Pneu Dianteiro 80/100-18 Michelin', 'Michelin Street', 2, '7891234567903', 155.00, 240.00, 8, 3, true),
('Câmara de Ar 18 Aro', 'Câmara de ar aro 18', 2, '7891234567904', 22.00, 45.00, 35, 10, true),

-- Freios (category_id = 3)
('Pastilha de Freio Dianteira CG 160', 'Pastilha Cobreq', 3, '7891234567910', 28.00, 55.00, 40, 10, true),
('Pastilha de Freio Traseira CG 160', 'Pastilha Cobreq', 3, '7891234567911', 25.00, 48.00, 38, 10, true),
('Lona de Freio Traseira Biz/Pop', 'Lona Cobreq', 3, '7891234567912', 22.00, 42.00, 30, 8, true),
('Disco de Freio Dianteiro CG 160', 'Disco original', 3, '7891234567913', 85.00, 145.00, 8, 3, true),
('Fluido de Freio DOT4 500ml', 'Fluido Bosch', 3, '7891234567914', 28.00, 52.00, 25, 8, true),

-- Motor (category_id = 4)
('Kit Pistão CG 160 STD', 'Kit pistão + anéis', 4, '7891234567920', 120.00, 195.00, 6, 2, true),
('Junta do Motor CG 160 (Kit)', 'Kit completo de juntas', 4, '7891234567921', 65.00, 110.00, 12, 4, true),
('Biela Honda CG 160', 'Biela completa', 4, '7891234567922', 180.00, 290.00, 4, 2, true),
('Válvula Admissão CG 160', 'Válvula original', 4, '7891234567923', 45.00, 85.00, 8, 3, true),
('Válvula Escape CG 160', 'Válvula original', 4, '7891234567924', 48.00, 90.00, 8, 3, true),

-- Transmissão (category_id = 5)
('Kit Relação CG 160 (43/15)', 'Coroa + Pinhão + Corrente', 5, '7891234567930', 85.00, 145.00, 15, 5, true),
('Kit Relação Bros 160', 'Coroa + Pinhão + Corrente', 5, '7891234567931', 95.00, 165.00, 10, 4, true),
('Corrente 428H 118L', 'Corrente de transmissão', 5, '7891234567932', 55.00, 95.00, 20, 6, true),
('Coroa 43 Dentes CG', 'Coroa de transmissão', 5, '7891234567933', 38.00, 68.00, 18, 5, true),
('Pinhão 15 Dentes CG', 'Pinhão de transmissão', 5, '7891234567934', 18.00, 35.00, 25, 8, true),

-- Elétrica (category_id = 6)
('Bateria Moura 5Ah', 'Bateria selada', 6, '7891234567940', 120.00, 195.00, 10, 3, true),
('Bateria Moura 7Ah', 'Bateria selada', 6, '7891234567941', 155.00, 250.00, 8, 3, true),
('Vela de Ignição NGK CG', 'Vela NGK CPR8EA-9', 6, '7891234567942', 18.00, 35.00, 50, 15, true),
('Bobina de Ignição CG 160', 'Bobina original', 6, '7891234567943', 85.00, 145.00, 6, 2, true),
('Retificador/Regulador CG 160', 'Regulador de voltagem', 6, '7891234567944', 75.00, 130.00, 5, 2, true),
('Relé de Partida CG', 'Relé automático', 6, '7891234567945', 35.00, 65.00, 12, 4, true),
('Estator Completo CG 160', 'Estator do alternador', 6, '7891234567946', 180.00, 295.00, 3, 2, true),

-- Suspensão (category_id = 7)
('Amortecedor Traseiro CG (Par)', 'Par de amortecedores', 7, '7891234567950', 145.00, 240.00, 8, 3, true),
('Retentor de Bengala CG (Par)', 'Par de retentores', 7, '7891234567951', 28.00, 52.00, 20, 6, true),
('Óleo de Bengala 500ml', 'Óleo 10W', 7, '7891234567952', 32.00, 58.00, 15, 5, true),
('Bucha de Balança CG (Kit)', 'Kit buchas', 7, '7891234567953', 35.00, 65.00, 18, 5, true),
('Rolamento Direção CG (Kit)', 'Kit com 2 rolamentos', 7, '7891234567954', 55.00, 95.00, 10, 3, true),

-- Lubrificantes (category_id = 8)
('Óleo Motor 10W30 Semissintético 1L', 'Óleo Mobil Super Moto', 8, '7891234567960', 28.00, 48.00, 80, 20, true),
('Óleo Motor 20W50 Mineral 1L', 'Óleo Mobil Super Moto', 8, '7891234567961', 22.00, 38.00, 60, 20, true),
('Óleo Câmbio 80W90 1L', 'Óleo para câmbio', 8, '7891234567962', 32.00, 55.00, 25, 8, true),
('Graxa Branca Spray 300ml', 'Graxa para corrente', 8, '7891234567963', 25.00, 45.00, 30, 10, true),
('Limpa Carburador Spray', 'Descarbonizante', 8, '7891234567964', 22.00, 42.00, 20, 8, true),

-- Acessórios (category_id = 9)
('Manopla Universal (Par)', 'Par de manoplas', 9, '7891234567970', 15.00, 32.00, 25, 8, true),
('Retrovisor Universal (Par)', 'Par de retrovisores', 9, '7891234567971', 28.00, 55.00, 15, 5, true),
('Pisca LED Universal (Par)', 'Par de piscas', 9, '7891234567972', 35.00, 68.00, 18, 5, true),
('Guidão Alumínio CG', 'Guidão esportivo', 9, '7891234567973', 85.00, 145.00, 6, 2, true),
('Protetor de Motor CG', 'Protetor lateral', 9, '7891234567974', 120.00, 195.00, 4, 2, true);

SELECT setseed(0.42);

CREATE FUNCTION pg_temp.rnd(low INT, high INT) RETURNS INT LANGUAGE sql VOLATILE AS $$
    SELECT low + floor(random() * (high - low + 1))::INT
$$;

CREATE FUNCTION pg_temp.move(p_product BIGINT, p_type TEXT, p_quantity INT, p_time TIMESTAMP,
                             p_reason TEXT, p_user BIGINT, p_order BIGINT) RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE
    previous INT;
    following INT;
BEGIN
    SELECT stock_quantity INTO previous FROM products WHERE id = p_product;
    following := CASE p_type
        WHEN 'IN' THEN previous + p_quantity
        WHEN 'OUT' THEN previous - p_quantity
        ELSE p_quantity
    END;
    UPDATE products SET stock_quantity = following WHERE id = p_product;
    INSERT INTO stock_movements (product_id, type, quantity, previous_quantity, new_quantity, reason,
                                 service_order_id, user_id, created_at)
    VALUES (p_product, p_type, p_quantity, previous, following, p_reason, p_order, p_user, p_time);
END $$;

CREATE TEMP TABLE sim_job (service TEXT, price NUMERIC(10, 2), pattern TEXT) ON COMMIT DROP;
INSERT INTO sim_job VALUES
    ('Troca de óleo', 40, 'Óleo Motor%'),
    ('Troca de óleo', 40, 'Óleo Motor%'),
    ('Troca de filtro de óleo', 25, 'Filtro de Óleo%'),
    ('Revisão geral', 180, 'Óleo Motor%'),
    ('Troca de pastilhas', 80, 'Pastilha%'),
    ('Troca de fluido de freio', 60, 'Fluido de Freio%'),
    ('Troca de kit relação', 120, 'Kit Relação%'),
    ('Instalação de corrente', 70, 'Corrente%'),
    ('Troca de bateria', 30, 'Bateria%'),
    ('Troca de vela', 35, 'Vela%'),
    ('Troca de filtro de ar', 30, 'Filtro de Ar%'),
    ('Troca de pneu', 50, 'Pneu%'),
    ('Regulagem de válvulas', 220, NULL),
    ('Diagnóstico elétrico', 90, NULL);

CREATE TEMP TABLE sim_vehicle (id BIGINT, client_id BIGINT, joined INT, mileage INT, last_day INT) ON COMMIT DROP;
CREATE TEMP TABLE sim_arrival (product_id BIGINT PRIMARY KEY, day INT) ON COMMIT DROP;

DO $$
DECLARE
    days CONSTANT INT := 730;
    total_clients CONSTANT INT := 180;
    total_vehicles CONSTANT INT := 240;
    first_names TEXT[] := ARRAY['Ana','Bruno','Camila','Diego','Eduarda','Felipe','Gabriela','Henrique','Isabela',
        'Jorge','Larissa','Marcelo','Natália','Otávio','Paula','Rafael','Sabrina','Thiago','Vanessa','William'];
    last_names TEXT[] := ARRAY['Silva','Santos','Oliveira','Costa','Ferreira','Ribeiro','Carvalho','Araújo','Melo'];
    cities TEXT[] := ARRAY['São Paulo','Osasco','Guarulhos','Campinas','Santo André','Barueri'];
    brands TEXT[] := ARRAY['Honda','Honda','Honda','Honda','Honda','Yamaha','Yamaha','Yamaha','Suzuki','Kawasaki'];
    models TEXT[] := ARRAY['CG 160','Biz 125','NXR 160 Bros','CB 300F','PCX 160','Factor 150','Fazer 250',
        'XTZ 150','Yes 125','Ninja 400'];
    colors TEXT[] := ARRAY['Preta','Vermelha','Azul','Prata','Branca','Cinza'];
    start_day TIMESTAMP := date_trunc('day', (now() AT TIME ZONE 'America/Sao_Paulo')) - INTERVAL '730 days';
    users_ids BIGINT[];
    joined_day INT;
    owner_index INT;
    model_index INT;
    new_id BIGINT;
    vehicle sim_vehicle%ROWTYPE;
    product products%ROWTYPE;
    job sim_job%ROWTYPE;
    d INT;
    n INT;
    volume INT;
    age INT;
    operator_id BIGINT;
    opened TIMESTAMP;
    finished TIMESTAMP;
    morning TIMESTAMP;
    order_id BIGINT;
    order_status TEXT;
    entry INT;
    used BIGINT[];
    used_product BIGINT;
    first_service TEXT;
    jobs_count INT;
    services NUMERIC(10, 2);
    parts NUMERIC(10, 2);
    discount NUMERIC(10, 2);
BEGIN
    SELECT array_agg(id ORDER BY id) INTO users_ids FROM users;
    FOR i IN 0 .. total_clients - 1 LOOP
        joined_day := CASE WHEN i < total_clients * 0.3 THEN 0
            ELSE floor((i - total_clients * 0.3) / (total_clients * 0.7) * (days - 20))::INT END;
        INSERT INTO clients (name, document_number, phone, email, city, state, active, created_at)
        VALUES (
            first_names[1 + i % array_length(first_names, 1)] || ' ' || last_names[1 + i % array_length(last_names, 1)],
            '000.' || lpad((i + 1)::TEXT, 3, '0') || '.000-00',
            '(11) 9' || pg_temp.rnd(1000, 9999) || '-' || pg_temp.rnd(1000, 9999),
            'cliente' || (i + 1) || '@example.com',
            cities[pg_temp.rnd(1, array_length(cities, 1))],
            'SP',
            random() > 0.04,
            start_day + joined_day * INTERVAL '1 day' + INTERVAL '9 hours');
    END LOOP;

    FOR i IN 1 .. total_vehicles LOOP
        owner_index := CASE WHEN i <= total_clients THEN i - 1 ELSE pg_temp.rnd(0, total_clients - 1) END;
        joined_day := CASE WHEN owner_index < total_clients * 0.3 THEN 0
            ELSE floor((owner_index - total_clients * 0.3) / (total_clients * 0.7) * (days - 20))::INT END;
        model_index := pg_temp.rnd(1, array_length(models, 1));
        entry := pg_temp.rnd(500, 30000);
        INSERT INTO vehicles (client_id, license_plate, brand, model, year, color, current_mileage, created_at)
        VALUES (
            owner_index + 1,
            'S' || chr(65 + (i / 26) % 26) || chr(65 + i % 26) || (i % 10) || chr(65 + (i * 7) % 26)
                || lpad((i % 100)::TEXT, 2, '0'),
            brands[model_index],
            models[model_index],
            pg_temp.rnd(2016, 2024)::TEXT,
            colors[pg_temp.rnd(1, array_length(colors, 1))],
            entry,
            start_day + joined_day * INTERVAL '1 day' + INTERVAL '9 hours')
        RETURNING id INTO new_id;
        INSERT INTO sim_vehicle VALUES (new_id, owner_index + 1, joined_day, entry, joined_day);
    END LOOP;

    UPDATE products SET stock_quantity = 0, created_at = start_day WHERE active;
    FOR product IN SELECT * FROM products WHERE active ORDER BY id LOOP
        PERFORM pg_temp.move(product.id, 'IN', greatest(coalesce(product.minimum_stock, 0), 3) * 3,
            start_day + INTERVAL '7 hours', 'Estoque inicial', users_ids[1], NULL);
    END LOOP;

    FOR d IN 0 .. days LOOP
        morning := least(start_day + d * INTERVAL '1 day' + INTERVAL '7 hours', (now() AT TIME ZONE 'America/Sao_Paulo'));

        FOR product IN SELECT p.* FROM products p JOIN sim_arrival a ON a.product_id = p.id
                       WHERE a.day = d ORDER BY p.id LOOP
            PERFORM pg_temp.move(product.id, 'IN', greatest(coalesce(product.minimum_stock, 0), 3) * 3,
                morning, 'Compra de fornecedor', users_ids[1], NULL);
            DELETE FROM sim_arrival a WHERE a.product_id = product.id;
        END LOOP;

        IF d % 30 = 15 THEN
            SELECT * INTO product FROM products WHERE active ORDER BY random() LIMIT 1;
            IF product.stock_quantity > 0 THEN
                PERFORM pg_temp.move(product.id, 'ADJUSTMENT', product.stock_quantity - 1,
                    morning, 'Inventário', users_ids[1], NULL);
            END IF;
        END IF;

        CONTINUE WHEN extract(DOW FROM start_day + d * INTERVAL '1 day') = 0;

        volume := 1 + round(d::NUMERIC / days * 2)::INT + pg_temp.rnd(0, 1);

        FOR n IN 0 .. volume - 1 LOOP
            SELECT * INTO vehicle FROM sim_vehicle v WHERE v.joined <= d ORDER BY random() LIMIT 1;
            operator_id := users_ids[pg_temp.rnd(1, array_length(users_ids, 1))];
            opened := least(start_day + d * INTERVAL '1 day' + (8 + n * 9.0 / volume) * INTERVAL '1 hour',
                (now() AT TIME ZONE 'America/Sao_Paulo'));
            finished := least(opened + pg_temp.rnd(1, 30) * INTERVAL '1 hour', (now() AT TIME ZONE 'America/Sao_Paulo'));
            age := days - d;

            order_status := CASE WHEN random() < 0.06 THEN 'CANCELLED' ELSE 'COMPLETED' END;
            IF age <= 7 AND random() < (CASE WHEN age <= 1 THEN 0.9 ELSE 0.35 END) THEN
                order_status := (ARRAY['OPEN','IN_PROGRESS','IN_PROGRESS','WAITING_PARTS'])[pg_temp.rnd(1, 4)];
            END IF;

            entry := vehicle.mileage + (d - vehicle.last_day) * pg_temp.rnd(15, 45);
            UPDATE sim_vehicle v SET mileage = entry, last_day = d WHERE v.id = vehicle.id;

            INSERT INTO service_orders (client_id, vehicle_id, user_id, status, entry_mileage, created_at, completed_at)
            VALUES (vehicle.client_id, vehicle.id, operator_id, order_status, entry, opened,
                CASE WHEN order_status = 'COMPLETED' THEN finished END)
            RETURNING id INTO order_id;

            used := ARRAY[]::BIGINT[];
            first_service := NULL;
            jobs_count := CASE WHEN random() < 0.25 THEN 2 ELSE 1 END;

            FOR j IN 1 .. jobs_count LOOP
                SELECT * INTO job FROM sim_job ORDER BY random() LIMIT 1;
                CONTINUE WHEN job.service = first_service;
                first_service := job.service;

                INSERT INTO service_order_items (service_order_id, type, description, quantity, unit_price,
                                                 total_price, created_at)
                VALUES (order_id, 'SERVICE', job.service, 1, job.price, job.price, opened);

                SELECT * INTO product FROM products
                WHERE active AND name ILIKE job.pattern ORDER BY random() LIMIT 1;
                CONTINUE WHEN NOT FOUND;

                IF product.stock_quantity < 1 THEN
                    PERFORM pg_temp.move(product.id, 'IN', greatest(coalesce(product.minimum_stock, 0), 3) * 3,
                        opened, 'Compra emergencial', users_ids[1], NULL);
                END IF;
                PERFORM pg_temp.move(product.id, 'OUT', 1, opened,
                    'Saída automática - OS #' || order_id, operator_id, order_id);
                used := used || product.id;

                INSERT INTO service_order_items (service_order_id, type, product_id, description, quantity,
                                                 unit_price, total_price, created_at)
                VALUES (order_id, 'PART', product.id, product.name, 1, product.sale_price, product.sale_price, opened);

                INSERT INTO sim_arrival
                SELECT p.id, d + pg_temp.rnd(3, 12) FROM products p
                WHERE p.id = product.id AND p.stock_quantity <= coalesce(p.minimum_stock, 0)
                ON CONFLICT DO NOTHING;
            END LOOP;

            IF order_status = 'CANCELLED' THEN
                FOREACH used_product IN ARRAY used LOOP
                    PERFORM pg_temp.move(used_product, 'IN', 1, opened,
                        'Estorno - OS #' || order_id || ' cancelada', operator_id, order_id);
                END LOOP;
            END IF;

            SELECT coalesce(sum(total_price) FILTER (WHERE type = 'SERVICE'), 0),
                   coalesce(sum(total_price) FILTER (WHERE type = 'PART'), 0)
            INTO services, parts
            FROM service_order_items WHERE service_order_id = order_id;
            discount := CASE WHEN random() < 0.08 THEN round((services + parts) * 0.05) ELSE 0 END;

            UPDATE service_orders
            SET services_amount = services, parts_amount = parts, discount_amount = discount,
                total_amount = services + parts - discount
            WHERE id = order_id;

            IF order_status = 'COMPLETED' THEN
                UPDATE vehicles SET current_mileage = entry WHERE id = vehicle.id;
            END IF;
        END LOOP;
    END LOOP;
END $$;
