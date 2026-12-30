-- =====================================================================
-- v15: corregir los datos de una PQRSF recibida por correo antes de aceptarla
-- Hibernate (ddl-auto=update) lo aplica solo al iniciar el servidor; este archivo es la referencia.
-- =====================================================================

-- Campos que corrigió un funcionario (JSON: lista): volver a leer el correo no los cambia. NULL = ninguno
ALTER TABLE solicitudes_correo ADD COLUMN IF NOT EXISTS corregidos TEXT;
