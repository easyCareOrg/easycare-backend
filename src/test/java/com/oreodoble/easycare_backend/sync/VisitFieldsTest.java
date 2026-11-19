package com.oreodoble.easycare_backend.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oreodoble.easycare_backend.model.enums.VisitModality;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class VisitFieldsTest {

  @Test
  void acceptsExternalAndHomeVisits() {
    assertThatCode(() -> VisitFields.validate(external())).doesNotThrowAnyException();

    Map<String, Object> home = external();
    home.put("modality", "HOME");
    home.put("location", null);
    home.put("professional", null);
    home.put("notes", null);
    assertThatCode(() -> VisitFields.validate(home)).doesNotThrowAnyException();
  }

  @Test
  void externalRequiresLocation() {
    Map<String, Object> record = external();
    record.put("location", "   ");
    assertThatThrownBy(() -> VisitFields.validate(record))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("location");
  }

  @Test
  void rejectsMissingTitleBadModalityAndInvertedTimes() {
    Map<String, Object> noTitle = external();
    noTitle.put("title", "");
    assertThatThrownBy(() -> VisitFields.validate(noTitle))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> badModality = external();
    badModality.put("modality", "ONLINE");
    assertThatThrownBy(() -> VisitFields.validate(badModality))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> inverted = external();
    inverted.put("start_time", "11:30");
    inverted.put("end_time", "10:00");
    assertThatThrownBy(() -> VisitFields.validate(inverted))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> equal = external();
    equal.put("end_time", "10:00");
    assertThatThrownBy(() -> VisitFields.validate(equal))
        .isInstanceOf(ResponseStatusException.class);

    Map<String, Object> noAttendee = external();
    noAttendee.put("attendee_id", null);
    assertThatThrownBy(() -> VisitFields.validate(noAttendee))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void homeLocationIsAlwaysTheFixedAddress() {
    assertThat(VisitFields.resolveLocation(VisitModality.HOME, "Calle Mayor 1"))
        .isEqualTo(VisitFields.HOME_LOCATION);
    assertThat(VisitFields.resolveLocation(VisitModality.EXTERNAL, "  Hospital  "))
        .isEqualTo("Hospital");
  }

  private static Map<String, Object> external() {
    Map<String, Object> record = new HashMap<>();
    record.put("id", UUID.randomUUID().toString());
    record.put("elderly_id", UUID.randomUUID().toString());
    record.put("title", "Revisión Cardiología");
    record.put("professional", "Dra. Laura Vega · Cardiología");
    record.put("modality", "EXTERNAL");
    record.put("visit_date", "2026-12-15");
    record.put("start_time", "10:00");
    record.put("end_time", "11:30");
    record.put("location", "Hospital Clínico, Planta 2");
    record.put("attendee_id", UUID.randomUUID().toString());
    record.put("notes", "Llevar registro de tensiones");
    return record;
  }
}
