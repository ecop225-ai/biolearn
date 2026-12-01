package co.biolearn.repository;

import co.biolearn.model.EntregaActividad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EntregaActividadRepository extends JpaRepository<EntregaActividad, Integer> {

    List<EntregaActividad> findByActividad_IdOrderByFechaEntregaAsc(Integer idActividad);

    Optional<EntregaActividad> findByActividad_IdAndEstudiante_Id(Integer idActividad, Integer idEstudiante);

    List<EntregaActividad> findByEstudiante_IdAndActividad_IdIn(Integer idEstudiante, Collection<Integer> idsActividad);

    long countByActividad_Id(Integer idActividad);

    long countByActividad_IdAndEstado(Integer idActividad, String estado);
}
