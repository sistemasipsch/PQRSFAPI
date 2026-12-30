-- =====================================================================
-- v23: solicitud interna y consecutivo de las salidas (CH-AAAA-0001)
-- El servidor lo aplica solo al iniciar; este archivo es la referencia.
-- =====================================================================

-- Todo lo que lleva consecutivo CH: respuestas que solucionan PQRSF y reintegros, y solicitudes internas a otras entidades.
CREATE TABLE IF NOT EXISTS salidas (
    id               BIGSERIAL PRIMARY KEY,
    consecutivo      VARCHAR(255) NOT NULL UNIQUE,
    tipo             VARCHAR(20)  NOT NULL,          -- INTERNA | PQRSF | REINTEGRO
    radicado         VARCHAR(255),                   -- solicitud que se respondió (null en las internas)
    sede             VARCHAR(120),
    entidad          VARCHAR(200),
    dirigido_a       VARCHAR(200),
    correo_destino   VARCHAR(1000),
    copia            VARCHAR(1000),
    asunto           VARCHAR(300) NOT NULL,
    mensaje          TEXT,
    fecha            TIMESTAMP    NOT NULL,
    usuario          VARCHAR(150) NOT NULL,
    usuario_nombre   VARCHAR(200),
    enviado          BOOLEAN                         -- solo internas: false = el correo del sistema estaba apagado
);

CREATE TABLE IF NOT EXISTS salida_adjuntos (
    id                  BIGSERIAL PRIMARY KEY,
    salida_id           BIGINT       NOT NULL REFERENCES salidas (id),
    nombre_original     VARCHAR(255) NOT NULL,
    nombre_almacenado   VARCHAR(255) NOT NULL UNIQUE,
    ruta_almacenamiento VARCHAR(500) NOT NULL,
    tipo_mime           VARCHAR(120) NOT NULL,
    tamano_bytes        BIGINT       NOT NULL
);

ALTER TABLE pqrsf      ADD COLUMN IF NOT EXISTS consecutivo_respuesta VARCHAR(255);
ALTER TABLE reintegros ADD COLUMN IF NOT EXISTS consecutivo_respuesta VARCHAR(255);

-- series_consecutivo: el servidor agrega la numeración original del módulo, con base 'CH'.
