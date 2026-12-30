package co.clinicalhouse.pqrsf.repository;

import co.clinicalhouse.pqrsf.model.SerieConsecutivo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface SerieConsecutivoRepository extends JpaRepository<SerieConsecutivo, String> {

    /** Quien la reserva es el único que puede numerar hasta que su radicación termine de guardarse. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SerieConsecutivo s where s.base = ?1")
    Optional<SerieConsecutivo> reservar(String base);

    /** Numeraciones agregadas a un módulo (sin la original). */
    List<SerieConsecutivo> findByModulo(String modulo);
}
