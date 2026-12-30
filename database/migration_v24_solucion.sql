-- =====================================================================
-- v24: la respuesta completa queda guardada para la pestaña «Solución»
-- El servidor lo aplica solo al iniciar; este archivo es la referencia.
-- =====================================================================

ALTER TABLE traza_pqrsf      ADD COLUMN IF NOT EXISTS correo_destino VARCHAR(1000);
ALTER TABLE traza_pqrsf      ADD COLUMN IF NOT EXISTS asunto         VARCHAR(300);
ALTER TABLE traza_pqrsf      ADD COLUMN IF NOT EXISTS mensaje        TEXT;
ALTER TABLE reintegro_trazas ADD COLUMN IF NOT EXISTS correo_destino VARCHAR(1000);
ALTER TABLE reintegro_trazas ADD COLUMN IF NOT EXISTS asunto         VARCHAR(300);
ALTER TABLE reintegro_trazas ADD COLUMN IF NOT EXISTS mensaje        TEXT;

-- reintegro_adjuntos.tipo_documento acepta también RESPUESTA: archivo enviado al solucionar.
