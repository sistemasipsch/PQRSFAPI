-- =====================================================================
-- v17: correo que se le envía a la persona al cancelar su solicitud en la sala de espera
-- Hibernate (ddl-auto=update) lo aplica solo al iniciar el servidor; este archivo es la referencia.
-- =====================================================================

-- Asunto y mensaje enviados. NULL = no se le escribió (no había remitente o el correo del sistema estaba apagado)
ALTER TABLE solicitudes_correo ADD COLUMN IF NOT EXISTS correo_cancelacion TEXT;
