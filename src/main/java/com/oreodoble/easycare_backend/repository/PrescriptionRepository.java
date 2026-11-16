package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.Prescription;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PrescriptionRepository extends JpaRepository<Prescription, UUID> {

  List<Prescription> findAllByElderlyIdOrderByIntakeTimeAsc(UUID elderlyId);

  @Query(
      """
      SELECT p FROM Prescription p
      JOIN FETCH p.medication m
      JOIN FETCH p.elderly e
      WHERE p.deletedAt IS NULL
        AND (p.endDate IS NULL OR p.endDate >= CURRENT_DATE)
      """)
  List<Prescription> findActiveWithMedication();
}
