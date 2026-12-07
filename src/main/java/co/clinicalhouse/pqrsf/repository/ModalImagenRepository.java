package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.ModalImagen;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ModalImagenRepository extends JpaRepository<ModalImagen, Long> {
}
