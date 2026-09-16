package com.oreodoble.care_backend.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.oreodoble.care_backend.model.LogEntry;
import com.oreodoble.care_backend.repository.LogEntryRepository;

@RestController
@RequestMapping("/api/logs")
public class LogEntryController {

    private final LogEntryRepository repository;

    public LogEntryController(LogEntryRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<LogEntry> getAllLogs() {
        return repository.findAll();
    }

    @PostMapping
    public LogEntry createLog(@RequestBody LogEntry newLog) {
        return repository.save(newLog);
    }
}