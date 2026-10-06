package com.oreodoble.kedeia_backend.controller;

import com.oreodoble.kedeia_backend.dto.log.CreateLogEntryRequest;
import com.oreodoble.kedeia_backend.dto.log.LogEntryResponse;
import com.oreodoble.kedeia_backend.mapper.LogEntryMapper;
import com.oreodoble.kedeia_backend.model.LogEntry;
import com.oreodoble.kedeia_backend.payload.ApiResponse;
import com.oreodoble.kedeia_backend.repository.ElderlyRepository;
import com.oreodoble.kedeia_backend.repository.LogEntryRepository;
import com.oreodoble.kedeia_backend.repository.UserRepository;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/logs")
@RequiredArgsConstructor
public class LogEntryController {

  private final LogEntryRepository repository;
  private final ElderlyRepository elderlyRepository;
  private final UserRepository userRepository;
  private final LogEntryMapper mapper;

  @GetMapping
  public ApiResponse<List<LogEntryResponse>> getAllLogs() {
    return ApiResponse.ok(mapper.toResponseList(repository.findAll()));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ApiResponse<LogEntryResponse> createLog(
      @Valid @RequestBody CreateLogEntryRequest request) {
    if (!elderlyRepository.existsById(request.elderlyId())) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Elderly no encontrado");
    }
    if (!userRepository.existsById(request.caregiverId())) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Caregiver no encontrado");
    }

    LogEntry entity = mapper.toEntity(request);
    entity.setElderly(elderlyRepository.getReferenceById(request.elderlyId()));
    entity.setCaregiver(userRepository.getReferenceById(request.caregiverId()));

    return ApiResponse.created(mapper.toResponse(repository.save(entity)));
  }
}
