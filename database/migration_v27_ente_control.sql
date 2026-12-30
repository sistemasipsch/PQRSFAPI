-- v27: lo que envía un ente de control es una PQRSF más; aquí queda cuál ente la envió.
-- Hibernate agrega estas columnas al iniciar (ddl-auto=update); este archivo es para agregarlas a mano.
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS ente_control VARCHAR(150);
ALTER TABLE solicitudes_correo ADD COLUMN IF NOT EXISTS ente_control VARCHAR(150);
