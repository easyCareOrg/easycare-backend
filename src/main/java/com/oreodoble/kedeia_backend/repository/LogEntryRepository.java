package com.oreodoble.kedeia_backend.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

import com.oreodoble.kedeia_backend.model.LogEntry;

public interface LogEntryRepository extends JpaRepository<LogEntry, UUID> {}
