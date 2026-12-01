package co.biolearn.repository;

import co.biolearn.model.CambioPlazoActividad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CambioPlazoActividadRepository extends JpaRepository<CambioPlazoActividad, Integer> {

    List<CambioPlazoActividad> findByActividad_IdOrderByCambiadoEnDesc(Integer idActividad);
}
