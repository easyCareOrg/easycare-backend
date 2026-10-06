package com.oreodoble.kedeia_backend.repository;

import com.oreodoble.kedeia_backend.model.DailyTask;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyTaskRepository extends JpaRepository<DailyTask, UUID> {}
