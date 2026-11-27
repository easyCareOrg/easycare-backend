package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.CareAlert;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareAlertRepository extends JpaRepository<CareAlert, UUID> {

  boolean existsByDedupeKey(String dedupeKey);
}
