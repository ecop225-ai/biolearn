-- =====================================================================
-- BioLearn · Migración 013 · Más espacio para los ids de grado y área académica
-- Los ids de grado y area_academica eran TINYINT UNSIGNED (máximo 255). Cada ejecución de
-- InstitucionesCatalogosSeleniumTest crea 5 grados y varias áreas; aunque limpieza_datos_selenium.sql
-- los borra, MySQL no reutiliza los números, así que el contador llegó a 255 y ya no se pueden crear más
-- (las pruebas CP-IC11 a CP-IC15 fallan esperando el mensaje «Grado … creado»).
-- Se pasan a SMALLINT UNSIGNED (máximo 65.535) en las tablas que los definen y en las que los usan.
-- MySQL 8 no deja cambiar el tipo de una columna con llave foránea (error 3780), así que primero se
-- quitan las 5 llaves foráneas, se cambian las columnas y se vuelven a crear igual que antes.
-- No cambia ningún dato ni el código Java (las entidades ya usan Integer).
-- Ejecutar una sola vez en MySQL Workbench sobre biolearn_db y luego recrear biolearn_test.
-- =====================================================================
USE biolearn_db;

-- Diagnóstico (antes): el siguiente número que asignaría MySQL a cada tabla.
SELECT TABLE_NAME, AUTO_INCREMENT FROM information_schema.TABLES
 WHERE TABLE_SCHEMA = 'biolearn_db' AND TABLE_NAME IN ('grado', 'area_academica');

-- 1. Quitar las llaves foráneas que apuntan a grado y area_academica
ALTER TABLE perfil_estudiante DROP FOREIGN KEY fk_est_grado, DROP FOREIGN KEY fk_est_area;
ALTER TABLE historial_grado   DROP FOREIGN KEY fk_hg_grado;
ALTER TABLE curso             DROP FOREIGN KEY fk_curso_grado, DROP FOREIGN KEY fk_curso_area;

-- 2. Cambiar las columnas
ALTER TABLE grado             MODIFY id_grado SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT;
ALTER TABLE area_academica    MODIFY id_area  SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT;
ALTER TABLE perfil_estudiante MODIFY id_grado SMALLINT UNSIGNED NOT NULL,
                              MODIFY id_area  SMALLINT UNSIGNED NOT NULL;
ALTER TABLE historial_grado   MODIFY id_grado SMALLINT UNSIGNED NOT NULL;
ALTER TABLE curso             MODIFY id_grado SMALLINT UNSIGNED NOT NULL,
                              MODIFY id_area  SMALLINT UNSIGNED NOT NULL;

-- 3. Volver a crear las llaves foráneas como estaban
ALTER TABLE perfil_estudiante
  ADD CONSTRAINT fk_est_grado   FOREIGN KEY (id_grado) REFERENCES grado(id_grado)         ON DELETE RESTRICT ON UPDATE CASCADE,
  ADD CONSTRAINT fk_est_area    FOREIGN KEY (id_area)  REFERENCES area_academica(id_area) ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE historial_grado
  ADD CONSTRAINT fk_hg_grado    FOREIGN KEY (id_grado) REFERENCES grado(id_grado)         ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE curso
  ADD CONSTRAINT fk_curso_grado FOREIGN KEY (id_grado) REFERENCES grado(id_grado)         ON DELETE RESTRICT ON UPDATE CASCADE,
  ADD CONSTRAINT fk_curso_area  FOREIGN KEY (id_area)  REFERENCES area_academica(id_area) ON DELETE RESTRICT ON UPDATE CASCADE;

-- Verificación 1: las 7 columnas deben decir smallint unsigned.
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = 'biolearn_db' AND COLUMN_NAME IN ('id_grado', 'id_area')
 ORDER BY TABLE_NAME, COLUMN_NAME;
-- Verificación 2: deben aparecer las 5 llaves foráneas.
SELECT TABLE_NAME, CONSTRAINT_NAME, REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE
 WHERE TABLE_SCHEMA = 'biolearn_db' AND REFERENCED_TABLE_NAME IN ('grado', 'area_academica')
 ORDER BY TABLE_NAME;
