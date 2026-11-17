package com.oreodoble.easycare_backend.service.extraction;

import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.VitalSign;
import java.time.LocalDate;
import java.util.List;

public record HandoverCareContext(
    LocalDate day,
    List<DailyTask> tasks,
    List<Prescription> prescriptions,
    List<MedicationLog> medicationLogs,
    List<Incident> incidents,
    List<VitalSign> vitalSigns) {}
