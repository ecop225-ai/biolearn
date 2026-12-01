-- =====================================================================
-- BioLearn · Migración 012 · Actividades (tareas) con entregas, calificación y ampliación de plazos
--   - actividad: archivo de referencia del docente (plantilla, guía) y un índice por lección y estado.
--   - entrega_actividad: comentario del estudiante, sugerencias del docente y el estado «devuelta»
--     (el docente pide correcciones y el estudiante puede volver a entregar). Una entrega por estudiante
--     y actividad (uq_entrega_actividad): al volver a entregar se reemplaza el archivo.
--   - prorroga_actividad (nueva): fecha límite distinta para un estudiante (incapacidad, calamidad…),
--     con el motivo y el docente que la otorgó. Una por estudiante y actividad.
--   - cambio_plazo_actividad (nueva): historial de las ampliaciones de la fecha límite para todo el curso
--     (paro, falla de conectividad, evento institucional…), con la fecha anterior, la nueva y el motivo.
--   - notificacion.tipo: se agrega «actividad».
-- Ejecutar una sola vez en MySQL Workbench (biolearn_db) y luego recrear biolearn_test
-- (sql/crear_biolearn_test.md). Pasan de 58 a 60 tablas.
-- =====================================================================
USE biolearn_db;

ALTER TABLE actividad
  ADD COLUMN archivo_referencia_url    VARCHAR(500) NULL AFTER instrucciones,
  ADD COLUMN archivo_referencia_nombre VARCHAR(250) NULL AFTER archivo_referencia_url,
  ADD INDEX idx_actividad_leccion_estado (id_leccion, estado);

ALTER TABLE entrega_actividad
  ADD COLUMN comentario_estudiante TEXT NULL AFTER tamanio_kb,
  ADD COLUMN sugerencias           TEXT NULL AFTER comentario_revisor,
  MODIFY estado ENUM('entregada','revisada','devuelta','rechazada') NOT NULL DEFAULT 'entregada',
  ADD CONSTRAINT uq_entrega_actividad UNIQUE (id_actividad, id_estudiante);

CREATE TABLE prorroga_actividad (
    id_prorroga     INT UNSIGNED  NOT NULL AUTO_INCREMENT,
    id_actividad    INT UNSIGNED  NOT NULL,
    id_estudiante   INT UNSIGNED  NOT NULL,
    id_docente      INT UNSIGNED  NOT NULL,                -- docente que la otorgó
    fecha_limite    DATETIME      NOT NULL,                -- nueva fecha límite solo para ese estudiante
    motivo          VARCHAR(500)  NOT NULL,
    creada_en       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizada_en  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_prorroga_actividad   PRIMARY KEY (id_prorroga),
    CONSTRAINT uq_prorroga_actividad   UNIQUE (id_actividad, id_estudiante),
    CONSTRAINT fk_prorroga_actividad   FOREIGN KEY (id_actividad)
        REFERENCES actividad(id_actividad) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_prorroga_estudiante  FOREIGN KEY (id_estudiante)
        REFERENCES perfil_estudiante(id_estudiante) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_prorroga_docente     FOREIGN KEY (id_docente)
        REFERENCES perfil_docente(id_docente) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Prórroga individual de una actividad: reemplaza la fecha límite general para un estudiante.';

CREATE TABLE cambio_plazo_actividad (
    id_cambio       INT UNSIGNED  NOT NULL AUTO_INCREMENT,
    id_actividad    INT UNSIGNED  NOT NULL,
    id_docente      INT UNSIGNED  NOT NULL,                -- docente que amplió el plazo
    fecha_anterior  DATETIME      NULL,
    fecha_nueva     DATETIME      NOT NULL,
    motivo          VARCHAR(500)  NOT NULL,
    cambiado_en     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_cambio_plazo_actividad PRIMARY KEY (id_cambio),
    CONSTRAINT fk_cambio_plazo_actividad FOREIGN KEY (id_actividad)
        REFERENCES actividad(id_actividad) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_cambio_plazo_docente   FOREIGN KEY (id_docente)
        REFERENCES perfil_docente(id_docente) ON DELETE RESTRICT ON UPDATE CASCADE,
    INDEX idx_cambio_plazo_actividad (id_actividad, cambiado_en)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
  COMMENT='Historial de ampliaciones de la fecha límite general de una actividad.';

ALTER TABLE notificacion
  MODIFY tipo ENUM('pago','inscripcion','leccion','evaluacion','foro','mensaje','certificado','reembolso','sistema','actividad') NOT NULL;

-- Verificación
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = 'biolearn_db'
   AND ((TABLE_NAME = 'actividad' AND COLUMN_NAME LIKE 'archivo_referencia%')
     OR (TABLE_NAME = 'entrega_actividad' AND COLUMN_NAME IN ('comentario_estudiante', 'sugerencias', 'estado'))
     OR (TABLE_NAME = 'notificacion' AND COLUMN_NAME = 'tipo'));
SELECT COUNT(*) AS tablas FROM information_schema.TABLES WHERE TABLE_SCHEMA = 'biolearn_db';
