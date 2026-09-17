package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.LogEntry;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LogEntryRepository extends JpaRepository<LogEntry, UUID> {}
