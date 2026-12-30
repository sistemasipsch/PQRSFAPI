-- =====================================================================
-- v20: el prefijo de los consecutivos ya no tiene un máximo de 14 letras: se amplían las columnas donde se guarda
-- El servidor lo aplica solo al iniciar (ConsecutivoService.ampliarColumnas); este archivo es la referencia.
-- =====================================================================

ALTER TABLE pqrsf ALTER COLUMN consecutivo SET DATA TYPE VARCHAR(255);
ALTER TABLE reintegros ALTER COLUMN consecutivo SET DATA TYPE VARCHAR(255);
ALTER TABLE encuestas_satisfaccion ALTER COLUMN consecutivo SET DATA TYPE VARCHAR(255);
ALTER TABLE solicitudes_correo ALTER COLUMN consecutivo SET DATA TYPE VARCHAR(255);
ALTER TABLE correos_revisados ALTER COLUMN consecutivo SET DATA TYPE VARCHAR(255);
ALTER TABLE auditoria_pqrsf ALTER COLUMN entidad_id SET DATA TYPE VARCHAR(255);
ALTER TABLE series_consecutivo ALTER COLUMN prefijo SET DATA TYPE VARCHAR(255);
