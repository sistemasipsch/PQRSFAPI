package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.TrazaPqrsf;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TrazaPqrsfRepository extends JpaRepository<TrazaPqrsf, Long> {
}
