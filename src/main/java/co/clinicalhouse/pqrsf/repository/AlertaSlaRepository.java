package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.AlertaSla;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface AlertaSlaRepository extends JpaRepository<AlertaSla, Long> {
    List<AlertaSla> findByPqrsfIdIn(Collection<Long> pqrsfIds);
}
