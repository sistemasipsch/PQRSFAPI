-- ============================================================================
-- R1 · COORDINADORES DE SEDE Y FIRMA DE CORREO POR USUARIO
--
-- El backend crea estas columnas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
--
--   * La ubicación (sedes) de cada usuario ya está en usuario_sedes.
--   * Coordinador de sede = cargo con el permiso GESTIONAR_USUARIOS_SEDE
--     (Configuración → Permisos → grupo «Usuarios») y al menos una sede asignada.
--     Para que vea SOLO sus sedes, su cargo NO debe tener VER_TODAS_SEDES.
--   * Firma: lo vacío (NULL) usa el nombre y cargo de la cuenta y la dirección y
--     el teléfono institucionales.
-- ============================================================================

ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS firma_nombre    VARCHAR(150);
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS firma_cargo     VARCHAR(200);
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS firma_direccion VARCHAR(200);
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS firma_telefono  VARCHAR(100);

-- Ejemplo: otorgar el permiso a un cargo de coordinador y quitarle «Ver todas las sedes»
-- INSERT INTO permisos_cargo (cargo, permiso) VALUES ('Coordinador de sede', 'GESTIONAR_USUARIOS_SEDE');
-- DELETE FROM permisos_cargo WHERE cargo = 'Coordinador de sede' AND permiso = 'VER_TODAS_SEDES';
