package com.suaoficina.workshop;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WorkshopSettingsRepository extends JpaRepository<WorkshopSettings, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select w from WorkshopSettings w where w.id = 1")
    java.util.Optional<WorkshopSettings> lockSingleton();
}
