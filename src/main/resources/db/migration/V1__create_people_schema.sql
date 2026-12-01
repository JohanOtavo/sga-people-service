CREATE TABLE person (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    document_type VARCHAR(2) NOT NULL CHECK (document_type IN ('CC','TI','CE','PA')),
    document_number VARCHAR(20) NOT NULL UNIQUE,
    first_names VARCHAR(60) NOT NULL CHECK (btrim(first_names) <> ''),
    last_names VARCHAR(60) NOT NULL CHECK (btrim(last_names) <> ''),
    email VARCHAR(120) NOT NULL UNIQUE,
    phone VARCHAR(20),
    category VARCHAR(10) NOT NULL CHECK (category IN ('ESTUDIANTE','DOCENTE')),
    status VARCHAR(10) NOT NULL DEFAULT 'ACTIVO' CHECK (status IN ('ACTIVO','INACTIVO')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT person_email_valid CHECK (position('@' IN email) > 1 AND email LIKE '%.%' AND email NOT LIKE '% %')
);
CREATE INDEX person_created_idx ON person(created_at DESC);
CREATE INDEX person_category_status_idx ON person(category, status);
