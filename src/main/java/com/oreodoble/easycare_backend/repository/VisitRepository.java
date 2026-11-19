package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.Visit;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitRepository extends JpaRepository<Visit, UUID> {}
