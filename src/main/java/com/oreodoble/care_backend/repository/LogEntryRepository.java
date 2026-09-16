package com.oreodoble.care_backend.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.oreodoble.care_backend.model.LogEntry;

public interface LogEntryRepository extends JpaRepository<LogEntry, UUID> {
}