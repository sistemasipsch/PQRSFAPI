-- v26: encuesta de satisfacción de servicios (la del QR de las tarjetas, que se responde en Google Forms).
-- Hibernate crea estas tablas al iniciar (ddl-auto=update); este archivo es para crearlas a mano.

CREATE TABLE IF NOT EXISTS encuestas_servicios (
    id                BIGSERIAL PRIMARY KEY,
    clave             VARCHAR(64)  NOT NULL UNIQUE,   -- huella de la respuesta: no entra dos veces
    fecha             TIMESTAMP    NOT NULL,
    paciente          VARCHAR(200),
    documento         VARCHAR(60),
    telefono          VARCHAR(60),
    aseguradora       VARCHAR(150),
    sede              VARCHAR(150),
    servicio          VARCHAR(200),
    profesional       VARCHAR(500),
    profesional_grupo VARCHAR(120),
    responsable       VARCHAR(500),
    responsable_grupo VARCHAR(120),
    atencion          VARCHAR(40),
    oportunidad       VARCHAR(40),
    canales           VARCHAR(40),
    experiencia       VARCHAR(40),
    recomendaria      VARCHAR(40),
    mejorar           TEXT,
    gusta             TEXT,
    cargado_el        TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_encuestas_servicios_fecha ON encuestas_servicios (fecha);
CREATE INDEX IF NOT EXISTS idx_encuestas_servicios_sede ON encuestas_servicios (sede);

CREATE TABLE IF NOT EXISTS tarjeta_qr (
    id              BIGINT PRIMARY KEY,               -- siempre 1
    enlace          VARCHAR(500),
    titulo          VARCHAR(120),
    texto           VARCHAR(300),
    imagen          TEXT,                             -- diseño propio (data URL); NULL = diseño del sistema
    poner_qr        BOOLEAN          NOT NULL,
    qr_x            DOUBLE PRECISION NOT NULL,        -- centro y lado del código, en porcentaje
    qr_y            DOUBLE PRECISION NOT NULL,
    qr_lado         DOUBLE PRECISION NOT NULL,
    actualizado_por VARCHAR(150),
    actualizado_el  TIMESTAMP
);
