-- =====================================================================
-- v25: tutelas y entes de control
-- El servidor lo aplica solo al iniciar (también carga los tipos iniciales); este archivo es la referencia.
-- =====================================================================

CREATE TABLE IF NOT EXISTS tipos_tutela (
    id          BIGSERIAL PRIMARY KEY,
    nombre      VARCHAR(100) NOT NULL UNIQUE,
    clase       VARCHAR(20)  NOT NULL,           -- TUTELA | ENTE_CONTROL
    descripcion VARCHAR(255),
    palabras    TEXT         NOT NULL,           -- separadas por comas
    plazo       INTEGER      NOT NULL,
    unidad      VARCHAR(20)  NOT NULL,           -- HORAS | DIAS_HABILES
    orden       INTEGER      NOT NULL,
    activo      BOOLEAN      NOT NULL,
    creado_el   TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS tutelas (
    id                    BIGSERIAL PRIMARY KEY,
    estado                VARCHAR(20)  NOT NULL, -- en espera | cancelada | radicado | revisado | en proceso | solucionado
    tipo_id               BIGINT REFERENCES tipos_tutela (id),
    consecutivo           VARCHAR(255) UNIQUE,   -- TUT-CH-00001-27
    consecutivo_respuesta VARCHAR(255),
    radicado_externo      VARCHAR(60),
    entidad               VARCHAR(200),
    correo_entidad        VARCHAR(150),
    accionante            VARCHAR(200),
    accionante_documento  VARCHAR(40),
    afectado              VARCHAR(200),
    afectado_documento    VARCHAR(40),
    accionado             VARCHAR(300),
    asunto                VARCHAR(300),
    descripcion           TEXT,
    observaciones         TEXT,
    fecha_recepcion       TIMESTAMP    NOT NULL,
    plazo                 INTEGER,
    unidad                VARCHAR(20),
    fecha_limite          TIMESTAMP    NOT NULL,
    limite_exacto         BOOLEAN,
    fecha_radicacion      TIMESTAMP,
    fecha_actualizacion   TIMESTAMP,
    responsable_asignado  VARCHAR(150) NOT NULL,
    asignada_el           TIMESTAMP,
    asignada_por          VARCHAR(150),
    sede                  VARCHAR(120),
    origen                VARCHAR(20)  NOT NULL, -- CORREO | MANUAL
    radicado_por          VARCHAR(150),
    radicado_por_nombre   VARCHAR(200),
    mensaje_id            VARCHAR(300) UNIQUE,
    remitente             VARCHAR(150),
    nombre_remitente      VARCHAR(150),
    mensaje               TEXT,
    motivo                VARCHAR(500),
    notas                 TEXT,
    motivo_cancelacion    VARCHAR(500),
    aviso_enviado         INTEGER
);
CREATE INDEX IF NOT EXISTS idx_tutelas_estado           ON tutelas (estado);
CREATE INDEX IF NOT EXISTS idx_tutelas_radicado_externo ON tutelas (radicado_externo);

CREATE TABLE IF NOT EXISTS tutela_adjuntos (
    id                  BIGSERIAL PRIMARY KEY,
    tutela_id           BIGINT       NOT NULL REFERENCES tutelas (id),
    tipo_documento      VARCHAR(40)  NOT NULL,   -- RECIBIDO | RESPUESTA
    nombre_original     VARCHAR(255) NOT NULL,
    nombre_almacenado   VARCHAR(255) NOT NULL UNIQUE,
    ruta_almacenamiento VARCHAR(500) NOT NULL,
    tipo_mime           VARCHAR(120) NOT NULL,
    tamano_bytes        BIGINT       NOT NULL,
    subido_el           TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS tutela_trazas (
    id                  BIGSERIAL PRIMARY KEY,
    tutela_id           BIGINT       NOT NULL REFERENCES tutelas (id),
    estado_anterior     VARCHAR(30),
    estado_nuevo        VARCHAR(30)  NOT NULL,
    observacion         TEXT,
    usuario_responsable VARCHAR(150) NOT NULL,
    fecha_registro      TIMESTAMP    NOT NULL,
    correo_destino      VARCHAR(1000),
    asunto              VARCHAR(300),
    mensaje             TEXT
);

-- series_consecutivo: base TUT-CH, con el año al final y dos cifras. salidas.tipo acepta también TUTELA.
