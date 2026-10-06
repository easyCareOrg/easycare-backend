package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.Incident;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {}
