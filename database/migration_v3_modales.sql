-- ============================================================================
-- MÓDULO DE MODALES (imagen que se muestra al abrir un formulario público)
-- y marcador de encuestas vistas por usuario.
--
-- El backend crea estas tablas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
--
--   Inhabilitar un modal  = borrado lógico (activo = false, queda guardado).
--   Eliminar un modal     = borrado físico: la imagen se borra en cascada.
-- ============================================================================

CREATE TABLE IF NOT EXISTS modales (
    id                  BIGSERIAL PRIMARY KEY,
    titulo              VARCHAR(150) NOT NULL,
    formulario          VARCHAR(20)  NOT NULL,          -- PQRSF | REINTEGROS | SATISFACCION
    ancho_porcentaje    INTEGER      NOT NULL DEFAULT 60, -- 30 a 100 (% del ancho de la pantalla)
    activo              BOOLEAN      NOT NULL DEFAULT FALSE,
    nombre_archivo      VARCHAR(200),
    tipo_mime           VARCHAR(40)  NOT NULL,
    tamano_bytes        BIGINT       NOT NULL,
    creado_por          VARCHAR(150),
    fecha_creacion      TIMESTAMP    NOT NULL DEFAULT NOW(),
    actualizado_por     VARCHAR(150),
    fecha_actualizacion TIMESTAMP    NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_modal_formulario_activo ON modales (formulario, activo);

-- Imagen en base64 (tabla aparte para que los listados no la carguen)
CREATE TABLE IF NOT EXISTS modal_imagenes (
    modal_id         BIGINT PRIMARY KEY,
    contenido_base64 TEXT NOT NULL
);

-- Llave foránea con borrado en cascada (se recrea por si existía sin CASCADE)
ALTER TABLE modal_imagenes DROP CONSTRAINT IF EXISTS fk_modal_imagen_modal;
ALTER TABLE modal_imagenes
    ADD CONSTRAINT fk_modal_imagen_modal FOREIGN KEY (modal_id) REFERENCES modales (id) ON DELETE CASCADE;

-- Indicador de encuestas de satisfacción nuevas: última encuesta que vio cada usuario
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS encuesta_vista_hasta_id BIGINT;
