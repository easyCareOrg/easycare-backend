package com.oreodoble.easycare_backend.repository;

import com.oreodoble.easycare_backend.model.LogbookAttachment;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LogbookAttachmentRepository extends JpaRepository<LogbookAttachment, UUID> {}
