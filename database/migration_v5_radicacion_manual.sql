-- ============================================================================
-- RADICACIÓN MANUAL: ORIGEN Y AUTORÍA DE CADA PQRSF
--
-- El backend crea estas columnas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
--
--   * origen: WEB (formulario público) o MANUAL (radicada por un funcionario en el panel).
--     NULL en las solicitudes anteriores a este cambio: se muestran como WEB.
--   * El permiso RADICAR_MANUAL se marca en Configuración → Permisos (grupo «PQRSF»).
--     Los roles que ya existían NO lo reciben solos; el Super Administrador siempre lo tiene.
-- ============================================================================

ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS origen                   VARCHAR(20);
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS radicado_por             VARCHAR(150);
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS radicado_por_nombre      VARCHAR(120);
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS area_asignada_por        VARCHAR(150);
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS area_asignada_por_nombre VARCHAR(120);
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS fecha_asignacion_area    TIMESTAMP;
