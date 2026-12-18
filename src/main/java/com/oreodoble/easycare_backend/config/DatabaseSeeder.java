package com.oreodoble.easycare_backend.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oreodoble.easycare_backend.model.CareAlert;
import com.oreodoble.easycare_backend.model.CareInvitation;
import com.oreodoble.easycare_backend.model.CareMembership;
import com.oreodoble.easycare_backend.model.CareShift;
import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.CustomVitalType;
import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.FamilyMessage;
import com.oreodoble.easycare_backend.model.FamilyMessageRead;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.HandoverExtraction;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.LogEntry;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.PantryItem;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.PrescriptionScan;
import com.oreodoble.easycare_backend.model.PrescriptionScanItem;
import com.oreodoble.easycare_backend.model.Routine;
import com.oreodoble.easycare_backend.model.TimeEntry;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.Visit;
import com.oreodoble.easycare_backend.model.VitalSign;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.AudioUrlType;
import com.oreodoble.easycare_backend.model.enums.CareAlertPriority;
import com.oreodoble.easycare_backend.model.enums.CareAlertType;
import com.oreodoble.easycare_backend.model.enums.CareShiftAssignmentType;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionStatus;
import com.oreodoble.easycare_backend.model.enums.HandoverExtractionType;
import com.oreodoble.easycare_backend.model.enums.IncidentSeverity;
import com.oreodoble.easycare_backend.model.enums.IncidentType;
import com.oreodoble.easycare_backend.model.enums.InvitationStatus;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import com.oreodoble.easycare_backend.model.enums.MembershipStatus;
import com.oreodoble.easycare_backend.model.enums.PantryItemStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanItemStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.PrescriptionScanUrlType;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.model.enums.RoutineRecurrence;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import com.oreodoble.easycare_backend.model.enums.TimeEntryStatus;
import com.oreodoble.easycare_backend.model.enums.VisitModality;
import com.oreodoble.easycare_backend.model.enums.VitalSignType;
import com.oreodoble.easycare_backend.service.DoseScheduleCalculator;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(0)
@ConditionalOnProperty(name = "easycare.seed.enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
@Slf4j
public class DatabaseSeeder implements CommandLineRunner {

  private static final int HISTORY_DAYS = 14;
  private static final int VITALS_DAYS = 30;
  private static final int FUTURE_DAYS = 5;
  private static final int HANDOVER_DAYS = 7;
  private static final int INCIDENT_WINDOW_DAYS = 35;

  private static final String DEFAULT_PASSWORD = "password123";
  private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern MULTI_WHITESPACE = Pattern.compile("\\s+");

  private final EntityManager entityManager;
  private final PasswordEncoder passwordEncoder;
  private final ObjectMapper objectMapper;
  private final Environment environment;

  private final Random random = new Random(42);
  private final Map<String, Integer> counters = new LinkedHashMap<>();

  // ---------------------------------------------------------------------------
  // Tipos auxiliares de catálogo
  // ---------------------------------------------------------------------------

  private record UserSeed(String firstName, String lastName, String email, String phone) {}

  private record InviteSeed(String code, List<Role> roles) {}

  private record ElderlySeed(
      String firstName,
      String lastName,
      String elderlyEmail,
      String elderlyPhone,
      LocalDate birthDate,
      String bloodType,
      String allergies,
      String sipNumber,
      String pathologies,
      String doctorName,
      String doctorPhone,
      int coordinator,
      int[] dualRoleCoordinators,
      int[] coCoordinators,
      int[] caregivers,
      int inactiveCaregiver,
      int[] medications,
      int[] routines,
      int openClockInCaregiver,
      List<InviteSeed> invites) {}

  private record MedicationSeed(
      String name,
      String activeIngredient,
      MedicationFormat format,
      String doseAmount,
      String doseUnit,
      int frequencyHours,
      LocalTime intakeTime,
      boolean chronic,
      String instructions) {}

  private record RoutineSeed(
      String title,
      String description,
      RoutineRecurrence recurrence,
      LocalTime time,
      boolean critical) {}

  private record IncidentSeed(
      IncidentType type,
      IncidentSeverity severity,
      boolean requiresMedicalAttention,
      boolean diabeticOnly,
      String description) {}

  private record HandoverSeed(String transcription, String summary, String tags) {}

  private record PantrySeed(String name, String note, String quantity, String unit, String brand) {}

  private record VisitSeed(
      String title,
      String professional,
      VisitModality modality,
      String location,
      LocalTime startTime,
      LocalTime endTime,
      String notes) {}

  private record CustomVitalSeed(
      String name, String unit, float base, float std, int decimals, Float min, Float max) {}

  private record VitalBaseline(
      float systolic, float diastolic, float heartRate, float weight, float glucose) {}

  private record LoggedDoseRef(
      MedicationLog log, Medication med, Prescription presc, LocalDateTime scheduledUtc) {}

  private record SeededPrescription(Medication med, Prescription presc) {}

  private record MessageDraft(User sender, LocalDateTime sentUtc, String body, boolean readByAll) {}

  // ---------------------------------------------------------------------------
  // Catálogos
  // ---------------------------------------------------------------------------

  private static final List<UserSeed> COORDINATORS =
      List.of(
          /* 0 */ new UserSeed("Ana", "García", "ana.coord@easycare.test", "600 000 001"),
          /* 1 */ new UserSeed("Javier", "López", "javier.lopez@easycare.test", "600 000 002"),
          /* 2 */ new UserSeed("Lucía", "Sánchez", "lucia.sanchez@easycare.test", "600 000 003"),
          /* 3 */ new UserSeed("Miguel", "Romero", "miguel.romero@easycare.test", "600 000 004"),
          /* 4 */ new UserSeed("Elena", "Navarro", "elena.navarro@easycare.test", "600 000 005"),
          /* 5 */ new UserSeed("Pablo", "Torres", "pablo.torres@easycare.test", "600 000 006"),
          /* 6 */ new UserSeed("Marta", "Ruiz", "marta.ruiz@easycare.test", "600 000 007"),
          /* 7 */ new UserSeed("Sergio", "Molina", "sergio.molina@easycare.test", "600 000 008"),
          /* 8 */ new UserSeed("Diego", "García", "diego.garcia@easycare.test", "600 000 009"),
          /* 9 */ new UserSeed("Beatriz", "García", "beatriz.garcia@easycare.test", "600 000 010"));

  private static final List<UserSeed> CAREGIVERS =
      List.of(
          /* 0 */ new UserSeed("Carlos", "Martínez", "carlos.care@easycare.test", "600 000 011"),
          /* 1 */ new UserSeed("Laura", "Gómez", "laura.gomez@easycare.test", "600 000 012"),
          /* 2 */ new UserSeed(
              "David", "Hernández", "david.hernandez@easycare.test", "600 000 013"),
          /* 3 */ new UserSeed("Sofía", "Díaz", "sofia.diaz@easycare.test", "600 000 014"),
          /* 4 */ new UserSeed("Andrés", "Moreno", "andres.moreno@easycare.test", "600 000 015"),
          /* 5 */ new UserSeed("Paula", "Jiménez", "paula.jimenez@easycare.test", "600 000 016"),
          /* 6 */ new UserSeed("Raúl", "Álvarez", "raul.alvarez@easycare.test", "600 000 017"),
          /* 7 */ new UserSeed("Cristina", "Muñoz", "cristina.munoz@easycare.test", "600 000 018"),
          /* 8 */ new UserSeed("Iván", "Castro", "ivan.castro@easycare.test", "600 000 019"),
          /* 9 */ new UserSeed("Nerea", "Ortega", "nerea.ortega@easycare.test", "600 000 020"),
          /* 10 */ new UserSeed(
              "Fátima", "El Amrani", "fatima.elamrani@easycare.test", "600 000 021"),
          /* 11 */ new UserSeed("Rosa", "Vargas", "rosa.vargas@easycare.test", "600 000 022"));

  private static final List<MedicationSeed> MEDICATIONS =
      List.of(
          /* 0 */ new MedicationSeed(
              "Paracetamol",
              "Paracetamol 1g",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              8,
              LocalTime.of(8, 0),
              false,
              "Tomar con las comidas si presenta dolor o fiebre"),
          /* 1 */ new MedicationSeed(
              "Omeprazol",
              "Omeprazol 20mg",
              MedicationFormat.PILL,
              "1",
              "cápsula",
              24,
              LocalTime.of(7, 30),
              true,
              "En ayunas, 30 minutos antes del desayuno"),
          /* 2 */ new MedicationSeed(
              "Enalapril",
              "Enalapril maleato 10mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              12,
              LocalTime.of(8, 30),
              true,
              "Controlar la tensión arterial antes de la toma"),
          /* 3 */ new MedicationSeed(
              "Metformina",
              "Metformina 850mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              12,
              LocalTime.of(8, 30),
              true,
              "Con el desayuno y la cena"),
          /* 4 */ new MedicationSeed(
              "Atorvastatina",
              "Atorvastatina 20mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(21, 0),
              true,
              "Tomar por la noche después de cenar"),
          /* 5 */ new MedicationSeed(
              "Sintrom",
              "Acenocumarol 4mg",
              MedicationFormat.PILL,
              "0.5",
              "comprimido",
              24,
              LocalTime.of(19, 0),
              true,
              "Dosis según último control de INR. No tomar con antiinflamatorios"),
          /* 6 */ new MedicationSeed(
              "Lantus",
              "Insulina glargina 100 UI/ml",
              MedicationFormat.INJECTION,
              "18",
              "UI",
              24,
              LocalTime.of(22, 0),
              true,
              "Rotar la zona de punción. Medir glucosa antes de administrar"),
          /* 7 */ new MedicationSeed(
              "Lorazepam",
              "Lorazepam 1mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(22, 30),
              true,
              "Antes de dormir"),
          /* 8 */ new MedicationSeed(
              "Duphalac",
              "Lactulosa 10g/15ml",
              MedicationFormat.LIQUID,
              "15",
              "ml",
              24,
              LocalTime.of(8, 0),
              true,
              "Diluir en agua o zumo con el desayuno"),
          /* 9 */ new MedicationSeed(
              "Xalatan",
              "Latanoprost 0,005%",
              MedicationFormat.DROPS,
              "1",
              "gota",
              24,
              LocalTime.of(21, 30),
              true,
              "Una gota en cada ojo por la noche"),
          /* 10 */ new MedicationSeed(
              "Furosemida",
              "Furosemida 40mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(8, 30),
              true,
              "Por la mañana para evitar levantarse por la noche"),
          /* 11 */ new MedicationSeed(
              "Adiro",
              "Ácido acetilsalicílico 100mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(14, 0),
              true,
              "Tomar después de la comida principal"),
          /* 12 */ new MedicationSeed(
              "Donepezilo",
              "Donepezilo 10mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(21, 0),
              true,
              "Antes de acostarse"),
          /* 13 */ new MedicationSeed(
              "Eutirox",
              "Levotiroxina 75mcg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(7, 0),
              true,
              "En ayunas con un vaso de agua"),
          /* 14 */ new MedicationSeed(
              "Sertralina",
              "Sertralina 50mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(8, 30),
              true,
              "Con el desayuno"),
          /* 15 */ new MedicationSeed(
              "Adolonta",
              "Tramadol 100mg/ml",
              MedicationFormat.DROPS,
              "20",
              "gotas",
              8,
              LocalTime.of(8, 0),
              false,
              "Solo si dolor intenso. Vigilar somnolencia"),
          /* 16 */ new MedicationSeed(
              "Hidroferol",
              "Calcifediol 0,266mg",
              MedicationFormat.LIQUID,
              "1",
              "ampolla",
              168,
              LocalTime.of(8, 30),
              true,
              "Una ampolla a la semana con el desayuno"),
          /* 17 */ new MedicationSeed(
              "Clexane",
              "Enoxaparina 40mg",
              MedicationFormat.INJECTION,
              "1",
              "jeringa",
              24,
              LocalTime.of(20, 0),
              false,
              "Inyección subcutánea en el abdomen"),
          /* 18 */ new MedicationSeed(
              "Bisoprolol",
              "Bisoprolol 5mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(8, 0),
              true,
              "No suspender bruscamente"),
          /* 19 */ new MedicationSeed(
              "Quetiapina",
              "Quetiapina 25mg",
              MedicationFormat.PILL,
              "1",
              "comprimido",
              24,
              LocalTime.of(21, 30),
              true,
              "Por la noche si hay agitación"),
          /* 20 */ new MedicationSeed(
              "Gabapentina",
              "Gabapentina 300mg",
              MedicationFormat.PILL,
              "1",
              "cápsula",
              8,
              LocalTime.of(8, 0),
              true,
              "Puede causar mareo al inicio del tratamiento"),
          /* 21 */ new MedicationSeed(
              "Tamsulosina",
              "Tamsulosina 0,4mg",
              MedicationFormat.PILL,
              "1",
              "cápsula",
              24,
              LocalTime.of(14, 0),
              true,
              "Después de la comida"),
          /* 22 */ new MedicationSeed(
              "Movicol",
              "Macrogol 13,8g",
              MedicationFormat.LIQUID,
              "1",
              "sobre",
              24,
              LocalTime.of(8, 30),
              false,
              "Disolver en 125 ml de agua"),
          /* 23 */ new MedicationSeed(
              "Colircusí Tobramicina",
              "Tobramicina 0,3%",
              MedicationFormat.DROPS,
              "2",
              "gotas",
              6,
              LocalTime.of(8, 0),
              false,
              "Ojo derecho durante 7 días"));

  private static final Set<Integer> DIABETES_MEDICATIONS = Set.of(3, 6);
  private static final Set<Integer> ANTICOAGULANT_MEDICATIONS = Set.of(5, 17);

  private static final List<RoutineSeed> ROUTINES =
      List.of(
          /* 0 */ new RoutineSeed(
              "Aseo personal",
              "Ducha asistida, hidratación de la piel e higiene bucal",
              RoutineRecurrence.DAILY,
              LocalTime.of(8, 15),
              false),
          /* 1 */ new RoutineSeed(
              "Paseo matutino",
              "Paseo de 30 minutos por el parque a ritmo suave",
              RoutineRecurrence.DAILY,
              LocalTime.of(10, 30),
              false),
          /* 2 */ new RoutineSeed(
              "Ejercicios de movilidad",
              "Tabla de ejercicios de brazos y piernas en sedestación",
              RoutineRecurrence.DAILY,
              LocalTime.of(11, 30),
              false),
          /* 3 */ new RoutineSeed(
              "Comida supervisada",
              "Supervisar la ingesta. Dieta blanda y baja en sal",
              RoutineRecurrence.DAILY,
              LocalTime.of(14, 0),
              true),
          /* 4 */ new RoutineSeed(
              "Siesta y cambio postural",
              "Acostar y cambiar de postura para prevenir úlceras",
              RoutineRecurrence.DAILY,
              LocalTime.of(15, 30),
              true),
          /* 5 */ new RoutineSeed(
              "Control de hidratación",
              "Ofrecer al menos 1,5 L de agua repartidos durante el día",
              RoutineRecurrence.DAILY,
              LocalTime.of(16, 30),
              true),
          /* 6 */ new RoutineSeed(
              "Paseo de la tarde",
              "Paseo tranquilo por el parque y ejercicios de memoria al volver",
              RoutineRecurrence.DAILY,
              LocalTime.of(17, 30),
              false),
          /* 7 */ new RoutineSeed(
              "Videollamada con la familia",
              "Ayudar a conectar la tablet para hablar con hijos y nietos",
              RoutineRecurrence.DAILY,
              LocalTime.of(19, 0),
              false),
          /* 8 */ new RoutineSeed(
              "Cena ligera",
              "Cena temprana: crema de verduras y pescado al vapor",
              RoutineRecurrence.DAILY,
              LocalTime.of(20, 30),
              false),
          /* 9 */ new RoutineSeed(
              "Baño completo y cuidado de pies",
              "Baño completo, corte de uñas e hidratación profunda de pies",
              RoutineRecurrence.WEEKLY,
              LocalTime.of(10, 0),
              false),
          /* 10 */ new RoutineSeed(
              "Fisioterapia a domicilio",
              "Sesión con el fisioterapeuta. Preparar espacio y ropa cómoda",
              RoutineRecurrence.WEEKLY,
              LocalTime.of(12, 0),
              false),
          /* 11 */ new RoutineSeed(
              "Preparar pastillero semanal",
              "Rellenar el pastillero y revisar existencias de medicación",
              RoutineRecurrence.WEEKLY,
              LocalTime.of(19, 30),
              true),
          /* 12 */ new RoutineSeed(
              "Centro de día",
              "Traslado y recogida del centro de día",
              RoutineRecurrence.CUSTOM,
              LocalTime.of(9, 30),
              false),
          /* 13 */ new RoutineSeed(
              "Taller de musicoterapia",
              "Acompañar al taller de música del centro cívico",
              RoutineRecurrence.CUSTOM,
              LocalTime.of(17, 30),
              false),
          /* 14 */ new RoutineSeed(
              "Control de glucemia capilar",
              "Medir glucosa en ayunas antes del desayuno y anotar el valor",
              RoutineRecurrence.DAILY,
              LocalTime.of(7, 45),
              true),
          /* 15 */ new RoutineSeed(
              "Revisión mensual de botiquín y recetas",
              "Comprobar caducidades, stock de fármacos y vigencia de recetas electrónicas",
              RoutineRecurrence.MONTHLY,
              LocalTime.of(18, 0),
              false));

  private static final List<ElderlySeed> ELDERLY =
      List.of(
          new ElderlySeed(
              "Don Manuel",
              "García",
              "manuel.elderly@easycare.test",
              "600 000 101",
              LocalDate.of(1945, 5, 20),
              "O+",
              "Penicilina",
              "10458327",
              "Hipertensión arterial, Dislipemia, Cardiopatía isquémica",
              "Dr. Vicente Ferrer Llopis",
              "900 000 001",
              0,
              new int[] {8},
              new int[] {9},
              new int[] {0, 1},
              6,
              new int[] {1, 2, 11, 4, 0},
              new int[] {0, 1, 3, 6, 8, 9, 15},
              0,
              List.of(
                  new InviteSeed("MAN26C", List.of(Role.CAREGIVER)),
                  new InviteSeed("MAN26F", List.of(Role.FAMILY_COORDINATOR)))),
          new ElderlySeed(
              "Carmen",
              "García",
              "carmen.elderly@easycare.test",
              "600 000 102",
              LocalDate.of(1947, 11, 2),
              "A+",
              "Níquel, frutos secos",
              "11873462",
              "Hipotiroidismo, Glaucoma, Osteoporosis",
              "Dra. Amparo Soler Martí",
              "900 000 002",
              0,
              new int[] {8},
              new int[] {9},
              new int[] {3, 0},
              -1,
              new int[] {13, 1, 9, 16},
              new int[] {0, 2, 5, 7, 13, 15},
              3,
              List.of(new InviteSeed("CAR26C", List.of(Role.CAREGIVER)))),
          new ElderlySeed(
              "Josefa",
              "López",
              "josefa.elderly@easycare.test",
              "600 000 103",
              LocalDate.of(1938, 3, 14),
              "B+",
              "Ácido acetilsalicílico",
              "9346215",
              "Enfermedad de Alzheimer, Insomnio",
              "Dr. Joaquín Benlloch Pastor",
              "900 000 003",
              1,
              new int[] {1},
              new int[] {},
              new int[] {2, 1, 11},
              4,
              new int[] {8, 12, 19, 7},
              new int[] {0, 3, 4, 6, 7, 12, 11},
              2,
              List.of(new InviteSeed("JOS26C", List.of(Role.CAREGIVER)))),
          new ElderlySeed(
              "Antonio",
              "Sánchez",
              "antonio.elderly@easycare.test",
              "600 000 104",
              LocalDate.of(1941, 8, 30),
              "A-",
              "Sulfamidas",
              "12604938",
              "Diabetes tipo 2, Hipertensión arterial, Dislipemia",
              "Dra. Inmaculada Roig Sanchis",
              "900 000 004",
              2,
              new int[] {2},
              new int[] {},
              new int[] {4, 2},
              -1,
              new int[] {3, 2, 4, 6},
              new int[] {14, 0, 1, 3, 10, 8, 15},
              4,
              List.of(new InviteSeed("ANT26D", List.of(Role.CAREGIVER, Role.FAMILY_COORDINATOR)))),
          new ElderlySeed(
              "Dolores",
              "Romero",
              "dolores.elderly@easycare.test",
              "600 000 105",
              LocalDate.of(1936, 12, 5),
              "O-",
              "Látex, marisco",
              "8720519",
              "Fibrilación auricular, Insuficiencia cardíaca",
              "Dr. Salvador Climent Vidal",
              "900 000 005",
              3,
              new int[] {},
              new int[] {},
              new int[] {5, 3},
              7,
              new int[] {1, 18, 10, 5},
              new int[] {0, 4, 5, 9, 11},
              5,
              List.of(new InviteSeed("DOL26C", List.of(Role.CAREGIVER)))),
          new ElderlySeed(
              "Francisco",
              "Navarro",
              "francisco.elderly@easycare.test",
              "600 000 106",
              LocalDate.of(1943, 2, 18),
              "AB+",
              "Ninguna conocida",
              "10937284",
              "Hiperplasia benigna de próstata, Neuropatía periférica",
              "Dra. Rosario Peris Gil",
              "900 000 006",
              4,
              new int[] {4},
              new int[] {},
              new int[] {6, 4},
              -1,
              new int[] {20, 22, 21, 15},
              new int[] {1, 2, 10, 6, 7},
              6,
              List.of()),
          new ElderlySeed(
              "Pilar",
              "Torres",
              "pilar.elderly@easycare.test",
              "600 000 107",
              LocalDate.of(1939, 7, 9),
              "A+",
              "Ibuprofeno",
              "9152736",
              "Enfermedad de Alzheimer, Depresión",
              "Dr. Vicente Ferrer Llopis",
              "900 000 001",
              5,
              new int[] {},
              new int[] {},
              new int[] {7, 5, 8},
              -1,
              new int[] {1, 8, 14, 12},
              new int[] {0, 6, 12, 13, 3},
              7,
              List.of()),
          new ElderlySeed(
              "José",
              "Ruiz",
              "jose.elderly@easycare.test",
              "600 000 108",
              LocalDate.of(1944, 10, 25),
              "O+",
              "Ninguna conocida",
              "11208574",
              "Hipertensión arterial, Diabetes tipo 2, Insuficiencia cardíaca",
              "Dra. Elena Mompó Ribera",
              "900 000 007",
              6,
              new int[] {6},
              new int[] {},
              new int[] {9, 6},
              2,
              new int[] {2, 3, 10, 11, 4},
              new int[] {14, 1, 3, 5, 8},
              9,
              List.of()),
          new ElderlySeed(
              "Teresa",
              "Molina",
              "teresa.elderly@easycare.test",
              "600 000 109",
              LocalDate.of(1933, 4, 1),
              "B-",
              "Penicilina, yodo",
              "7814603",
              "Artrosis de rodilla, Trombosis venosa profunda",
              "Dr. Ricardo Tormo Esteve",
              "900 000 008",
              7,
              new int[] {},
              new int[] {},
              new int[] {10, 7},
              -1,
              new int[] {1, 0, 17, 23},
              new int[] {0, 4, 5, 9, 11},
              10,
              List.of()),
          new ElderlySeed(
              "Ramón",
              "López",
              "ramon.elderly@easycare.test",
              "600 000 110",
              LocalDate.of(1940, 9, 12),
              "A+",
              "Polen gramíneas",
              "10573291",
              "Fibrilación auricular, Hiperplasia benigna de próstata",
              "Dr. Joaquín Benlloch Pastor",
              "900 000 003",
              1,
              new int[] {},
              new int[] {},
              new int[] {8, 11},
              -1,
              new int[] {18, 10, 21, 5},
              new int[] {1, 2, 7, 10, 15},
              8,
              List.of()),
          new ElderlySeed(
              "Concepción",
              "Sánchez",
              "concepcion.elderly@easycare.test",
              "600 000 111",
              LocalDate.of(1935, 6, 21),
              "O+",
              "Codeína",
              "8467120",
              "Hipotiroidismo, Glaucoma, Ansiedad",
              "Dra. Amparo Soler Martí",
              "900 000 002",
              2,
              new int[] {},
              new int[] {},
              new int[] {9, 10},
              0,
              new int[] {13, 8, 9, 7},
              new int[] {0, 3, 6, 9},
              -1,
              List.of()),
          new ElderlySeed(
              "Luis",
              "Romero",
              "luis.elderly@easycare.test",
              "600 000 112",
              LocalDate.of(1946, 1, 30),
              "A-",
              "Ninguna conocida",
              "12391846",
              "Diabetes tipo 2, Hipertensión arterial",
              "Dr. Salvador Climent Vidal",
              "900 000 005",
              3,
              new int[] {3},
              new int[] {},
              new int[] {10, 11},
              -1,
              new int[] {3, 2, 14, 4},
              new int[] {14, 1, 2, 7, 8},
              -1,
              List.of()),
          new ElderlySeed(
              "Mercedes",
              "Navarro",
              "mercedes.elderly@easycare.test",
              "600 000 113",
              LocalDate.of(1942, 5, 17),
              "B+",
              "Metamizol",
              "9685043",
              "Demencia mixta, Osteoporosis",
              "Dra. Rosario Peris Gil",
              "900 000 006",
              4,
              new int[] {},
              new int[] {},
              new int[] {11, 1},
              -1,
              new int[] {1, 16, 12, 19},
              new int[] {0, 4, 6, 12},
              11,
              List.of()),
          new ElderlySeed(
              "Ángel",
              "Torres",
              "angel.elderly@easycare.test",
              "600 000 114",
              LocalDate.of(1937, 12, 24),
              "O-",
              "Polen de olivo",
              "8934125",
              "Diabetes tipo 2, Trombosis venosa profunda, Dislipemia",
              "Dr. Vicente Ferrer Llopis",
              "900 000 001",
              5,
              new int[] {5},
              new int[] {},
              new int[] {0, 8},
              5,
              new int[] {3, 17, 4, 6},
              new int[] {14, 0, 3, 10, 11},
              -1,
              List.of()),
          new ElderlySeed(
              "Isabel",
              "Ruiz",
              "isabel.elderly@easycare.test",
              "600 000 115",
              LocalDate.of(1948, 8, 8),
              "AB-",
              "Lactosa",
              "11746059",
              "Depresión, Hipotiroidismo, Fibromialgia",
              "Dra. Elena Mompó Ribera",
              "900 000 007",
              6,
              new int[] {},
              new int[] {},
              new int[] {2, 9},
              -1,
              new int[] {13, 14, 20, 0},
              new int[] {1, 2, 5, 7, 13, 15},
              -1,
              List.of()));

  private static final List<IncidentSeed> INCIDENTS =
      List.of(
          new IncidentSeed(
              IncidentType.FALL,
              IncidentSeverity.HIGH,
              true,
              false,
              "Caída en el baño al salir de la ducha. Hematoma leve en cadera izquierda; valorado"
                  + " en urgencias sin fractura."),
          new IncidentSeed(
              IncidentType.FALL,
              IncidentSeverity.MEDIUM,
              false,
              false,
              "Resbalón en el pasillo de madrugada al ir al baño. Sin lesiones aparentes, se"
                  + " revisa la movilidad."),
          new IncidentSeed(
              IncidentType.FALL,
              IncidentSeverity.LOW,
              false,
              false,
              "Se sienta de golpe en el sofá al intentar levantarse rápido. Sin golpe ni dolor"
                  + " posterior."),
          new IncidentSeed(
              IncidentType.BEHAVIORAL_CHANGE,
              IncidentSeverity.MEDIUM,
              false,
              false,
              "Episodio de desorientación al atardecer. Se tranquiliza tras 30 minutos escuchando"
                  + " música clásica."),
          new IncidentSeed(
              IncidentType.BEHAVIORAL_CHANGE,
              IncidentSeverity.LOW,
              false,
              false,
              "Más irritable de lo habitual tras mala noche. Rechaza parte del segundo plato."),
          new IncidentSeed(
              IncidentType.BEHAVIORAL_CHANGE,
              IncidentSeverity.HIGH,
              true,
              false,
              "Agitación nocturna intensa a las 3:00 con intento de salir del domicilio. Se"
                  + " consulta con médico de guardia."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.CRITICAL,
              true,
              false,
              "Dolor torácico opresivo breve y sudoración. Valoración rápida por emergencias,"
                  + " estable tras reposo."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.HIGH,
              true,
              false,
              "Fiebre de 38,4 °C y tos productiva. Se contacta con el centro de salud."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.MEDIUM,
              false,
              true,
              "Hipoglucemia leve (64 mg/dL) antes de la comida. Se administra zumo y remonta a 108"
                  + " mg/dL en 15 minutos."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.MEDIUM,
              true,
              false,
              "Tensión arterial elevada (168/96 mmHg) mantenida durante la mañana. Se consulta con"
                  + " enfermería."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.LOW,
              false,
              false,
              "Pequeña rozadura en el antebrazo con el andador. Se limpia y se protege con gasa."),
          new IncidentSeed(
              IncidentType.OTHER,
              IncidentSeverity.LOW,
              false,
              false,
              "Ligero cansancio al volver del paseo de la tarde. Se recupera bien tras"
                  + " hidratarse."),
          new IncidentSeed(
              IncidentType.OTHER,
              IncidentSeverity.MEDIUM,
              false,
              false,
              "Corte breve de luz en el edificio; se comprueba la cama articulada sin"
                  + " incidencias."));

  private static final String[][] LOG_ENTRIES = {
    {
      "Alimentación",
      "Desayuno completo: café con leche semidesnatada y tostada con aceite de oliva.",
      "Ha comido todo el primer plato y gran parte del segundo con buen apetito.",
      "Ha bebido agua con regularidad durante toda la mañana (más de 750 ml).",
      "Merienda de fruta pelada y yogur natural sin incidencias.",
      "Cena ligera de crema de calabacín y merluza al vapor, muy buena tolerancia."
    },
    {
      "Sueño",
      "Ha dormido del tirón unas 8 horas y se ha levantado descansado.",
      "Se ha despertado una vez de madrugada para ir al baño y volvió a dormirse rápido.",
      "Siesta tranquila de 45 minutos tras la comida.",
      "Noche algo ligera, conviene evitar café después de comer."
    },
    {
      "Estado de ánimo",
      "Muy animado y conversador, ha recordado anécdotas de su juventud.",
      "Tranquilo, sonriente y muy colaborador durante todo el turno.",
      "Contento tras hablar por videollamada con la familia.",
      "Algo cansado a media tarde, mejoró tras merendar y descansar."
    },
    {
      "Higiene",
      "Ducha asistida sin incidencias; piel bien hidratada.",
      "Se ha cambiado la ropa de cama y revisado zonas de apoyo sin rojeces.",
      "Higiene bucal y peinado realizados con buena colaboración.",
      "Cuidado de pies e hidratación con crema tras el baño."
    },
    {
      "Deposiciones",
      "Deposición normal por la mañana sin molestias.",
      "Diuresis conservada y clara durante todo el turno.",
      "Control intestinal correcto tras aumentar hidratación."
    },
    {
      "Actividad",
      "Paseo de 25 minutos por el parque con buena estabilidad.",
      "Ejercicios de movilidad articular de brazos y piernas completados.",
      "Ha disfrutado haciendo una sopa de letras y leyendo el periódico.",
      "Sesión de estimulación cognitiva mirando el álbum familiar."
    },
    {
      "Visitas",
      "Visita familiar por la tarde; muy contento y participativo.",
      "Llamada larga con su hija para repasar la cita médica de la semana.",
      "Visita rápida de enfermería domiciliaria para seguimiento rutinario."
    }
  };

  private static final List<HandoverSeed> HANDOVERS =
      List.of(
          new HandoverSeed(
              "Turno tranquilo y muy positivo. Ha desayunado y comido muy bien, y dimos un paseo de"
                  + " 25 minutos por el parque. Toda la medicación de la mañana administrada a su"
                  + " hora. Comentó una molestia leve en la rodilla al subir el escalón, sin"
                  + " inflamación.",
              "Turno estable con buena ingesta y paseo de 25 min. Medicación matutina completada;"
                  + " molestia leve puntual en rodilla sin signos inflamatorios.",
              "[\"alimentacion\",\"paseo\",\"medicacion\",\"rodilla\"]"),
          new HandoverSeed(
              "Por la tarde estuvo algo más cansado después de la comida y prefirió echar una"
                  + " siesta larga. Luego se animó con música y merendó yogur con fruta. Conviene"
                  + " insistir con la hidratación mañana por la mañana.",
              "Ligero cansancio vespertino con siesta reparadora y buena merienda. Reforzar pauta"
                  + " de hidratación en el turno siguiente.",
              "[\"descanso\",\"musica\",\"hidratacion\"]"),
          new HandoverSeed(
              "Hoy han venido los familiares de visita y ha estado de muy buen humor. Le tomé la"
                  + " tensión antes de comer y estaba en 128 sobre 78, pulso regular. Dejo"
                  + " preparada la ropa cómoda para mañana.",
              "Excelente estado de ánimo tras visita familiar. Tensión arterial controlada (128/78"
                  + " mmHg) y rutina vespertina cerrada sin incidencias.",
              "[\"visita\",\"tension\",\"animo\"]"),
          new HandoverSeed(
              "La medicación de la mañana fue perfecta, aunque por la noche puso algo de reparo con"
                  + " la pastilla porque tenía pesadez de estómago. Al final la tomó con agua tibia"
                  + " tras cenar crema suave. Vigilar digestión.",
              "Medicación completada; leve pesadez gástrica nocturna resuelta con cena blanda."
                  + " Mantener vigilancia digestiva.",
              "[\"medicacion\",\"digestion\",\"cena\"]"),
          new HandoverSeed(
              "Noche bien descansada y aseo matutino completo sin problemas. Hicimos los ejercicios"
                  + " de movilidad y respondió muy bien. Aviso de que quedan pocos pañales y leche"
                  + " sin lactosa en la despensa, ya lo apunté en la lista.",
              "Buen descanso nocturno, aseo y ejercicios de movilidad completados. Stock bajo de"
                  + " pañales y leche sin lactosa registrado en despensa.",
              "[\"sueno\",\"movilidad\",\"despensa\"]"),
          new HandoverSeed(
              "Sesión de fisioterapia muy provechosa, colaboró en todos los ejercicios de"
                  + " equilibrio. Después notó algo de fatiga muscular leve en el hombro, aplicamos"
                  + " calor local 10 minutos y se encontró mucho mejor.",
              "Fisioterapia completada con buena colaboración. Fatiga leve en hombro aliviada con"
                  + " calor local.",
              "[\"fisioterapia\",\"equilibrio\",\"hombro\"]"),
          new HandoverSeed(
              "Control de constantes dentro de rangos habituales y paseo corto aprovechando el buen"
                  + " tiempo. Ha bebido casi litro y medio de agua hoy. Todo en orden para el relevo"
                  + " de mañana.",
              "Constantes estables, paseo realizado e hidratación óptima (1,5 L). Sin incidencias"
                  + " para el siguiente turno.",
              "[\"constantes\",\"paseo\",\"hidratacion\"]"));

  private static final List<String> SKIP_REASONS =
      List.of(
          "Lluvia intensa, se sustituye por ejercicios en casa",
          "Estaba descansando profundamente y se priorizó el sueño",
          "Visita médica coincidente a la misma hora",
          "Cansancio leve tras la fisioterapia");

  private static final List<String> COMPLETION_NOTES =
      List.of(
          "Sin incidencias",
          "Realizado con muy buena disposición",
          "Muy colaborador durante toda la actividad",
          "Completado a ritmo tranquilo",
          "Necesitó apoyo puntual al inicio");

  private static final List<String> MISSED_REASONS =
      List.of(
          "Omitido: Consulta médica externa en ese horario",
          "Omitido: Estaba dormido y el médico indicó no despertar",
          "Omitido: Pendiente de reposición en farmacia");

  private static final List<String> REFUSED_REASONS =
      List.of(
          "Rechazado: Refiere ligera molestia gástrica",
          "Rechazado: No desea tomarla en ese momento por cansancio",
          "Rechazado: Náuseas leves antes de la toma");

  private static final List<String> ISOLATED_TASKS =
      List.of(
          "Recoger recetas renovadas en la farmacia del barrio",
          "Preparar carpeta con informes para la próxima revisión",
          "Comprobar pilas del tensiómetro digital",
          "Revisar calzado antideslizante de casa",
          "Confirmar cita de analítica en el centro de salud",
          "Comprar crema hidratante para el cuidado de pies");

  private static final List<PantrySeed> PANTRY_CATALOG =
      List.of(
          new PantrySeed(
              "Pañales noche talla M",
              "Preferiblemente absorbentes nocturnos",
              "2.00",
              "package",
              "Dodot"),
          new PantrySeed(
              "Leche sin lactosa semidesnatada", "Pack de 6 briks", "6.00", "bottle", "Asturiana"),
          new PantrySeed(
              "Yogures naturales sin azúcar", "Para meriendas y postres", "8.00", "unit", "Danone"),
          new PantrySeed(
              "Agua mineral baja en sodio",
              "Garrafas de 5L o botellas de 1,5L",
              "6.00",
              "bottle",
              "Bezoya"),
          new PantrySeed(
              "Crema hidratante urea 10%",
              "Para piel seca y cuidado de pies", "1.00", "unit", "ISDIN"),
          new PantrySeed(
              "Gasas estériles y suero fisiológico",
              "Reposición del botiquín",
              "2.00",
              "box",
              "Cinfa"),
          new PantrySeed(
              "Plátanos y peras maduras",
              "Fruta blanda para merienda",
              "1.50",
              "kg",
              "Mercado local"),
          new PantrySeed(
              "Galletas integrales sin azúcar", "Para el desayuno", "2.00", "package", "Gullón"),
          new PantrySeed(
              "Toallitas húmedas dermoprotectoras",
              "Sin perfume ni alcohol",
              "3.00",
              "package",
              "Tena"));

  private static final List<VisitSeed> VISIT_TEMPLATES =
      List.of(
          new VisitSeed(
              "Revisión de medicina de familia",
              "Médico de cabecera",
              VisitModality.EXTERNAL,
              "Centro de Salud Benimaclet",
              LocalTime.of(11, 0),
              LocalTime.of(11, 45),
              "Llevar informe semanal exportado en PDF desde easyCare y registro de tensión."),
          new VisitSeed(
              "Sesión de fisioterapia domiciliaria",
              "Elena Navarro (Fisioterapeuta)",
              VisitModality.HOME,
              "Domicilio habitual",
              LocalTime.of(17, 0),
              LocalTime.of(17, 45),
              "Ejercicios de equilibrio, fortalecimiento de piernas y movilidad articular."),
          new VisitSeed(
              "Control de enfermería a domicilio",
              "Marcos Vidal (Enfermero CAP)",
              VisitModality.HOME,
              "Domicilio habitual",
              LocalTime.of(10, 30),
              LocalTime.of(11, 0),
              "Seguimiento de constantes, piel y adherencia terapéutica."),
          new VisitSeed(
              "Consulta de geriatría",
              "Dra. Beatriz Cordero (Geriatra)",
              VisitModality.EXTERNAL,
              "Hospital Clínico Universitario · Consultas Externas",
              LocalTime.of(12, 0),
              LocalTime.of(12, 45),
              "Revisión semestral de pauta de medicación y valoración cognitiva."),
          new VisitSeed(
              "Podología a domicilio",
              "Laura Ferrer (Podóloga)",
              VisitModality.HOME,
              "Domicilio habitual",
              LocalTime.of(16, 0),
              LocalTime.of(16, 45),
              "Cuidado preventivo de uñas y revisión de sensibilidad plantar."),
          new VisitSeed(
              "Analítica de sangre en ayunas",
              "Servicio de Extracciones",
              VisitModality.EXTERNAL,
              "Centro de Salud Benimaclet · Sala 2",
              LocalTime.of(8, 30),
              LocalTime.of(9, 0),
              "Acudir en ayunas; administrar medicación matutina justo al salir."));

  // ---------------------------------------------------------------------------
  // Ejecución
  // ---------------------------------------------------------------------------

  @Override
  @Transactional
  public void run(String... args) {
    String datasourceUrl = environment.getProperty("spring.datasource.url", "");
    if (!LocalPostgresDatasource.isLoopbackUrl(datasourceUrl)) {
      log.info("Database seeder skipped: spring.datasource.url is not a PostgreSQL loopback URL");
      return;
    }

    applyLegacyDataMigrations();

    Long count =
        entityManager.createQuery("SELECT COUNT(u) FROM User u", Long.class).getSingleResult();
    if (count > 0) {
      log.info("La base de datos ya tiene datos. Omitiendo seeder.");
      return;
    }

    log.info("Iniciando inyección de datos completos de prueba (Seed easyCare)...");

    LocalDate today = LocalDate.now(DoseScheduleCalculator.ZONE);
    LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);

    String passwordHash = passwordEncoder.encode(DEFAULT_PASSWORD);

    List<User> coordinators = new ArrayList<>();
    for (UserSeed seed : COORDINATORS) {
      coordinators.add(createUser(seed, Role.FAMILY_COORDINATOR, passwordHash));
    }

    List<User> caregivers = new ArrayList<>();
    for (UserSeed seed : CAREGIVERS) {
      caregivers.add(createUser(seed, Role.CAREGIVER, passwordHash));
    }

    Set<UUID> usedOpenCaregivers = new HashSet<>();

    for (int i = 0; i < ELDERLY.size(); i++) {
      seedElderly(
          ELDERLY.get(i),
          i,
          coordinators,
          caregivers,
          usedOpenCaregivers,
          passwordHash,
          today,
          nowUtc);
    }

    log.info("Datos completos insertados con éxito ({} categorías).", counters.size());
    counters.forEach((entity, total) -> log.info("  - {}: {}", entity, total));
  }

  private void applyLegacyDataMigrations() {
    try {
      entityManager
          .createNativeQuery(
              "UPDATE routines SET start_date = CAST(created_at AS date) "
                  + "WHERE start_date IS NULL AND recurrence <> 'CUSTOM'")
          .executeUpdate();
      entityManager
          .createNativeQuery(
              "UPDATE routines SET week_days = CAST(EXTRACT(ISODOW FROM created_at) AS text) "
                  + "WHERE recurrence = 'WEEKLY' AND (week_days IS NULL OR week_days = '')")
          .executeUpdate();
      entityManager
          .createNativeQuery(
              "UPDATE routines SET specific_dates = to_char(created_at, 'YYYY-MM-DD') "
                  + "WHERE recurrence = 'CUSTOM' AND (specific_dates IS NULL OR specific_dates = '')")
          .executeUpdate();
      entityManager
          .createNativeQuery(
              "UPDATE daily_tasks SET title = ("
                  + "  SELECT r.title FROM routines r WHERE r.id = daily_tasks.routine_id"
                  + ") WHERE title IS NULL AND routine_id IS NOT NULL")
          .executeUpdate();
    } catch (Exception e) {
      log.debug("Migración de datos legados omitida o no requerida: {}", e.getMessage());
    }
  }

  private void seedElderly(
      ElderlySeed seed,
      int eIdx,
      List<User> coordinators,
      List<User> caregivers,
      Set<UUID> usedOpenCaregivers,
      String passwordHash,
      LocalDate today,
      LocalDateTime nowUtc) {

    boolean isDonManuel = eIdx == 0;
    LocalDate yesterday = today.minusDays(1);
    User primaryCoord = coordinators.get(seed.coordinator());

    User elderlyUser =
        save(
            User.builder()
                .firstName(seed.firstName())
                .lastName(seed.lastName())
                .email(seed.elderlyEmail())
                .phone(seed.elderlyPhone())
                .passwordHash(passwordHash)
                .role(Role.ELDERLY)
                .onboardingComplete(true)
                .build());

    Elderly elderly =
        save(
            Elderly.builder()
                .familyCoordinator(primaryCoord)
                .firstName(seed.firstName())
                .lastName(seed.lastName())
                .birthDate(seed.birthDate())
                .bloodType(seed.bloodType())
                .allergies(seed.allergies())
                .sipNumber(seed.sipNumber())
                .pathologies(seed.pathologies())
                .doctorName(seed.doctorName())
                .doctorPhone(seed.doctorPhone())
                .build());

    // Membresías sin duplicados + asignaciones de cuidadores
    Map<UUID, CareMembership> memberships = new HashMap<>();
    List<User> circleFamilyUsers = new ArrayList<>();
    circleFamilyUsers.add(primaryCoord);

    boolean primaryIsDual = containsInt(seed.dualRoleCoordinators(), seed.coordinator());
    upsertSeedMembership(
        memberships,
        elderly,
        primaryCoord,
        primaryIsDual
            ? EnumSet.of(Role.CAREGIVER, Role.FAMILY_COORDINATOR)
            : EnumSet.of(Role.FAMILY_COORDINATOR),
        MembershipStatus.ACTIVE);
    if (primaryIsDual) {
      save(
          CaregiverAssignment.builder()
              .elderly(elderly)
              .caregiver(primaryCoord)
              .status(AssignmentStatus.ACTIVE)
              .build());
    }

    List<User> dualExtraCaregivers = new ArrayList<>();
    for (int dualIdx : seed.dualRoleCoordinators()) {
      if (dualIdx == seed.coordinator()) {
        continue;
      }
      User dualUser = coordinators.get(dualIdx);
      circleFamilyUsers.add(dualUser);
      dualExtraCaregivers.add(dualUser);
      upsertSeedMembership(
          memberships,
          elderly,
          dualUser,
          EnumSet.of(Role.CAREGIVER, Role.FAMILY_COORDINATOR),
          MembershipStatus.ACTIVE);
      save(
          CaregiverAssignment.builder()
              .elderly(elderly)
              .caregiver(dualUser)
              .status(AssignmentStatus.ACTIVE)
              .build());
    }

    for (int coIdx : seed.coCoordinators()) {
      User coUser = coordinators.get(coIdx);
      circleFamilyUsers.add(coUser);
      upsertSeedMembership(
          memberships,
          elderly,
          coUser,
          EnumSet.of(Role.FAMILY_COORDINATOR),
          MembershipStatus.ACTIVE);
    }

    List<User> activeCaregivers = new ArrayList<>();
    for (int idx : seed.caregivers()) {
      User cg = caregivers.get(idx);
      activeCaregivers.add(cg);
      upsertSeedMembership(
          memberships, elderly, cg, EnumSet.of(Role.CAREGIVER), MembershipStatus.ACTIVE);
      save(
          CaregiverAssignment.builder()
              .elderly(elderly)
              .caregiver(cg)
              .status(AssignmentStatus.ACTIVE)
              .build());
    }
    if (seed.inactiveCaregiver() >= 0) {
      User inactiveCg = caregivers.get(seed.inactiveCaregiver());
      upsertSeedMembership(
          memberships, elderly, inactiveCg, EnumSet.of(Role.CAREGIVER), MembershipStatus.INACTIVE);
      save(
          CaregiverAssignment.builder()
              .elderly(elderly)
              .caregiver(inactiveCg)
              .status(AssignmentStatus.INACTIVE)
              .build());
    }

    upsertSeedMembership(
        memberships, elderly, elderlyUser, EnumSet.of(Role.ELDERLY), MembershipStatus.ACTIVE);

    User mainCaregiver = activeCaregivers.getFirst();
    User secondCaregiver =
        activeCaregivers.size() > 1 ? activeCaregivers.get(1) : activeCaregivers.getFirst();

    // Invitaciones (PENDING + ACCEPTED histórica + EXPIRED en Don Manuel)
    seedInvitations(elderly, primaryCoord, mainCaregiver, seed, eIdx, today);

    boolean diabetic = false;
    boolean anticoagulated = false;
    for (int idx : seed.medications()) {
      if (DIABETES_MEDICATIONS.contains(idx)) {
        diabetic = true;
      }
      if (ANTICOAGULANT_MEDICATIONS.contains(idx)) {
        anticoagulated = true;
      }
    }

    // Medicación, prescripciones, histórico eMAR y escaneo RGPD
    List<SeededPrescription> seededPrescriptions = new ArrayList<>();
    Map<LocalDate, LoggedDoseRef> medLogByDay = new HashMap<>();
    for (int idx : seed.medications()) {
      MedicationSeed medSeed = MEDICATIONS.get(idx);
      Medication medication =
          save(
              Medication.builder()
                  .elderly(elderly)
                  .name(medSeed.name())
                  .activeIngredient(medSeed.activeIngredient())
                  .format(medSeed.format())
                  .build());

      LocalDate startDate;
      LocalDate endDate;
      if (medSeed.chronic()) {
        startDate = today.minusDays(60 + random.nextInt(400));
        endDate = null;
      } else {
        startDate = today.minusDays(3 + random.nextInt(5));
        endDate = startDate.plusDays(10 + random.nextInt(7));
      }

      Prescription prescription =
          save(
              Prescription.builder()
                  .elderly(elderly)
                  .medication(medication)
                  .doseAmount(new BigDecimal(medSeed.doseAmount()))
                  .doseUnit(medSeed.doseUnit())
                  .frequencyHours(medSeed.frequencyHours())
                  .intakeTime(medSeed.intakeTime())
                  .startDate(startDate)
                  .endDate(endDate)
                  .instructions(medSeed.instructions())
                  .build());

      seededPrescriptions.add(new SeededPrescription(medication, prescription));
      seedMedicationLogs(prescription, mainCaregiver, activeCaregivers, today, medLogByDay, nowUtc);
    }

    seedPrescriptionScan(elderly, primaryCoord, seededPrescriptions, today, eIdx);

    // Rutinas y tareas diarias
    DailyTask yesterdayWalkTask = null;
    Map<LocalDate, DailyTask> completedTaskByDay = new HashMap<>();
    for (int idx : seed.routines()) {
      RoutineSeed rSeed = ROUTINES.get(idx);
      Routine.RoutineBuilder builder =
          Routine.builder()
              .elderly(elderly)
              .title(rSeed.title())
              .description(rSeed.description())
              .recurrence(rSeed.recurrence())
              .scheduledTime(rSeed.time())
              .isCritical(rSeed.critical());

      String weekDays = null;
      String specificDates = null;
      Integer monthDay = null;
      Boolean isEndOfMonth = null;
      LocalDate startDate = today.minusDays(HISTORY_DAYS);

      if (rSeed.recurrence() == RoutineRecurrence.WEEKLY) {
        weekDays =
            isDonManuel
                ? String.valueOf(today.getDayOfWeek().getValue())
                : String.valueOf(((idx + eIdx) % 7) + 1);
        builder.weekDays(weekDays).startDate(startDate);
      } else if (rSeed.recurrence() == RoutineRecurrence.CUSTOM) {
        specificDates =
            String.join(
                ",",
                today.minusDays(7).toString(),
                today.minusDays(3).toString(),
                today.toString(),
                today.plusDays(3).toString());
        builder.specificDates(specificDates);
      } else if (rSeed.recurrence() == RoutineRecurrence.MONTHLY) {
        if (eIdx % 2 == 0) {
          monthDay = Math.min(28, today.getDayOfMonth());
          isEndOfMonth = false;
        } else {
          isEndOfMonth = true;
        }
        builder.monthDay(monthDay).isEndOfMonth(isEndOfMonth).startDate(startDate);
      } else {
        builder.startDate(startDate);
      }

      Routine routine = save(builder.build());
      DailyTask walkRef =
          seedDailyTasks(
              elderly,
              routine,
              isDonManuel,
              mainCaregiver,
              activeCaregivers,
              today,
              nowUtc,
              completedTaskByDay);
      if (walkRef != null) {
        yesterdayWalkTask = walkRef;
      }
    }
    seedIsolatedTasks(elderly, primaryCoord, mainCaregiver, isDonManuel, today, eIdx);

    // Constantes personalizadas y vitales
    Map<LocalDate, VitalSign> bpByDay =
        seedVitalSigns(
            elderly, isDonManuel, diabetic, anticoagulated, mainCaregiver, activeCaregivers, today);

    // Incidencias + alertas
    seedIncidents(elderly, isDonManuel, activeCaregivers, diabetic, today, nowUtc);

    // Bitácora diaria
    seedLogEntries(elderly, mainCaregiver, activeCaregivers, today);

    // Traspasos de voz + extracciones IA
    seedHandovers(
        elderly,
        eIdx,
        isDonManuel,
        mainCaregiver,
        activeCaregivers,
        today,
        bpByDay,
        yesterdayWalkTask,
        completedTaskByDay,
        medLogByDay);

    // Turnos de cuidado, visitas y fichajes
    User onceCaregiver =
        isDonManuel && !dualExtraCaregivers.isEmpty()
            ? dualExtraCaregivers.getFirst()
            : secondCaregiver;
    seedCareShifts(elderly, isDonManuel, mainCaregiver, secondCaregiver, onceCaregiver, today);
    seedVisits(elderly, seed, eIdx, isDonManuel, primaryCoord, mainCaregiver, coordinators, today);
    seedTimeEntries(
        elderly,
        seed,
        eIdx,
        isDonManuel,
        mainCaregiver,
        secondCaregiver,
        caregivers,
        usedOpenCaregivers,
        today);

    // Despensa y chat familiar
    seedPantryItems(elderly, eIdx, primaryCoord, mainCaregiver, today);
    seedFamilyMessages(
        elderly,
        seed,
        isDonManuel,
        primaryCoord,
        coordinators,
        circleFamilyUsers,
        activeCaregivers,
        today,
        yesterday,
        nowUtc);
  }

  // ---------------------------------------------------------------------------
  // Generadores por tabla
  // ---------------------------------------------------------------------------

  private User createUser(UserSeed seed, Role role, String passwordHash) {
    return save(
        User.builder()
            .firstName(seed.firstName())
            .lastName(seed.lastName())
            .email(seed.email())
            .phone(seed.phone())
            .passwordHash(passwordHash)
            .role(role)
            .onboardingComplete(true)
            .build());
  }

  private void upsertSeedMembership(
      Map<UUID, CareMembership> cache,
      Elderly elderly,
      User user,
      Set<Role> roles,
      MembershipStatus status) {
    CareMembership existing = cache.get(user.getId());
    if (existing != null) {
      Set<Role> merged = EnumSet.copyOf(existing.getParsedRoles());
      merged.addAll(roles);
      existing.setRoles(CareMembership.serializeRoles(merged));
      if (status == MembershipStatus.ACTIVE) {
        existing.setStatus(MembershipStatus.ACTIVE);
      }
      return;
    }
    CareMembership membership =
        save(
            CareMembership.builder()
                .elderly(elderly)
                .user(user)
                .roles(CareMembership.serializeRoles(roles))
                .status(status)
                .build());
    cache.put(user.getId(), membership);
  }

  private void seedInvitations(
      Elderly elderly,
      User coordinator,
      User mainCaregiver,
      ElderlySeed seed,
      int eIdx,
      LocalDate today) {
    for (InviteSeed inv : seed.invites()) {
      save(
          CareInvitation.builder()
              .code(inv.code())
              .elderly(elderly)
              .createdByUser(coordinator)
              .roles(CareMembership.serializeRoles(inv.roles()))
              .status(InvitationStatus.PENDING)
              .expiresAt(madridToUtc(today.plusDays(7), LocalTime.of(23, 59)))
              .build());
    }

    String acceptedCode = String.format("AC%02dCG", eIdx + 10);
    save(
        CareInvitation.builder()
            .code(acceptedCode)
            .elderly(elderly)
            .createdByUser(coordinator)
            .roles(CareMembership.serializeRoles(Role.CAREGIVER))
            .status(InvitationStatus.ACCEPTED)
            .expiresAt(madridToUtc(today.minusDays(18), LocalTime.of(11, 0)))
            .acceptedByUser(mainCaregiver)
            .acceptedAt(madridToUtc(today.minusDays(24), LocalTime.of(16, 20)))
            .build());

    if (eIdx == 0) {
      save(
          CareInvitation.builder()
              .code("EXP26M")
              .elderly(elderly)
              .createdByUser(coordinator)
              .roles(CareMembership.serializeRoles(Role.CAREGIVER))
              .status(InvitationStatus.EXPIRED)
              .expiresAt(madridToUtc(today.minusDays(13), LocalTime.of(10, 0)))
              .build());
    }
  }

  private void seedMedicationLogs(
      Prescription prescription,
      User mainCaregiver,
      List<User> caregivers,
      LocalDate today,
      Map<LocalDate, LoggedDoseRef> medLogByDay,
      LocalDateTime nowUtc) {
    LocalDate from = today.minusDays(HISTORY_DAYS);
    if (prescription.getStartDate().isAfter(from)) {
      from = prescription.getStartDate();
    }

    for (LocalDate day = from; !day.isAfter(today); day = day.plusDays(1)) {
      List<LocalDateTime> slotsMadrid =
          DoseScheduleCalculator.scheduledTimesOn(
              prescription.getIntakeTime(),
              prescription.getFrequencyHours(),
              prescription.getStartDate(),
              prescription.getEndDate(),
              day);

      for (LocalDateTime scheduledMadrid : slotsMadrid) {
        // Hoy: dejamos pendientes las tomas >= 14:00 (cero DOSE_OVERDUE en 09:00-14:00)
        if (day.equals(today) && !scheduledMadrid.toLocalTime().isBefore(LocalTime.of(14, 0))) {
          continue;
        }
        LocalDateTime scheduledUtc = madridToUtc(scheduledMadrid);
        User cg = day.equals(today) ? mainCaregiver : pick(caregivers);

        MedicationLog.MedicationLogBuilder builder =
            MedicationLog.builder()
                .prescription(prescription)
                .elderly(prescription.getElderly())
                .medication(prescription.getMedication())
                .doseAmount(prescription.getDoseAmount())
                .doseUnit(prescription.getDoseUnit())
                .caregiver(cg)
                .scheduledTime(scheduledUtc);

        double roll = random.nextDouble();
        MedicationLogStatus status;
        String exceptionReason = null;
        if (day.equals(today) || roll < 0.91) {
          status = MedicationLogStatus.ADMINISTERED;
          builder.status(status).administeredAt(scheduledUtc.plusMinutes(2 + random.nextInt(14)));
        } else if (roll < 0.96) {
          status = MedicationLogStatus.NOT_ADMINISTERED;
          exceptionReason = pick(MISSED_REASONS);
          builder.status(status).exceptionReason(exceptionReason);
        } else {
          status = MedicationLogStatus.NOT_ADMINISTERED;
          exceptionReason = pick(REFUSED_REASONS);
          builder.status(status).exceptionReason(exceptionReason);
        }

        MedicationLog saved = save(builder.build());
        medLogByDay.putIfAbsent(
            day,
            new LoggedDoseRef(saved, prescription.getMedication(), prescription, scheduledUtc));

        if (status == MedicationLogStatus.NOT_ADMINISTERED && !day.isBefore(today.minusDays(7))) {
          boolean refused = exceptionReason != null && exceptionReason.startsWith("Rechazado: ");
          String cleanReason = stripReasonPrefix(exceptionReason);
          long scheduledMs = scheduledUtc.toInstant(ZoneOffset.UTC).toEpochMilli();
          save(
              CareAlert.builder()
                  .elderly(prescription.getElderly())
                  .type(refused ? CareAlertType.DOSE_REFUSED : CareAlertType.DOSE_OMITTED)
                  .priority(CareAlertPriority.CRITICAL)
                  .title(refused ? "Medicación rechazada" : "Medicación omitida")
                  .body(
                      prescription.getMedication().getName()
                          + (cleanReason != null ? ": " + cleanReason : ""))
                  .reason(cleanReason)
                  .caregiver(cg)
                  .caregiverDisplayName(cg.getFirstName() + " " + cg.getLastName())
                  .eventAt(scheduledUtc)
                  .receivedAt(minUtc(scheduledUtc.plusMinutes(20), nowUtc))
                  .connectivityUncertain(false)
                  .sourceTable("medication_logs")
                  .sourceId(saved.getId())
                  .dedupeKey("dose-exception:" + prescription.getId() + ":" + scheduledMs)
                  .build());
        }
      }
    }
  }

  private void seedPrescriptionScan(
      Elderly elderly,
      User coordinator,
      List<SeededPrescription> seededPrescriptions,
      LocalDate today,
      int eIdx) {
    LocalDate scanDate = today.minusDays(3 + (eIdx % 6));
    PrescriptionScan scan =
        save(
            PrescriptionScan.builder()
                .elderly(elderly)
                .coordinator(coordinator)
                .imageUrl("pending://deleted")
                .urlType(PrescriptionScanUrlType.LOCAL)
                .processingStatus(PrescriptionScanProcessingStatus.COMPLETED)
                .scannedAt(madridToUtc(scanDate, LocalTime.of(11, 20)))
                .build());

    int limit = Math.min(3, seededPrescriptions.size());
    for (int i = 0; i < limit; i++) {
      SeededPrescription sp = seededPrescriptions.get(i);
      PrescriptionScanItemStatus status =
          i == 2 ? PrescriptionScanItemStatus.DUPLICATE : PrescriptionScanItemStatus.CONFIRMED;
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("name", sp.med().getName());
      payload.put("activeIngredient", sp.med().getActiveIngredient());
      payload.put("format", sp.med().getFormat().name());
      payload.put("doseAmount", sp.presc().getDoseAmount());
      payload.put("doseUnit", sp.presc().getDoseUnit());
      payload.put("frequencyHours", sp.presc().getFrequencyHours());
      payload.put("intakeTime", sp.presc().getIntakeTime().toString().substring(0, 5));
      payload.put("startDate", sp.presc().getStartDate().toString());
      payload.put(
          "endDate", sp.presc().getEndDate() == null ? null : sp.presc().getEndDate().toString());
      payload.put("instructions", sp.presc().getInstructions());

      save(
          PrescriptionScanItem.builder()
              .prescriptionScan(scan)
              .elderly(elderly)
              .status(status)
              .payloadJson(toJson(payload))
              .matchedMedicationId(sp.med().getId())
              .matchedPrescriptionId(sp.presc().getId())
              .duplicateOfId(
                  status == PrescriptionScanItemStatus.DUPLICATE ? sp.presc().getId() : null)
              .confidence(i == 0 ? 0.97f : (i == 1 ? 0.94f : 0.92f))
              .build());
    }
  }

  private DailyTask seedDailyTasks(
      Elderly elderly,
      Routine routine,
      boolean isDonManuel,
      User mainCaregiver,
      List<User> caregivers,
      LocalDate today,
      LocalDateTime nowUtc,
      Map<LocalDate, DailyTask> completedTaskByDay) {
    DailyTask yesterdayWalk = null;

    for (int offset = -HISTORY_DAYS; offset <= FUTURE_DAYS; offset++) {
      LocalDate day = today.plusDays(offset);
      if (!routineOccursOn(routine, day)) {
        continue;
      }

      LocalTime time =
          routine.getScheduledTime() != null ? routine.getScheduledTime() : LocalTime.of(10, 0);
      LocalDateTime schedUtc = madridToUtc(day, time);

      DailyTask.DailyTaskBuilder builder =
          DailyTask.builder()
              .elderly(elderly)
              .routine(routine)
              .title(routine.getTitle())
              .scheduledDate(day);

      TaskStatus status;
      User assignedCg = null;
      String notes = null;

      if (offset < 0) {
        assignedCg = pick(caregivers);
        boolean forceDone =
            offset == -1 && ("Paseo de la tarde".equals(routine.getTitle()) || isDonManuel);
        if (forceDone || random.nextDouble() < 0.9) {
          status = TaskStatus.COMPLETED;
          notes = random.nextDouble() < 0.6 ? pick(COMPLETION_NOTES) : null;
          builder
              .caregiver(assignedCg)
              .status(status)
              .completedAt(schedUtc.plusMinutes(5 + random.nextInt(30)))
              .notes(notes);
        } else {
          status = TaskStatus.SKIPPED;
          notes = pick(SKIP_REASONS);
          builder.caregiver(assignedCg).status(status).notes(notes);
        }
      } else if (offset == 0 && !time.isAfter(LocalTime.of(8, 45))) {
        status = TaskStatus.COMPLETED;
        assignedCg = mainCaregiver;
        notes = "Realizado con buena disposición";
        builder
            .caregiver(assignedCg)
            .status(status)
            .completedAt(schedUtc.plusMinutes(10))
            .notes(notes);
      } else {
        status = TaskStatus.PENDING;
        builder.status(status);
      }

      DailyTask saved = save(builder.build());
      if (offset < 0 && status == TaskStatus.COMPLETED) {
        if (offset == -1 && "Paseo de la tarde".equals(routine.getTitle())) {
          yesterdayWalk = saved;
        }
        completedTaskByDay.putIfAbsent(day, saved);
      }

      if (status == TaskStatus.SKIPPED
          && Boolean.TRUE.equals(routine.getIsCritical())
          && offset >= -7
          && assignedCg != null) {
        LocalDateTime eventAt = minUtc(schedUtc.plusMinutes(20), nowUtc);
        save(
            CareAlert.builder()
                .elderly(elderly)
                .type(CareAlertType.TASK_CRITICAL_SKIPPED)
                .priority(CareAlertPriority.CRITICAL)
                .title("Tarea crítica omitida")
                .body(routine.getTitle())
                .reason(notes)
                .caregiver(assignedCg)
                .caregiverDisplayName(assignedCg.getFirstName() + " " + assignedCg.getLastName())
                .eventAt(eventAt)
                .receivedAt(eventAt)
                .connectivityUncertain(false)
                .sourceTable("daily_tasks")
                .sourceId(saved.getId())
                .dedupeKey("task-skipped:" + saved.getId())
                .build());
      }
    }

    return yesterdayWalk;
  }

  private void seedIsolatedTasks(
      Elderly elderly,
      User coordinator,
      User mainCaregiver,
      boolean isDonManuel,
      LocalDate today,
      int eIdx) {
    LocalDate pastDay = today.minusDays(2 + random.nextInt(5));
    String pastTask = pick(ISOLATED_TASKS);
    save(
        DailyTask.builder()
            .elderly(elderly)
            .caregiver(mainCaregiver)
            .title(pastTask)
            .scheduledDate(pastDay)
            .status(TaskStatus.COMPLETED)
            .completedAt(madridToUtc(pastDay, LocalTime.of(11, 30)))
            .notes("Gestionado sin incidencias")
            .build());

    String todayTitle =
        isDonManuel
            ? "Preparar informe semanal de easyCare para la revisión"
            : pick(ISOLATED_TASKS);
    save(
        DailyTask.builder()
            .elderly(elderly)
            .title(todayTitle)
            .scheduledDate(today)
            .status(TaskStatus.PENDING)
            .notes(
                isDonManuel
                    ? "Exportar PDF semanal y comprobar tensiones de los últimos 7 días"
                    : "Confirmar con la familia antes de finalizar la semana")
            .build());

    String futureTask = pick(ISOLATED_TASKS);
    save(
        DailyTask.builder()
            .elderly(elderly)
            .title(futureTask)
            .scheduledDate(today.plusDays(2 + (eIdx % 4)))
            .status(TaskStatus.PENDING)
            .notes(futureTask)
            .build());
  }

  private Map<LocalDate, VitalSign> seedVitalSigns(
      Elderly elderly,
      boolean isDonManuel,
      boolean diabetic,
      boolean anticoagulated,
      User mainCaregiver,
      List<User> caregivers,
      LocalDate today) {
    List<CustomVitalSeed> customDefs = new ArrayList<>();
    customDefs.add(new CustomVitalSeed("Ingesta de agua", "ml", 1450f, 180f, 0, 500f, 2500f));
    customDefs.add(new CustomVitalSeed("Nivel de dolor", "0-10", 2f, 1f, 0, 0f, 10f));
    if (anticoagulated) {
      customDefs.add(new CustomVitalSeed("Control INR", "INR", 2.4f, 0.25f, 1, 1.5f, 3.5f));
    } else if (isDonManuel) {
      customDefs.add(new CustomVitalSeed("Calidad del sueño", "1-5", 4f, 0.6f, 0, 1f, 5f));
    }

    List<CustomVitalType> customTypes = new ArrayList<>();
    for (CustomVitalSeed def : customDefs) {
      customTypes.add(
          save(
              CustomVitalType.builder()
                  .elderly(elderly)
                  .caregiver(mainCaregiver)
                  .name(def.name())
                  .normalizedName(normalizeVitalName(def.name()))
                  .unit(def.unit())
                  .build()));
    }

    VitalBaseline base =
        new VitalBaseline(
            isDonManuel ? 127f : 120 + random.nextInt(22),
            isDonManuel ? 76f : 70 + random.nextInt(14),
            isDonManuel ? 71f : 64 + random.nextInt(16),
            isDonManuel ? 74.2f : 56 + random.nextInt(28),
            diabetic ? 128 + random.nextInt(26) : 92 + random.nextInt(12));

    Map<LocalDate, VitalSign> bpByDay = new HashMap<>();

    for (int d = VITALS_DAYS - 1; d >= 0; d--) {
      LocalDate day = today.minusDays(d);
      boolean isToday = d == 0;
      boolean isYesterday = d == 1;
      User cg = isToday ? mainCaregiver : pick(caregivers);
      LocalDateTime morningUtc =
          madridToUtc(day, LocalTime.of(8, isToday ? 35 : 25 + random.nextInt(20)));

      float sys =
          isDonManuel && isYesterday
              ? 128f
              : (isDonManuel && isToday ? 126f : gauss(base.systolic(), 6, 0));
      float dia =
          isDonManuel && isYesterday
              ? 76f
              : (isDonManuel && isToday ? 76f : gauss(base.diastolic(), 4, 0));

      VitalSign bp =
          save(vital(elderly, cg, VitalSignType.BLOOD_PRESSURE, sys, dia, "mmHg", morningUtc));
      bpByDay.put(day, bp);

      save(
          vital(
              elderly,
              cg,
              VitalSignType.HEART_RATE,
              isDonManuel && isToday ? 71f : gauss(base.heartRate(), 5, 0),
              null,
              "lpm",
              morningUtc.plusMinutes(1)));

      float temp =
          !isToday && random.nextDouble() < 0.04 ? gauss(37.8f, 0.25f, 1) : gauss(36.5f, 0.2f, 1);
      save(
          vital(
              elderly,
              cg,
              VitalSignType.TEMPERATURE,
              isDonManuel && isToday ? 36.5f : temp,
              null,
              "°C",
              morningUtc.plusMinutes(2)));

      if (d % 2 == 0 || isToday) {
        save(
            vital(
                elderly,
                cg,
                VitalSignType.OXYGEN_SATURATION,
                isDonManuel && isToday ? 98f : Math.min(100f, Math.max(93f, gauss(97f, 1.2f, 0))),
                null,
                "%",
                morningUtc.plusMinutes(3)));
      }

      if (diabetic) {
        save(
            vital(
                elderly,
                cg,
                VitalSignType.GLUCOSE,
                Math.max(72f, gauss(base.glucose(), 16, 0)),
                null,
                "mg/dL",
                madridToUtc(day, LocalTime.of(7, 45))));
        if (!isToday) {
          save(
              vital(
                  elderly,
                  cg,
                  VitalSignType.GLUCOSE,
                  Math.max(85f, gauss(base.glucose() + 20, 20, 0)),
                  null,
                  "mg/dL",
                  madridToUtc(day, LocalTime.of(20, 10))));
        }
      }

      if (d % 7 == 0) {
        save(
            vital(
                elderly,
                cg,
                VitalSignType.WEIGHT,
                isDonManuel && isToday ? 74.2f : gauss(base.weight(), 0.3f, 1),
                null,
                "kg",
                morningUtc.plusMinutes(4)));
      }

      if (d <= 10 && (d % 2 == 0 || isToday)) {
        for (int cIdx = 0; cIdx < customDefs.size(); cIdx++) {
          CustomVitalSeed def = customDefs.get(cIdx);
          CustomVitalType typeEntity = customTypes.get(cIdx);
          float val = gauss(def.base(), def.std(), def.decimals());
          if (def.min() != null) {
            val = Math.max(def.min(), val);
          }
          if (def.max() != null) {
            val = Math.min(def.max(), val);
          }
          if (isToday && "Ingesta de agua".equals(def.name())) {
            val = 450f;
          } else if (isToday && "Nivel de dolor".equals(def.name())) {
            val = 1f;
          }
          save(
              VitalSign.builder()
                  .elderly(elderly)
                  .caregiver(cg)
                  .type(VitalSignType.CUSTOM)
                  .valuePrimary(val)
                  .unit(def.unit())
                  .measuredAt(morningUtc.plusMinutes(5))
                  .customVitalType(typeEntity)
                  .customName(def.name())
                  .build());
        }
      }
    }

    return bpByDay;
  }

  private void seedIncidents(
      Elderly elderly,
      boolean isDonManuel,
      List<User> caregivers,
      boolean diabetic,
      LocalDate today,
      LocalDateTime nowUtc) {
    List<IncidentSeed> candidates =
        INCIDENTS.stream().filter(i -> diabetic || !i.diabeticOnly()).toList();
    int total = isDonManuel ? 3 : 2 + random.nextInt(3);

    for (int i = 0; i < total; i++) {
      IncidentSeed seed;
      int daysAgo;
      LocalTime time;
      if (isDonManuel && i == 0) {
        seed =
            new IncidentSeed(
                IncidentType.BEHAVIORAL_CHANGE,
                IncidentSeverity.MEDIUM,
                false,
                false,
                "Noche algo inquieta con despertar temprano. Tras el desayuno se tranquiliza y"
                    + " sigue las rutinas con normalidad.");
        daysAgo = 3;
        time = LocalTime.of(8, 20);
      } else if (isDonManuel && i == 1) {
        seed =
            new IncidentSeed(
                IncidentType.OTHER,
                IncidentSeverity.LOW,
                false,
                false,
                "Ligero cansancio al volver del paseo de la tarde. Descansa sentado 15 minutos y se"
                    + " recupera bien tras hidratarse.");
        daysAgo = 6;
        time = LocalTime.of(18, 10);
      } else if (isDonManuel && i == 2) {
        seed =
            new IncidentSeed(
                IncidentType.MEDICAL_SITUATION,
                IncidentSeverity.HIGH,
                true,
                false,
                "Pico de tensión arterial de 164/94 mmHg tras esfuerzo leve. Se repite toma tras 20"
                    + " min de reposo y desciende a 138/82 mmHg; comentado con enfermería.");
        daysAgo = 11;
        time = LocalTime.of(11, 15);
      } else {
        seed = pick(candidates);
        daysAgo = i == 0 ? 1 + random.nextInt(4) : 5 + random.nextInt(INCIDENT_WINDOW_DAYS - 5);
        time = LocalTime.of(9 + random.nextInt(11), random.nextInt(60));
      }

      User cg = pick(caregivers);
      LocalDateTime occurredUtc = madridToUtc(today.minusDays(daysAgo), time);
      Incident saved =
          save(
              Incident.builder()
                  .elderly(elderly)
                  .caregiver(cg)
                  .severity(seed.severity())
                  .type(seed.type())
                  .description(seed.description())
                  .occurredAt(occurredUtc)
                  .requiresMedicalAttention(seed.requiresMedicalAttention())
                  .build());

      if (daysAgo <= 14) {
        CareAlertPriority priority =
            seed.severity() == IncidentSeverity.HIGH || seed.severity() == IncidentSeverity.CRITICAL
                ? CareAlertPriority.CRITICAL
                : CareAlertPriority.WARNING;
        save(
            CareAlert.builder()
                .elderly(elderly)
                .type(CareAlertType.INCIDENT)
                .priority(priority)
                .title("Nueva incidencia: " + incidentTypeLabel(seed.type()))
                .body(seed.description())
                .reason(seed.description())
                .caregiver(cg)
                .caregiverDisplayName(cg.getFirstName() + " " + cg.getLastName())
                .eventAt(occurredUtc)
                .receivedAt(minUtc(occurredUtc, nowUtc))
                .connectivityUncertain(false)
                .sourceTable("incidents")
                .sourceId(saved.getId())
                .dedupeKey("incident:" + saved.getId())
                .build());
      }
    }
  }

  private void seedLogEntries(
      Elderly elderly, User mainCaregiver, List<User> caregivers, LocalDate today) {
    for (int d = HISTORY_DAYS - 1; d >= 0; d--) {
      LocalDate day = today.minusDays(d);
      boolean isToday = d == 0;
      int entries = isToday ? 2 : 2 + random.nextInt(2);
      for (int i = 0; i < entries; i++) {
        User cg = isToday ? mainCaregiver : pick(caregivers);
        LocalTime time =
            isToday
                ? LocalTime.of(8, i == 0 ? 25 : 42)
                : LocalTime.of(9 + i * 4 + random.nextInt(2), random.nextInt(55));
        String category;
        String note;
        if (isToday && i == 0) {
          category = "Sueño";
          note = "Ha dormido del tirón unas 8 horas y se ha levantado con muy buen ánimo.";
        } else if (isToday && i == 1) {
          category = "Alimentación";
          note =
              "Desayuno completo con tostada de aceite y café con leche; medicación matutina tomada"
                  + " sin problema.";
        } else {
          String[] cat = LOG_ENTRIES[random.nextInt(LOG_ENTRIES.length)];
          category = cat[0];
          note = cat[1 + random.nextInt(cat.length - 1)];
        }
        String transcript =
            !isToday && random.nextDouble() < 0.25
                ? "Apunto que " + Character.toLowerCase(note.charAt(0)) + note.substring(1)
                : null;

        save(
            LogEntry.builder()
                .elderly(elderly)
                .caregiver(cg)
                .category(category)
                .notes(note)
                .rawAudioTranscript(transcript)
                .recordedAt(madridToUtc(day, time))
                .build());
      }
    }
  }

  private void seedHandovers(
      Elderly elderly,
      int eIdx,
      boolean isDonManuel,
      User mainCaregiver,
      List<User> caregivers,
      LocalDate today,
      Map<LocalDate, VitalSign> bpByDay,
      DailyTask yesterdayWalkTask,
      Map<LocalDate, DailyTask> completedTaskByDay,
      Map<LocalDate, LoggedDoseRef> medLogByDay) {
    for (int d = HANDOVER_DAYS; d >= 1; d--) {
      LocalDate day = today.minusDays(d);
      boolean isLatest = d == 1;
      User cg = isLatest ? mainCaregiver : pick(caregivers);
      LocalDateTime recordedUtc =
          madridToUtc(day, isLatest ? LocalTime.of(19, 30) : LocalTime.of(20, random.nextInt(45)));

      HandoverSeed seed = HANDOVERS.get((eIdx + d) % HANDOVERS.size());
      String transcription =
          isDonManuel && isLatest
              ? "Buenas Ana, cierro el turno de hoy con Don Manuel. Hemos hecho ya el paseo de la"
                  + " tarde por el parque y ha ido muy bien. Al volver se ha mareado un poco al"
                  + " levantarse del banco. Ha sido leve y no ha necesitado médico, solo descansar"
                  + " unos minutos. Al llegar a casa le he tomado la tensión arterial y tenía 128"
                  + " sobre 76."
              : seed.transcription();
      String summary =
          isDonManuel && isLatest
              ? "Se completó el paseo de la tarde; el paciente presentó mareo leve al levantarse"
                  + " del banco (sin atención médica) y se registró presión arterial estable de"
                  + " 128/76 mmHg."
              : seed.summary();
      String tags = isDonManuel && isLatest ? "[\"paseo\",\"mareo\",\"tension\"]" : seed.tags();

      HandoverAudio audio =
          save(
              HandoverAudio.builder()
                  .elderly(elderly)
                  .caregiver(cg)
                  .audioUrl("pending://seed-handover/" + elderly.getId() + "/" + day)
                  .urlType(AudioUrlType.REMOTE)
                  .processingStatus(AudioProcessingStatus.COMPLETED)
                  .transcriptionText(transcription)
                  .summaryText(summary)
                  .extractedTags(tags)
                  .recordedAt(recordedUtc)
                  .build());

      VitalSign dayBp = bpByDay.get(day);
      DailyTask dayTask =
          isDonManuel && isLatest && yesterdayWalkTask != null
              ? yesterdayWalkTask
              : completedTaskByDay.get(day);
      LoggedDoseRef dayMed = medLogByDay.get(day);

      if (isDonManuel && isLatest) {
        Map<String, Object> incPayload = new LinkedHashMap<>();
        incPayload.put("type", "MEDICAL_SITUATION");
        incPayload.put("severity", "LOW");
        incPayload.put(
            "description", "Mareo leve al levantarse del banco durante el paseo por el parque");
        incPayload.put("requiresMedicalAttention", false);
        save(
            HandoverExtraction.builder()
                .handoverAudio(audio)
                .elderly(elderly)
                .type(HandoverExtractionType.INCIDENT)
                .status(HandoverExtractionStatus.PENDING_REVIEW)
                .payloadJson(toJson(incPayload))
                .sourceExcerpt("se ha mareado un poco al levantarse del banco")
                .confidence(0.96f)
                .build());
      } else if ((eIdx + d) % HANDOVERS.size() == 0) {
        Map<String, Object> incPayload = new LinkedHashMap<>();
        incPayload.put("type", "OTHER");
        incPayload.put("severity", "LOW");
        incPayload.put(
            "description", "Molestia leve puntual en rodilla al subir el escalón, sin inflamación");
        incPayload.put("requiresMedicalAttention", false);
        save(
            HandoverExtraction.builder()
                .handoverAudio(audio)
                .elderly(elderly)
                .type(HandoverExtractionType.INCIDENT)
                .status(
                    isLatest
                        ? HandoverExtractionStatus.PENDING_REVIEW
                        : HandoverExtractionStatus.DISMISSED)
                .payloadJson(toJson(incPayload))
                .sourceExcerpt("comentó una molestia leve en la rodilla al subir el escalón")
                .confidence(0.87f)
                .build());
      }

      if (dayBp != null) {
        Map<String, Object> vitalPayload = new LinkedHashMap<>();
        vitalPayload.put("vitalType", "BLOOD_PRESSURE");
        vitalPayload.put("valuePrimary", dayBp.getValuePrimary());
        vitalPayload.put("valueSecondary", dayBp.getValueSecondary());
        vitalPayload.put("unit", "mmHg");
        save(
            HandoverExtraction.builder()
                .handoverAudio(audio)
                .elderly(elderly)
                .type(HandoverExtractionType.VITAL_SIGN)
                .status(HandoverExtractionStatus.DUPLICATE)
                .payloadJson(toJson(vitalPayload))
                .matchedEntityId(dayBp.getId())
                .duplicateOfId(dayBp.getId())
                .sourceExcerpt(
                    "tensión arterial en "
                        + dayBp.getValuePrimary().intValue()
                        + " sobre "
                        + dayBp.getValueSecondary().intValue()
                        + " mmHg")
                .confidence(0.96f)
                .build());
      }

      if (dayTask != null) {
        Map<String, Object> taskPayload = new LinkedHashMap<>();
        taskPayload.put("dailyTaskId", dayTask.getId().toString());
        taskPayload.put("title", dayTask.getTitle());
        taskPayload.put("notes", "Completada durante el turno sin incidencias");
        save(
            HandoverExtraction.builder()
                .handoverAudio(audio)
                .elderly(elderly)
                .type(HandoverExtractionType.TASK)
                .status(HandoverExtractionStatus.CONFIRMED)
                .payloadJson(toJson(taskPayload))
                .matchedEntityId(dayTask.getId())
                .sourceExcerpt(dayTask.getTitle() + " realizada con normalidad")
                .confidence(0.95f)
                .build());
      }

      if (!(isDonManuel && isLatest) && dayMed != null) {
        Map<String, Object> medPayload = new LinkedHashMap<>();
        medPayload.put("prescriptionId", dayMed.presc().getId().toString());
        medPayload.put("medicationName", dayMed.med().getName());
        medPayload.put(
            "scheduledTime", dayMed.scheduledUtc().toInstant(ZoneOffset.UTC).toEpochMilli());
        medPayload.put(
            "outcome",
            dayMed.log().getStatus() == MedicationLogStatus.ADMINISTERED
                ? "ADMINISTERED"
                : "OMITTED");
        save(
            HandoverExtraction.builder()
                .handoverAudio(audio)
                .elderly(elderly)
                .type(HandoverExtractionType.MEDICATION_LOG)
                .status(
                    isLatest && eIdx % 3 == 0
                        ? HandoverExtractionStatus.PENDING_REVIEW
                        : HandoverExtractionStatus.DUPLICATE)
                .payloadJson(toJson(medPayload))
                .matchedEntityId(dayMed.presc().getId())
                .duplicateOfId(dayMed.log().getId())
                .sourceExcerpt("pauta de " + dayMed.med().getName() + " comentada en el relevo")
                .confidence(0.92f)
                .build());
      }
    }
  }

  private void seedCareShifts(
      Elderly elderly,
      boolean isDonManuel,
      User mainCaregiver,
      User secondCaregiver,
      User onceCaregiver,
      LocalDate today) {
    LocalDate start = today.minusDays(30);
    save(
        CareShift.builder()
            .elderly(elderly)
            .caregiver(mainCaregiver)
            .assignmentType(CareShiftAssignmentType.WEEKLY)
            .startDate(start)
            .weekDays("1,2,3,4,5")
            .startTime(LocalTime.of(8, 0))
            .endTime(LocalTime.of(18, 0))
            .notes("Turno habitual de lunes a viernes (mañana y tarde)")
            .build());
    save(
        CareShift.builder()
            .elderly(elderly)
            .caregiver(secondCaregiver)
            .assignmentType(CareShiftAssignmentType.WEEKLY)
            .startDate(start)
            .weekDays("6,7")
            .startTime(LocalTime.of(9, 0))
            .endTime(LocalTime.of(19, 0))
            .notes("Cobertura de fin de semana")
            .build());
    save(
        CareShift.builder()
            .elderly(elderly)
            .caregiver(onceCaregiver)
            .assignmentType(CareShiftAssignmentType.ONCE)
            .startDate(today.plusDays(1))
            .startTime(LocalTime.of(18, 0))
            .endTime(LocalTime.of(21, 30))
            .notes(
                isDonManuel
                    ? "Refuerzo nocturno familiar tras revisión médica"
                    : "Cobertura puntual de tarde por gestión familiar")
            .build());
  }

  private void seedVisits(
      Elderly elderly,
      ElderlySeed seed,
      int eIdx,
      boolean isDonManuel,
      User primaryCoord,
      User mainCaregiver,
      List<User> coordinators,
      LocalDate today) {
    if (isDonManuel) {
      save(
          Visit.builder()
              .elderly(elderly)
              .title("Control de enfermería")
              .professional("Marcos Vidal (Enfermero CAP)")
              .modality(VisitModality.HOME)
              .visitDate(today.minusDays(3))
              .startTime(LocalTime.of(10, 30))
              .endTime(LocalTime.of(11, 0))
              .location("Domicilio habitual")
              .attendee(mainCaregiver)
              .notes("Seguimiento de tensión arterial y revisión de herida leve en antebrazo.")
              .build());
      save(
          Visit.builder()
              .elderly(elderly)
              .title("Revisión de cardiología")
              .professional("Dr. Vicente Ferrer Llopis")
              .modality(VisitModality.EXTERNAL)
              .visitDate(today)
              .startTime(LocalTime.of(11, 30))
              .endTime(LocalTime.of(12, 15))
              .location("Centro de Salud Benimaclet")
              .attendee(primaryCoord)
              .notes(
                  "Llevar informe semanal PDF de easyCare con el registro de tensión de 30 días.")
              .build());
      save(
          Visit.builder()
              .elderly(elderly)
              .title("Sesión de fisioterapia")
              .professional("Elena Navarro (Fisioterapeuta)")
              .modality(VisitModality.HOME)
              .visitDate(today)
              .startTime(LocalTime.of(17, 0))
              .endTime(LocalTime.of(17, 45))
              .location("Domicilio habitual")
              .attendee(mainCaregiver)
              .notes("Ejercicios de movilidad articular, equilibrio y fortalecimiento de piernas.")
              .build());
      save(
          Visit.builder()
              .elderly(elderly)
              .title("Analítica de control trimestral")
              .professional("Servicio de Extracciones")
              .modality(VisitModality.EXTERNAL)
              .visitDate(today.plusDays(4))
              .startTime(LocalTime.of(8, 30))
              .endTime(LocalTime.of(9, 0))
              .location("Centro de Salud Benimaclet · Sala 2")
              .attendee(coordinators.get(8))
              .notes("Acudir en ayunas; llevar volante y tarjeta SIP.")
              .build());
      return;
    }

    VisitSeed vPast = VISIT_TEMPLATES.get(eIdx % VISIT_TEMPLATES.size());
    VisitSeed vToday = VISIT_TEMPLATES.get((eIdx + 1) % VISIT_TEMPLATES.size());
    VisitSeed vFuture = VISIT_TEMPLATES.get((eIdx + 2) % VISIT_TEMPLATES.size());

    saveVisitFromTemplate(elderly, seed, vPast, today.minusDays(2 + (eIdx % 5)), mainCaregiver);
    saveVisitFromTemplate(
        elderly,
        seed,
        vToday,
        today,
        vToday.modality() == VisitModality.EXTERNAL ? primaryCoord : mainCaregiver);
    saveVisitFromTemplate(elderly, seed, vFuture, today.plusDays(3 + (eIdx % 5)), primaryCoord);
  }

  private void saveVisitFromTemplate(
      Elderly elderly, ElderlySeed seed, VisitSeed tpl, LocalDate date, User attendee) {
    save(
        Visit.builder()
            .elderly(elderly)
            .title(tpl.title())
            .professional(
                "Médico de cabecera".equals(tpl.professional())
                    ? seed.doctorName()
                    : tpl.professional())
            .modality(tpl.modality())
            .visitDate(date)
            .startTime(tpl.startTime())
            .endTime(tpl.endTime())
            .location(tpl.modality() == VisitModality.HOME ? "Domicilio habitual" : tpl.location())
            .attendee(attendee)
            .notes(tpl.notes())
            .build());
  }

  private void seedTimeEntries(
      Elderly elderly,
      ElderlySeed seed,
      int eIdx,
      boolean isDonManuel,
      User mainCaregiver,
      User secondCaregiver,
      List<User> caregivers,
      Set<UUID> usedOpenCaregivers,
      LocalDate today) {
    for (int d = 8; d >= 1; d--) {
      LocalDate day = today.minusDays(d);
      boolean isWeekend =
          day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY;
      User cg = isWeekend ? secondCaregiver : mainCaregiver;
      LocalDateTime inUtc = madridToUtc(day, LocalTime.of(isWeekend ? 9 : 8, random.nextInt(7)));
      LocalDateTime outUtc =
          madridToUtc(day, LocalTime.of(isWeekend ? 19 : 18, random.nextInt(10)));
      boolean corrected = d == 5 && eIdx < 6;

      save(
          TimeEntry.builder()
              .elderly(elderly)
              .caregiver(cg)
              .clockInAt(inUtc)
              .clockOutAt(outUtc)
              .status(corrected ? TimeEntryStatus.CORRECTED : TimeEntryStatus.CLOSED)
              .correctedAt(corrected ? madridToUtc(day.plusDays(1), LocalTime.of(9, 15)) : null)
              .correctionReason(
                  corrected
                      ? "Olvido al fichar la salida tras el relevo; hora confirmada por la familia."
                      : null)
              .build());
    }

    if (seed.openClockInCaregiver() >= 0) {
      User openCg = caregivers.get(seed.openClockInCaregiver());
      if (usedOpenCaregivers.add(openCg.getId())) {
        save(
            TimeEntry.builder()
                .elderly(elderly)
                .caregiver(openCg)
                .clockInAt(madridToUtc(today, LocalTime.of(8, isDonManuel ? 0 : (eIdx % 3) * 5)))
                .status(TimeEntryStatus.OPEN)
                .build());
      }
    }
  }

  private void seedPantryItems(
      Elderly elderly, int eIdx, User coordinator, User mainCaregiver, LocalDate today) {
    LocalDate yesterday = today.minusDays(1);
    for (int p = 0; p < 6; p++) {
      PantrySeed item = PANTRY_CATALOG.get((eIdx * 2 + p) % PANTRY_CATALOG.size());
      boolean bought = p >= 4;
      User addedBy = p % 2 == 0 ? coordinator : mainCaregiver;
      User boughtBy = bought ? (p == 4 ? mainCaregiver : coordinator) : null;

      save(
          PantryItem.builder()
              .elderly(elderly)
              .name(item.name())
              .note(item.note())
              .quantity(new BigDecimal(item.quantity()))
              .unit(item.unit())
              .brand(item.brand())
              .status(bought ? PantryItemStatus.BOUGHT : PantryItemStatus.PENDING)
              .addedBy(addedBy)
              .boughtBy(boughtBy)
              .boughtAt(bought ? madridToUtc(yesterday, LocalTime.of(17, 10 + p * 8)) : null)
              .build());
    }
  }

  private void seedFamilyMessages(
      Elderly elderly,
      ElderlySeed seed,
      boolean isDonManuel,
      User primaryCoord,
      List<User> coordinators,
      List<User> circleFamilyUsers,
      List<User> activeCaregivers,
      LocalDate today,
      LocalDate yesterday,
      LocalDateTime nowUtc) {
    List<User> participants = new ArrayList<>(circleFamilyUsers);
    for (User cg : activeCaregivers) {
      if (!participants.contains(cg)) {
        participants.add(cg);
      }
    }

    User mainCaregiver = activeCaregivers.getFirst();
    LocalDate twoDaysAgo = today.minusDays(2);
    List<MessageDraft> drafts = new ArrayList<>();

    if (isDonManuel) {
      User diego = coordinators.get(8);
      User beatriz = coordinators.get(9);
      drafts.add(
          new MessageDraft(
              primaryCoord,
              madridToUtc(twoDaysAgo, LocalTime.of(18, 10)),
              "¡Hola equipo! He actualizado en easyCare la revisión de cardiología de papá para hoy a"
                  + " las 11:30. Iré yo con él.",
              true));
      drafts.add(
          new MessageDraft(
              beatriz,
              madridToUtc(twoDaysAgo, LocalTime.of(18, 24)),
              "Genial Ana, muchas gracias. Yo me encargo de llevar los yogures y el agua que faltan"
                  + " en la despensa.",
              true));
      drafts.add(
          new MessageDraft(
              diego,
              madridToUtc(yesterday, LocalTime.of(13, 15)),
              "Me acabo de pasar un ratito a ver a papá antes de comer, está súper animado."
                  + " ¡Gracias Carlos por tener todo al día!",
              true));
      drafts.add(
          new MessageDraft(
              mainCaregiver,
              madridToUtc(yesterday, LocalTime.of(19, 35)),
              "Buenas tardes familia. Ya os dejé subido el traspaso de voz con el resumen del paseo"
                  + " y la tensión (128/76 mmHg). Ha cenado toda la crema de verduras.",
              true));
      drafts.add(
          new MessageDraft(
              primaryCoord,
              madridToUtc(yesterday, LocalTime.of(19, 48)),
              "¡Mil gracias Carlos! He visto el resumen IA al instante. Mañana antes de ir al"
                  + " médico reviso el informe semanal en PDF.",
              true));
      drafts.add(
          new MessageDraft(
              mainCaregiver,
              minUtc(madridToUtc(today, LocalTime.of(8, 12)), nowUtc),
              "Buenos días a todos. Don Manuel ha descansado fenomenal; ya tiene el aseo hecho,"
                  + " Omeprazol y Enalapril tomados y constantes en 126/76 mmHg.",
              false));
      drafts.add(
          new MessageDraft(
              diego,
              minUtc(madridToUtc(today, LocalTime.of(8, 19)), nowUtc),
              "¡Qué tranquilidad leer esto! Esta tarde me paso tras la fisio para hacer el relevo"
                  + " con Carlos.",
              false));
    } else {
      drafts.add(
          new MessageDraft(
              primaryCoord,
              madridToUtc(twoDaysAgo, LocalTime.of(19, 0)),
              "Hola "
                  + mainCaregiver.getFirstName()
                  + ", ¿qué tal ha pasado el día "
                  + seed.firstName()
                  + "?",
              true));
      drafts.add(
          new MessageDraft(
              mainCaregiver,
              madridToUtc(twoDaysAgo, LocalTime.of(19, 14)),
              "Muy bien "
                  + primaryCoord.getFirstName()
                  + ", ha comido con apetito y toda la medicación está registrada en la app.",
              true));
      drafts.add(
          new MessageDraft(
              primaryCoord,
              madridToUtc(yesterday, LocalTime.of(17, 20)),
              "He añadido un par de productos a la lista de despensa y confirmado la próxima visita"
                  + " en el calendario.",
              true));
      drafts.add(
          new MessageDraft(
              mainCaregiver,
              minUtc(madridToUtc(today, LocalTime.of(8, 15)), nowUtc),
              "Buenos días "
                  + primaryCoord.getFirstName()
                  + ", "
                  + seed.firstName()
                  + " ha descansado bien y ya tiene las constantes y pauta matutina al día.",
              false));
    }

    for (MessageDraft draft : drafts) {
      FamilyMessage msg =
          save(
              FamilyMessage.builder()
                  .elderly(elderly)
                  .sender(draft.sender())
                  .body(draft.body())
                  .contentType("text")
                  .build());

      for (User reader : participants) {
        if (reader.getId().equals(draft.sender().getId())) {
          continue;
        }
        if (!draft.readByAll() && reader.getId().equals(primaryCoord.getId())) {
          continue;
        }
        save(
            FamilyMessageRead.builder()
                .message(msg)
                .user(reader)
                .elderly(elderly)
                .readAt(minUtc(draft.sentUtc().plusMinutes(4), nowUtc))
                .build());
      }
    }
  }

  // ---------------------------------------------------------------------------
  // Utilidades
  // ---------------------------------------------------------------------------

  private boolean routineOccursOn(Routine routine, LocalDate day) {
    return switch (routine.getRecurrence()) {
      case DAILY -> true;
      case WEEKLY -> {
        String wd = routine.getWeekDays();
        if (wd == null || wd.isBlank()) {
          yield false;
        }
        String isoDow = String.valueOf(day.getDayOfWeek().getValue());
        for (String part : wd.split(",")) {
          if (part.trim().equals(isoDow)) {
            yield true;
          }
        }
        yield false;
      }
      case CUSTOM -> {
        String sd = routine.getSpecificDates();
        if (sd == null || sd.isBlank()) {
          yield false;
        }
        String target = day.toString();
        for (String part : sd.split(",")) {
          if (part.trim().equals(target)) {
            yield true;
          }
        }
        yield false;
      }
      case MONTHLY ->
          Boolean.TRUE.equals(routine.getIsEndOfMonth())
              ? day.getDayOfMonth() == day.lengthOfMonth()
              : routine.getMonthDay() != null && day.getDayOfMonth() == routine.getMonthDay();
    };
  }

  private VitalSign vital(
      Elderly elderly,
      User caregiver,
      VitalSignType type,
      Float primary,
      Float secondary,
      String unit,
      LocalDateTime measuredAt) {
    return VitalSign.builder()
        .elderly(elderly)
        .caregiver(caregiver)
        .type(type)
        .valuePrimary(primary)
        .valueSecondary(secondary)
        .unit(unit)
        .measuredAt(measuredAt)
        .build();
  }

  private static LocalDateTime madridToUtc(LocalDate date, LocalTime time) {
    return madridToUtc(LocalDateTime.of(date, time));
  }

  private static LocalDateTime madridToUtc(LocalDateTime madridWall) {
    return madridWall
        .atZone(DoseScheduleCalculator.ZONE)
        .withZoneSameInstant(ZoneOffset.UTC)
        .toLocalDateTime();
  }

  private static LocalDateTime minUtc(LocalDateTime a, LocalDateTime b) {
    return a.isBefore(b) ? a : b;
  }

  private static boolean containsInt(int[] arr, int target) {
    for (int v : arr) {
      if (v == target) {
        return true;
      }
    }
    return false;
  }

  private static String normalizeVitalName(String raw) {
    String cleaned = MULTI_WHITESPACE.matcher(raw.trim()).replaceAll(" ");
    String decomposed = Normalizer.normalize(cleaned, Normalizer.Form.NFKD);
    return COMBINING_MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
  }

  private static String stripReasonPrefix(String reason) {
    if (reason == null || reason.isBlank()) {
      return null;
    }
    if (reason.startsWith("Omitido: ")) {
      return reason.substring("Omitido: ".length()).trim();
    }
    if (reason.startsWith("Rechazado: ")) {
      return reason.substring("Rechazado: ".length()).trim();
    }
    return reason.trim();
  }

  private static String incidentTypeLabel(IncidentType type) {
    return switch (type) {
      case FALL -> "Caída";
      case BEHAVIORAL_CHANGE -> "Alteración conductual";
      case MEDICAL_SITUATION -> "Urgencia médica";
      case OTHER -> "Otra";
    };
  }

  private String toJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Error serializando payload JSON en DatabaseSeeder", e);
    }
  }

  private float gauss(float mean, float stdDev, int decimals) {
    double value = mean + random.nextGaussian() * stdDev;
    double factor = Math.pow(10, decimals);
    return (float) (Math.round(value * factor) / factor);
  }

  private <T> T pick(List<T> items) {
    return items.get(random.nextInt(items.size()));
  }

  private <T> T save(T entity) {
    entityManager.persist(entity);
    counters.merge(entity.getClass().getSimpleName(), 1, Integer::sum);
    return entity;
  }
}
