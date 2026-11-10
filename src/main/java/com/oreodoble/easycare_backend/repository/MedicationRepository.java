package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.Medication;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicationRepository extends JpaRepository<Medication, UUID> {

  List<Medication> findAllByElderlyIdOrderByNameAsc(UUID elderlyId);
}
