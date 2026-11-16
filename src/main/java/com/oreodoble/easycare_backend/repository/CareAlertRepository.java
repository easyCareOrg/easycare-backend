package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.CareAlert;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareAlertRepository extends JpaRepository<CareAlert, UUID> {

  Optional<CareAlert> findByDedupeKey(String dedupeKey);

  boolean existsByDedupeKey(String dedupeKey);
}
