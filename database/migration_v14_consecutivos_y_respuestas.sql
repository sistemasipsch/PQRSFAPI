-- =====================================================================
-- v14: consecutivo de las encuestas, numeración segura y archivos en las respuestas
-- Hibernate (ddl-auto=update) lo aplica solo al iniciar el servidor; este archivo es la referencia.
-- =====================================================================

-- Una fila por numeración (PQRSF-CH, CH-REI, CH-SAT). Se reserva mientras se radica: dos solicitudes simultáneas nunca toman el mismo número
CREATE TABLE IF NOT EXISTS series_consecutivo (
    base VARCHAR(20) PRIMARY KEY
);
INSERT INTO series_consecutivo (base) VALUES ('PQRSF-CH'), ('CH-REI'), ('CH-SAT') ON CONFLICT DO NOTHING;

-- Número de cada encuesta: CH-SAT-AAAA-00001. Al iniciar, el servidor numera las anteriores según su fecha
ALTER TABLE encuestas_satisfaccion ADD COLUMN IF NOT EXISTS consecutivo VARCHAR(30) UNIQUE;

-- true = archivo que un funcionario envió en la respuesta; NULL = lo aportó el ciudadano
ALTER TABLE pqrsf_adjuntos ADD COLUMN IF NOT EXISTS en_respuesta BOOLEAN;
