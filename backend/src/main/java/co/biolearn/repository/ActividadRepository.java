package co.biolearn.repository;

import co.biolearn.model.Actividad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ActividadRepository extends JpaRepository<Actividad, Integer> {

    List<Actividad> findByLeccion_IdOrderByFechaLimiteAscIdAsc(Integer idLeccion);

    /** Actividades visibles para los estudiantes de un curso (lección activa y actividad activa o cerrada). */
    List<Actividad> findByLeccion_Curso_IdAndLeccion_EstadoAndEstadoInOrderByFechaLimiteAscIdAsc(Integer idCurso, String estadoLeccion, Collection<String> estados);
}
