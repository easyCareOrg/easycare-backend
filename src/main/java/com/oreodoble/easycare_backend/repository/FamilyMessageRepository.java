package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.FamilyMessage;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FamilyMessageRepository extends JpaRepository<FamilyMessage, UUID> {}
