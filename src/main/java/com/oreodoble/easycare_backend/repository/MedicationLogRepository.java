package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.MedicationLog;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicationLogRepository extends JpaRepository<MedicationLog, UUID> {}
