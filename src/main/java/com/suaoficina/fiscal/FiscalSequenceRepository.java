package com.suaoficina.fiscal;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface FiscalSequenceRepository extends JpaRepository<FiscalSequence, FiscalSequence.Key> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from FiscalSequence s where s.type = :type and s.series = :series")
    Optional<FiscalSequence> lock(@Param("type") FiscalDocumentType type, @Param("series") int series);
}
