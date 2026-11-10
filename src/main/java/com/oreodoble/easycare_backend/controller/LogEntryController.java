package com.oreodoble.easycare_backend.controller;

import com.oreodoble.easycare_backend.dto.log.CreateLogEntryRequest;
import com.oreodoble.easycare_backend.dto.log.LogEntryResponse;
import com.oreodoble.easycare_backend.mapper.LogEntryMapper;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.LogEntry;
import com.oreodoble.easycare_backend.payload.ApiResponse;
import com.oreodoble.easycare_backend.repository.LogEntryRepository;
import com.oreodoble.easycare_backend.repository.UserRepository;
import com.oreodoble.easycare_backend.security.UserPrincipal;
import com.oreodoble.easycare_backend.service.ElderlyAccessService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/elderlies/{elderlyId}/logs")
@RequiredArgsConstructor
public class LogEntryController {

  private final LogEntryRepository repository;
  private final UserRepository userRepository;
  private final ElderlyAccessService elderlyAccess;
  private final LogEntryMapper mapper;

  @GetMapping
  public ApiResponse<List<LogEntryResponse>> getLogs(
      @PathVariable UUID elderlyId, @AuthenticationPrincipal UserPrincipal principal) {
    elderlyAccess.findAccessibleBy(elderlyId, principal.getId());
    return ApiResponse.ok(
        mapper.toResponseList(repository.findAllByElderlyIdOrderByRecordedAtDesc(elderlyId)));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ApiResponse<LogEntryResponse> createLog(
      @PathVariable UUID elderlyId,
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreateLogEntryRequest request) {
    Elderly elderly = elderlyAccess.findAccessibleBy(elderlyId, principal.getId());

    // El autor sale del token, no del cuerpo, para que nadie registre en nombre de otro
    LogEntry entity = mapper.toEntity(request);
    entity.setElderly(elderly);
    entity.setCaregiver(userRepository.getReferenceById(principal.getId()));

    return ApiResponse.created(mapper.toResponse(repository.save(entity)));
  }
}
