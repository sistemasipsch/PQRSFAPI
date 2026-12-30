-- ============================================================================
-- ÁREAS POR SEDE: cada área pertenece a una o varias sedes
--
-- El backend crea esta tabla solo (spring.jpa.hibernate.ddl-auto=update) y, la primera vez,
-- deja cada área en todas las sedes. Después se ajusta en Configuración → Áreas.
-- Este script sirve para revisarla o crearla a mano; se puede ejecutar varias veces.
-- ============================================================================

CREATE TABLE IF NOT EXISTS area_sedes (
    area_id BIGINT       NOT NULL REFERENCES areas(id),
    sede    VARCHAR(120) NOT NULL,   -- nombre de la sede, igual que en usuario_sedes y pqrsf.sede
    orden   INTEGER      NOT NULL,   -- posición en la lista (desde 0)
    PRIMARY KEY (area_id, orden)
);

-- Revisar: áreas de cada sede
-- SELECT s.sede, string_agg(a.nombre, ', ' ORDER BY a.nombre) AS areas
--   FROM area_sedes s JOIN areas a ON a.id = s.area_id GROUP BY s.sede ORDER BY s.sede;
