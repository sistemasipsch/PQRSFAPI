-- ============================================================================
-- ALERTAS DEL SEMÁFORO POR CORREO Y JEFES DE ÁREA
--
-- El backend crea estas tablas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
--
--   * area_jefes: usuarios que reciben el aviso si una PQRSF del área sigue sin gestión o se vence sin solución
--     (se eligen en Configuración → Áreas).
--   * alertas_sla: avisos ya enviados, para contar los recordatorios (máximo 6 por estado) y no repetir el de vencida.
-- ============================================================================

CREATE TABLE IF NOT EXISTS area_jefes (
    area_id    BIGINT NOT NULL REFERENCES areas(id),
    usuario_id BIGINT NOT NULL,
    PRIMARY KEY (area_id, usuario_id)
);

CREATE TABLE IF NOT EXISTS alertas_sla (
    id           BIGSERIAL PRIMARY KEY,
    pqrsf_id     BIGINT       NOT NULL,
    tipo         VARCHAR(20)  NOT NULL,   -- POR_VENCER | VENCIDA
    destinatario VARCHAR(150) NOT NULL,
    estado       VARCHAR(30)  NOT NULL,   -- estado de la solicitud al enviar el aviso
    enviada_el   TIMESTAMP    NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_alertas_sla_pqrsf ON alertas_sla (pqrsf_id);

-- Volver a enviar los avisos de una solicitud:
-- DELETE FROM alertas_sla WHERE pqrsf_id = (SELECT id FROM pqrsf WHERE consecutivo = 'PQRSF-CH-2026-00001');
