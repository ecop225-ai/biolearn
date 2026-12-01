package co.biolearn.repository;

import co.biolearn.model.ProrrogaActividad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProrrogaActividadRepository extends JpaRepository<ProrrogaActividad, Integer> {

    List<ProrrogaActividad> findByActividad_Id(Integer idActividad);

    Optional<ProrrogaActividad> findByActividad_IdAndEstudiante_Id(Integer idActividad, Integer idEstudiante);

    List<ProrrogaActividad> findByEstudiante_IdAndActividad_IdIn(Integer idEstudiante, Collection<Integer> idsActividad);
}
