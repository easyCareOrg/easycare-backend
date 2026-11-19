package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class CareVisitFieldsTest {

  @Test
  void acceptsHomeVisitWithHabitualAddress() {
    Map<String, Object> record = base();
    record.put("modality", "HOME");
    record.put("location", "Domicilio habitual");
    assertThatCode(() -> CareVisitFields.validate(record)).doesNotThrowAnyException();
  }

  @Test
  void rejectsHomeVisitWithOtherLocationAndBadTimeOrder() {
    Map<String, Object> record = base();
    record.put("modality", "HOME");
    record.put("location", "Otra direccion");
    assertThatThrownBy(() -> CareVisitFields.validate(record))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> badTimes = base();
    badTimes.put("start_time", "11:00");
    badTimes.put("end_time", "10:00");
    assertThatThrownBy(() -> CareVisitFields.validate(badTimes))
        .isInstanceOf(ResponseStatusException.class);
  }

  private static Map<String, Object> base() {
    Map<String, Object> record = new HashMap<>();
    record.put("visit_date", "2026-11-25");
    record.put("start_time", "09:00");
    record.put("end_time", "10:00");
    record.put("title", "Revision");
    record.put("modality", "EXTERNAL");
    record.put("location", "Hospital");
    record.put("companion_type", "FAMILY");
    return record;
  }
}
