package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.PrescriptionScan;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrescriptionScanRepository extends JpaRepository<PrescriptionScan, UUID> {}
