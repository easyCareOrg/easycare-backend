package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class CareShiftFieldsTest {

  @Test
  void acceptsOnceAndOpenWeeklyOvernight() {
    assertThatCode(() -> CareShiftFields.validate(once("08:00", "16:00")))
        .doesNotThrowAnyException();
    Map<String, Object> weekly = base("WEEKLY");
    weekly.put("start_date", "2026-11-01");
    weekly.put("end_date", null);
    weekly.put("week_days", "7,1");
    weekly.put("start_time", "22:00");
    weekly.put("end_time", "06:00");
    assertThatCode(() -> CareShiftFields.validate(weekly)).doesNotThrowAnyException();
  }

  @Test
  void rejectsInvalidDurationTypeCsvAndNotes() {
    assertThatThrownBy(() -> CareShiftFields.validate(once("10:00", "10:00")))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);

    Map<String, Object> badType = once("08:00", "09:00");
    badType.put("assignment_type", "DAILY");
    assertThatThrownBy(() -> CareShiftFields.validate(badType))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> badCsv = base("WEEKLY");
    badCsv.put("start_date", "2026-11-01");
    badCsv.put("week_days", "1,1");
    badCsv.put("start_time", "08:00");
    badCsv.put("end_time", "09:00");
    assertThatThrownBy(() -> CareShiftFields.validate(badCsv))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> longNotes = once("08:00", "09:00");
    longNotes.put("notes", "x".repeat(2001));
    assertThatThrownBy(() -> CareShiftFields.validate(longNotes))
        .isInstanceOf(ResponseStatusException.class);
  }

  private static Map<String, Object> once(String start, String end) {
    Map<String, Object> record = base("ONCE");
    record.put("start_date", "2026-11-20");
    record.put("end_date", null);
    record.put("week_days", null);
    record.put("start_time", start);
    record.put("end_time", end);
    return record;
  }

  private static Map<String, Object> base(String type) {
    Map<String, Object> record = new HashMap<>();
    record.put("assignment_type", type);
    record.put("notes", null);
    return record;
  }
}
