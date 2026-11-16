package com.oreodoble.easycare_backend.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Ports mobile {@code scheduledTimesOn} using Europe/Madrid wall-clock times, matching caregiver
 * local scheduling for Spanish deployments.
 */
public final class DoseScheduleCalculator {

  public static final ZoneId ZONE = ZoneId.of("Europe/Madrid");

  private DoseScheduleCalculator() {}

  public static List<LocalDateTime> scheduledTimesOn(
      LocalTime intakeTime,
      int frequencyHours,
      LocalDate startDate,
      LocalDate endDate,
      LocalDate date) {
    if (intakeTime == null || frequencyHours <= 0 || startDate == null || date == null) {
      return List.of();
    }
    if (date.isBefore(startDate) || (endDate != null && date.isAfter(endDate))) {
      return List.of();
    }

    int frequencyMinutes = frequencyHours * 60;
    int anchorMinutes = intakeTime.getHour() * 60 + intakeTime.getMinute();
    long dayStartMinutes = daysBetween(startDate, date) * 24L * 60L;
    long dayEndMinutes = dayStartMinutes + 24L * 60L;

    long firstStep = Math.max(0, ceilDiv(dayStartMinutes - anchorMinutes, frequencyMinutes));
    List<LocalDateTime> times = new ArrayList<>();
    for (long offset = anchorMinutes + firstStep * frequencyMinutes;
        offset < dayEndMinutes;
        offset += frequencyMinutes) {
      times.add(startDate.atStartOfDay().plusMinutes(offset));
    }
    return times;
  }

  private static long daysBetween(LocalDate start, LocalDate target) {
    return target.toEpochDay() - start.toEpochDay();
  }

  private static long ceilDiv(long numerator, long denominator) {
    if (denominator <= 0) {
      return 0;
    }
    if (numerator <= 0) {
      return 0;
    }
    return (numerator + denominator - 1) / denominator;
  }
}
