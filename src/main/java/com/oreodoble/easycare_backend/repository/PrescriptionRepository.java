package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.Prescription;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrescriptionRepository extends JpaRepository<Prescription, UUID> {

  List<Prescription> findAllByElderlyIdOrderByIntakeTimeAsc(UUID elderlyId);
}
