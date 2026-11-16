package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.Incident;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {

  @Query(
      """
      SELECT i FROM Incident i
      JOIN FETCH i.elderly
      JOIN FETCH i.caregiver
      WHERE i.id = :id
      """)
  Optional<Incident> findDetailedById(@Param("id") UUID id);
}
