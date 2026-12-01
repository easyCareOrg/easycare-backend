package com.oreodoble.easycare_backend.config;

import com.oreodoble.easycare_backend.model.CaregiverAssignment;
import com.oreodoble.easycare_backend.model.DailyTask;
import com.oreodoble.easycare_backend.model.Elderly;
import com.oreodoble.easycare_backend.model.HandoverAudio;
import com.oreodoble.easycare_backend.model.Incident;
import com.oreodoble.easycare_backend.model.LogEntry;
import com.oreodoble.easycare_backend.model.Medication;
import com.oreodoble.easycare_backend.model.MedicationLog;
import com.oreodoble.easycare_backend.model.PantryItem;
import com.oreodoble.easycare_backend.model.Prescription;
import com.oreodoble.easycare_backend.model.Routine;
import com.oreodoble.easycare_backend.model.User;
import com.oreodoble.easycare_backend.model.VitalSign;
import com.oreodoble.easycare_backend.model.enums.AssignmentStatus;
import com.oreodoble.easycare_backend.model.enums.AudioProcessingStatus;
import com.oreodoble.easycare_backend.model.enums.AudioUrlType;
import com.oreodoble.easycare_backend.model.enums.IncidentSeverity;
import com.oreodoble.easycare_backend.model.enums.IncidentType;
import com.oreodoble.easycare_backend.model.enums.MedicationFormat;
import com.oreodoble.easycare_backend.model.enums.MedicationLogStatus;
import com.oreodoble.easycare_backend.model.enums.PantryItemStatus;
import com.oreodoble.easycare_backend.model.enums.Role;
import com.oreodoble.easycare_backend.model.enums.RoutineRecurrence;
import com.oreodoble.easycare_backend.model.enums.TaskStatus;
import com.oreodoble.easycare_backend.model.enums.VitalSignType;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(0)
@RequiredArgsConstructor
public class DatabaseSeeder implements CommandLineRunner {

  /** Días de histórico para tomas, tareas y bitácora. */
  private static final int HISTORY_DAYS = 14;

  /** Días de histórico para constantes vitales. */
  private static final int VITALS_DAYS = 30;

  /** Días futuros con tareas pendientes. */
  private static final int FUTURE_DAYS = 3;

  /** Días de histórico de relevos de audio. */
  private static final int HANDOVER_DAYS = 7;

  /** Ventana (en días) en la que se generan incidencias. */
  private static final int INCIDENT_WINDOW_DAYS = 60;

  private static final String DEFAULT_PASSWORD = "password123";

  private final EntityManager entityManager;
  private final PasswordEncoder passwordEncoder;

  /** Semilla fija: los datos generados son reproducibles entre arranques. */
  private final Random random = new Random(42);

  private final Map<String, Integer> counters = new LinkedHashMap<>();

  // ---------------------------------------------------------------------------
  // Tipos auxiliares de catálogo
  // ---------------------------------------------------------------------------

  private record UserSeed(String firstName, String lastName, String email, String phone) {}

  private record ElderlySeed(
      String firstName,
      String lastName,
      LocalDate birthDate,
      String bloodType,
      String allergies,
      String sipNumber,
      String pathologies,
      String doctorName,
      String doctorPhone,
      int coordinator,
      int[] caregivers,
      int inactiveCaregiver,
      int[] medications,
      int[] routines) {}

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
      String title, String description, RoutineRecurrence recurrence, LocalTime time) {}

  private record IncidentSeed(
      IncidentType type,
      IncidentSeverity severity,
      boolean requiresMedicalAttention,
      boolean diabeticOnly,
      String description) {}

  private record HandoverSeed(String transcription, String tags) {}

  private record VitalBaseline(
      float systolic, float diastolic, float heartRate, float weight, float glucose) {}

  // ---------------------------------------------------------------------------
  // Catálogos
  // ---------------------------------------------------------------------------

  private static final List<UserSeed> COORDINATORS =
      List.of(
          new UserSeed("Ana", "García", "ana.coord@easycare.com", "612 345 781"),
          new UserSeed("Javier", "López", "javier.lopez@easycare.com", "634 120 958"),
          new UserSeed("Lucía", "Sánchez", "lucia.sanchez@easycare.com", "655 873 204"),
          new UserSeed("Miguel", "Romero", "miguel.romero@easycare.com", "678 214 390"),
          new UserSeed("Elena", "Navarro", "elena.navarro@easycare.com", "691 502 667"),
          new UserSeed("Pablo", "Torres", "pablo.torres@easycare.com", "622 948 135"),
          new UserSeed("Marta", "Ruiz", "marta.ruiz@easycare.com", "646 371 820"),
          new UserSeed("Sergio", "Molina", "sergio.molina@easycare.com", "609 785 412"));

  private static final List<UserSeed> CAREGIVERS =
      List.of(
          new UserSeed("Carlos", "Martínez", "carlos.care@easycare.com", "617 403 296"),
          new UserSeed("Laura", "Gómez", "laura.gomez@easycare.com", "628 559 074"),
          new UserSeed("David", "Hernández", "david.hernandez@easycare.com", "639 182 745"),
          new UserSeed("Sofía", "Díaz", "sofia.diaz@easycare.com", "650 674 318"),
          new UserSeed("Andrés", "Moreno", "andres.moreno@easycare.com", "661 230 859"),
          new UserSeed("Paula", "Jiménez", "paula.jimenez@easycare.com", "672 846 103"),
          new UserSeed("Raúl", "Álvarez", "raul.alvarez@easycare.com", "683 917 562"),
          new UserSeed("Cristina", "Muñoz", "cristina.munoz@easycare.com", "694 058 237"),
          new UserSeed("Iván", "Castro", "ivan.castro@easycare.com", "605 769 481"),
          new UserSeed("Nerea", "Ortega", "nerea.ortega@easycare.com", "616 320 974"),
          new UserSeed("Fátima", "El Amrani", "fatima.elamrani@easycare.com", "627 481 650"),
          new UserSeed("Rosa", "Vargas", "rosa.vargas@easycare.com", "638 905 126"));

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
              LocalTime.of(9, 0),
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
              "Tomar por la noche"),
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
              "Diluir en agua o zumo"),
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
              LocalTime.of(9, 0),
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
              "Tomar después de comer"),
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
              LocalTime.of(9, 0),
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
              LocalTime.of(10, 0),
              true,
              "Una ampolla a la semana"),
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
              "Puede causar mareo"),
          /* 21 */ new MedicationSeed(
              "Tamsulosina",
              "Tamsulosina 0,4mg",
              MedicationFormat.PILL,
              "1",
              "cápsula",
              24,
              LocalTime.of(13, 30),
              true,
              "Después de la comida"),
          /* 22 */ new MedicationSeed(
              "Movicol",
              "Macrogol 13,8g",
              MedicationFormat.LIQUID,
              "1",
              "sobre",
              24,
              LocalTime.of(9, 30),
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

  /** Índices de medicamentos que implican diabetes (Metformina, Lantus). */
  private static final List<Integer> DIABETES_MEDICATIONS = List.of(3, 6);

  private static final List<RoutineSeed> ROUTINES =
      List.of(
          /* 0 */ new RoutineSeed(
              "Aseo personal",
              "Ducha asistida, hidratación de la piel e higiene bucal",
              RoutineRecurrence.DAILY,
              LocalTime.of(8, 30)),
          /* 1 */ new RoutineSeed(
              "Paseo matutino",
              "Paseo de 30 minutos por el parque",
              RoutineRecurrence.DAILY,
              LocalTime.of(10, 30)),
          /* 2 */ new RoutineSeed(
              "Ejercicios de movilidad",
              "Tabla de ejercicios de brazos y piernas en sedestación",
              RoutineRecurrence.DAILY,
              LocalTime.of(11, 30)),
          /* 3 */ new RoutineSeed(
              "Comida supervisada",
              "Supervisar la ingesta. Dieta blanda y baja en sal",
              RoutineRecurrence.DAILY,
              LocalTime.of(13, 30)),
          /* 4 */ new RoutineSeed(
              "Siesta y cambio postural",
              "Acostar y cambiar de postura para prevenir úlceras",
              RoutineRecurrence.DAILY,
              LocalTime.of(15, 30)),
          /* 5 */ new RoutineSeed(
              "Control de hidratación",
              "Ofrecer al menos 1,5 L de agua repartidos durante el día",
              RoutineRecurrence.DAILY,
              LocalTime.of(16, 30)),
          /* 6 */ new RoutineSeed(
              "Estimulación cognitiva",
              "Sopas de letras, ejercicios de memoria y álbum de fotos familiares",
              RoutineRecurrence.DAILY,
              LocalTime.of(17, 0)),
          /* 7 */ new RoutineSeed(
              "Videollamada con la familia",
              "Ayudar a conectar la tablet para hablar con hijos y nietos",
              RoutineRecurrence.DAILY,
              LocalTime.of(19, 0)),
          /* 8 */ new RoutineSeed(
              "Cena ligera",
              "Cena temprana: crema de verduras y pescado",
              RoutineRecurrence.DAILY,
              LocalTime.of(20, 30)),
          /* 9 */ new RoutineSeed(
              "Baño completo y cuidado de pies",
              "Baño completo, corte de uñas e hidratación de pies",
              RoutineRecurrence.WEEKLY,
              LocalTime.of(10, 0)),
          /* 10 */ new RoutineSeed(
              "Fisioterapia a domicilio",
              "Sesión con el fisioterapeuta. Preparar espacio y ropa cómoda",
              RoutineRecurrence.WEEKLY,
              LocalTime.of(12, 0)),
          /* 11 */ new RoutineSeed(
              "Preparar pastillero semanal",
              "Rellenar el pastillero y revisar existencias de medicación",
              RoutineRecurrence.WEEKLY,
              LocalTime.of(20, 0)),
          /* 12 */ new RoutineSeed(
              "Centro de día",
              "Traslado y recogida del centro de día",
              RoutineRecurrence.CUSTOM,
              LocalTime.of(9, 30)),
          /* 13 */ new RoutineSeed(
              "Taller de musicoterapia",
              "Acompañar al taller de música del centro cívico",
              RoutineRecurrence.CUSTOM,
              LocalTime.of(17, 30)),
          /* 14 */ new RoutineSeed(
              "Control de glucemia capilar",
              "Medir glucosa antes del desayuno y anotar el valor",
              RoutineRecurrence.DAILY,
              LocalTime.of(8, 0)));

  private static final List<ElderlySeed> ELDERLY =
      List.of(
          new ElderlySeed(
              "Don Manuel",
              "García",
              LocalDate.of(1945, 5, 20),
              "O+",
              "Penicilina",
              "10458327",
              "Hipertensión arterial, Dislipemia, Cardiopatía isquémica",
              "Dr. Vicente Ferrer Llopis",
              "963 412 578",
              0,
              new int[] {0, 1},
              6,
              new int[] {0, 2, 4, 11},
              new int[] {0, 1, 3, 6, 8, 9}),
          new ElderlySeed(
              "Carmen",
              "García",
              LocalDate.of(1947, 11, 2),
              "A+",
              null,
              "11873462",
              "Hipotiroidismo, Glaucoma, Osteoporosis",
              "Dra. Amparo Soler Martí",
              "961 275 340",
              0,
              new int[] {0, 3},
              -1,
              new int[] {1, 13, 9, 16},
              new int[] {0, 2, 5, 7, 13}),
          new ElderlySeed(
              "Josefa",
              "López",
              LocalDate.of(1938, 3, 14),
              "B+",
              "Ácido acetilsalicílico",
              "9346215",
              "Enfermedad de Alzheimer, Insomnio",
              "Dr. Joaquín Benlloch Pastor",
              "963 908 124",
              1,
              new int[] {1, 2, 11},
              4,
              new int[] {12, 19, 7, 8},
              new int[] {0, 3, 4, 6, 7, 12, 11}),
          new ElderlySeed(
              "Antonio",
              "Sánchez",
              LocalDate.of(1941, 8, 30),
              "A-",
              "Sulfamidas",
              "12604938",
              "Diabetes tipo 2, Hipertensión arterial, Dislipemia",
              "Dra. Inmaculada Roig Sanchis",
              "962 154 687",
              2,
              new int[] {2, 4},
              -1,
              new int[] {3, 6, 4, 2},
              new int[] {14, 0, 1, 3, 10, 8}),
          new ElderlySeed(
              "Dolores",
              "Romero",
              LocalDate.of(1936, 12, 5),
              "O-",
              "Látex, marisco",
              "8720519",
              "Fibrilación auricular, Insuficiencia cardíaca",
              "Dr. Salvador Climent Vidal",
              "965 237 801",
              3,
              new int[] {3, 5},
              7,
              new int[] {5, 10, 18, 1},
              new int[] {0, 4, 5, 9, 11}),
          new ElderlySeed(
              "Francisco",
              "Navarro",
              LocalDate.of(1943, 2, 18),
              "AB+",
              null,
              "10937284",
              "Hiperplasia benigna de próstata, Neuropatía periférica",
              "Dra. Rosario Peris Gil",
              "961 846 293",
              4,
              new int[] {4, 6},
              -1,
              new int[] {20, 15, 21, 22},
              new int[] {1, 2, 10, 6, 7}),
          new ElderlySeed(
              "Pilar",
              "Torres",
              LocalDate.of(1939, 7, 9),
              "A+",
              "Ibuprofeno",
              "9152736",
              "Enfermedad de Alzheimer, Depresión",
              "Dr. Vicente Ferrer Llopis",
              "963 412 578",
              5,
              new int[] {5, 7, 8},
              -1,
              new int[] {12, 14, 1, 8},
              new int[] {0, 6, 12, 13, 3}),
          new ElderlySeed(
              "José",
              "Ruiz",
              LocalDate.of(1944, 10, 25),
              "O+",
              null,
              "11208574",
              "Hipertensión arterial, Diabetes tipo 2, Insuficiencia cardíaca",
              "Dra. Elena Mompó Ribera",
              "964 529 316",
              6,
              new int[] {6, 9},
              2,
              new int[] {2, 3, 10, 11, 4},
              new int[] {14, 1, 3, 5, 8}),
          new ElderlySeed(
              "Teresa",
              "Molina",
              LocalDate.of(1933, 4, 1),
              "B-",
              "Penicilina, yodo",
              "7814603",
              "Artrosis de rodilla, Trombosis venosa profunda",
              "Dr. Ricardo Tormo Esteve",
              "966 380 452",
              7,
              new int[] {7, 10},
              -1,
              new int[] {17, 0, 1, 23},
              new int[] {0, 4, 5, 9, 11}),
          new ElderlySeed(
              "Ramón",
              "López",
              LocalDate.of(1940, 9, 12),
              "A+",
              null,
              "10573291",
              "Fibrilación auricular, Hiperplasia benigna de próstata",
              "Dr. Joaquín Benlloch Pastor",
              "963 908 124",
              1,
              new int[] {8, 11},
              -1,
              new int[] {18, 5, 10, 21},
              new int[] {1, 2, 7, 10}),
          new ElderlySeed(
              "Concepción",
              "Sánchez",
              LocalDate.of(1935, 6, 21),
              "O+",
              "Codeína",
              "8467120",
              "Hipotiroidismo, Glaucoma, Ansiedad",
              "Dra. Amparo Soler Martí",
              "961 275 340",
              2,
              new int[] {9, 10},
              0,
              new int[] {13, 7, 9, 8},
              new int[] {0, 3, 6, 9}),
          new ElderlySeed(
              "Luis",
              "Romero",
              LocalDate.of(1946, 1, 30),
              "A-",
              null,
              "12391846",
              "Diabetes tipo 2, Hipertensión arterial",
              "Dr. Salvador Climent Vidal",
              "965 237 801",
              3,
              new int[] {10, 11},
              -1,
              new int[] {3, 4, 2, 14},
              new int[] {14, 1, 2, 7, 8}),
          new ElderlySeed(
              "Mercedes",
              "Navarro",
              LocalDate.of(1942, 5, 17),
              "B+",
              "Metamizol",
              "9685043",
              "Demencia mixta, Osteoporosis",
              "Dra. Rosario Peris Gil",
              "961 846 293",
              4,
              new int[] {11, 1},
              -1,
              new int[] {12, 19, 1, 16},
              new int[] {0, 4, 6, 12}),
          new ElderlySeed(
              "Ángel",
              "Torres",
              LocalDate.of(1937, 12, 24),
              "O-",
              null,
              // Sin SIP, patologías ni médico: sirve para probar "No indicado".
              null,
              null,
              null,
              null,
              5,
              new int[] {0, 8},
              5,
              new int[] {6, 3, 4, 17},
              new int[] {14, 0, 3, 10, 11}),
          new ElderlySeed(
              "Isabel",
              "Ruiz",
              LocalDate.of(1948, 8, 8),
              "AB-",
              "Lactosa",
              "11746059",
              "Depresión, Hipotiroidismo, Fibromialgia",
              "Dra. Elena Mompó Ribera",
              "964 529 316",
              6,
              new int[] {2, 9},
              -1,
              new int[] {14, 13, 20, 0},
              new int[] {1, 2, 5, 7, 13}));

  private static final List<IncidentSeed> INCIDENTS =
      List.of(
          new IncidentSeed(
              IncidentType.FALL,
              IncidentSeverity.HIGH,
              true,
              false,
              "Caída en el baño al salir de la ducha. Hematoma en cadera izquierda; se traslada a"
                  + " urgencias para radiografía."),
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
              "Se sienta de golpe en el suelo al intentar levantarse del sofá. Sin golpe ni"
                  + " dolor."),
          new IncidentSeed(
              IncidentType.BEHAVIORAL_CHANGE,
              IncidentSeverity.MEDIUM,
              false,
              false,
              "Episodio de desorientación al atardecer, no reconoce la casa. Se calma tras 40"
                  + " minutos con música."),
          new IncidentSeed(
              IncidentType.BEHAVIORAL_CHANGE,
              IncidentSeverity.LOW,
              false,
              false,
              "Más irritable de lo habitual. Rechaza la comida del mediodía."),
          new IncidentSeed(
              IncidentType.BEHAVIORAL_CHANGE,
              IncidentSeverity.HIGH,
              true,
              false,
              "Agitación nocturna intensa con intento de salir de casa a las 3:00. Se avisa al"
                  + " médico de guardia."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.CRITICAL,
              true,
              false,
              "Dolor torácico opresivo y sudoración. Se llama al 112 y se traslada al hospital."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.HIGH,
              true,
              false,
              "Fiebre de 38,7 ºC y tos productiva. Se contacta con el centro de salud."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.MEDIUM,
              false,
              true,
              "Hipoglucemia leve (62 mg/dl) antes de la comida. Se administra zumo y se recupera"
                  + " en 15 minutos."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.MEDIUM,
              true,
              false,
              "Tensión arterial elevada (175/100) mantenida durante la mañana. Se consulta con"
                  + " enfermería."),
          new IncidentSeed(
              IncidentType.MEDICAL_SITUATION,
              IncidentSeverity.LOW,
              false,
              false,
              "Pequeña herida en el antebrazo por roce con el andador. Se cura y se cubre."),
          new IncidentSeed(
              IncidentType.OTHER,
              IncidentSeverity.LOW,
              false,
              false,
              "Sin existencias de pañales. Se avisa a la familia para reponer."),
          new IncidentSeed(
              IncidentType.OTHER,
              IncidentSeverity.MEDIUM,
              false,
              false,
              "Corte de luz durante 2 horas; la cama articulada no funcionaba. Sin"
                  + " consecuencias."),
          new IncidentSeed(
              IncidentType.OTHER,
              IncidentSeverity.LOW,
              false,
              false,
              "Visita inesperada de un vecino que deja nervioso al usuario durante la tarde."));

  /** Categoría en la posición 0 y posibles notas en el resto. */
  private static final String[][] LOG_ENTRIES = {
    {
      "Alimentación",
      "Ha comido todo el primer plato y la mitad del segundo.",
      "Desayuno completo: café con leche y tostada con aceite.",
      "Poco apetito, solo ha tomado el yogur.",
      "Ha bebido bien durante toda la tarde.",
      "Rechaza la cena, dice que no tiene hambre."
    },
    {
      "Sueño",
      "Ha dormido del tirón, unas 8 horas.",
      "Se ha despertado dos veces para ir al baño.",
      "Noche inquieta, ha estado hablando en sueños.",
      "Siesta de una hora tras la comida."
    },
    {
      "Estado de ánimo",
      "Muy animado, ha contado anécdotas de su juventud.",
      "Algo triste porque hoy no ha venido la familia.",
      "Tranquilo y colaborador durante todo el turno.",
      "Se muestra apático y poco hablador."
    },
    {
      "Higiene",
      "Ducha asistida sin incidencias.",
      "Se ha cambiado la ropa de cama.",
      "Piel bien hidratada, sin rojeces en zonas de apoyo.",
      "Ha rechazado el aseo de la mañana; se pospone a la tarde."
    },
    {
      "Deposiciones",
      "Deposición normal por la mañana.",
      "Lleva dos días sin hacer de vientre.",
      "Deposición blanda, se vigila hidratación.",
      "Orina con normalidad."
    },
    {
      "Actividad",
      "Paseo de 20 minutos con andador.",
      "Ha hecho los ejercicios de movilidad.",
      "Ha completado una sopa de letras.",
      "Ha preferido quedarse sentado viendo la tele."
    },
    {
      "Visitas",
      "Visita de su hija por la tarde.",
      "Han venido los nietos a merendar.",
      "Visita de la enfermera del centro de salud.",
      "Llamada larga con su hermano."
    }
  };

  private static final List<HandoverSeed> HANDOVERS =
      List.of(
          new HandoverSeed(
              "Turno tranquilo. Ha comido bien y ha dado un paseo corto. Toda la medicación"
                  + " tomada. Ojo, que ha comentado algo de dolor en la rodilla.",
              "[\"alimentacion\",\"paseo\",\"medicacion\",\"dolor\"]"),
          new HandoverSeed(
              "Hoy ha estado algo desorientado por la tarde. Se ha calmado con música. Cena"
                  + " escasa. Conviene vigilar la hidratación mañana.",
              "[\"desorientacion\",\"musica\",\"hidratacion\"]"),
          new HandoverSeed(
              "Ha venido la familia y ha estado muy contento. Tensión un poco alta esta mañana,"
                  + " la he vuelto a tomar y estaba bien.",
              "[\"visita\",\"tension\",\"animo\"]"),
          new HandoverSeed(
              "Ha rechazado la pastilla de la noche, dice que le sienta mal. Lo he anotado como"
                  + " rechazada. Mañana habría que comentarlo con el médico.",
              "[\"medicacion\",\"rechazo\",\"medico\"]"),
          new HandoverSeed(
              "Noche anterior mal dormida, ha hecho siesta larga. Deposición normal. Quedan pocos"
                  + " pañales en el armario.",
              "[\"sueño\",\"deposiciones\",\"material\"]"),
          new HandoverSeed(
              "Fisioterapia hecha, ha colaborado muy bien. Le duele un poco el hombro después."
                  + " He aplicado frío.",
              "[\"fisioterapia\",\"dolor\",\"hombro\"]"),
          new HandoverSeed(
              "Glucosa algo alta antes de cenar. He revisado la dieta y ha tomado la insulina a"
                  + " su hora.",
              "[\"glucosa\",\"insulina\",\"dieta\"]"),
          new HandoverSeed(
              "Sin incidencias. Aseo completo, comidas completas y buen ánimo durante todo el"
                  + " turno.",
              "[\"sin_incidencias\",\"aseo\",\"animo\"]"));

  private static final List<String> SKIP_REASONS =
      List.of(
          "Lluvia intensa, se pospone",
          "Estaba dormido y no se le quiso despertar",
          "Se negó a realizar la actividad",
          "Cansancio tras mala noche",
          "Visita médica a la misma hora",
          "Malestar general");

  private static final List<String> COMPLETION_NOTES =
      List.of(
          "Sin incidencias",
          "Realizado con buena disposición",
          "Le ha costado un poco más de lo habitual",
          "Muy colaborador",
          "Necesitó ayuda extra");

  private static final List<String> MISSED_REASONS =
      List.of(
          "Estaba dormido a la hora de la toma",
          "Fuera de casa en consulta médica",
          "Sin existencias en casa",
          "Olvido durante el cambio de turno");

  private static final List<String> REFUSED_REASONS =
      List.of(
          "Dice que le sienta mal al estómago",
          "Se niega a tomarla sin motivo aparente",
          "Náuseas en el momento de la toma",
          "Agitación, no fue posible administrar");

  private static final List<String> ISOLATED_TASKS =
      List.of(
          "Cita con el médico de cabecera a las 10:30",
          "Recoger recetas en la farmacia",
          "Análisis de sangre en ayunas en el centro de salud",
          "Control de INR en enfermería",
          "Revisión con el oftalmólogo",
          "Comprar crema hidratante y pañales",
          "Renovar la tarjeta sanitaria",
          "Cita con el podólogo");

  // ---------------------------------------------------------------------------
  // Ejecución
  // ---------------------------------------------------------------------------

  @Override
  @Transactional
  public void run(String... args) {
    applyLegacyDataMigrations();

    Long count =
        entityManager.createQuery("SELECT COUNT(u) FROM User u", Long.class).getSingleResult();
    if (count > 0) {
      System.out.println("La base de datos ya tiene datos. Omitiendo seeder.");
      return;
    }

    System.out.println("Iniciando inyección de datos de prueba (Seed)...");

    LocalDateTime now = LocalDateTime.now();
    LocalDate today = now.toLocalDate();

    // BCrypt es costoso: se codifica una única vez y se reutiliza el hash.
    String passwordHash = passwordEncoder.encode(DEFAULT_PASSWORD);

    List<User> coordinators = new ArrayList<>();
    for (UserSeed seed : COORDINATORS) {
      coordinators.add(createUser(seed, Role.FAMILY_COORDINATOR, passwordHash));
    }

    List<User> caregivers = new ArrayList<>();
    for (UserSeed seed : CAREGIVERS) {
      caregivers.add(createUser(seed, Role.CAREGIVER, passwordHash));
    }

    for (ElderlySeed seed : ELDERLY) {
      seedElderly(seed, coordinators, caregivers, now, today);
    }

    System.out.println("Datos de prueba insertados con éxito:");
    counters.forEach((entity, total) -> System.out.printf("  - %-20s %d%n", entity, total));
    System.out.println("Contraseña de todos los usuarios: " + DEFAULT_PASSWORD);
  }

  private void applyLegacyDataMigrations() {
    try {
      // Rutinas antiguas: empiezan el día de su creación y no tienen fin.
      entityManager
          .createNativeQuery(
              "UPDATE routines SET start_date = CAST(created_at AS date) "
                  + "WHERE start_date IS NULL AND recurrence <> 'CUSTOM'")
          .executeUpdate();

      // WEEKLY antiguas sin días: el día de la semana de su creación (ISO 1 = lunes).
      entityManager
          .createNativeQuery(
              "UPDATE routines SET week_days = CAST(EXTRACT(ISODOW FROM created_at) AS text) "
                  + "WHERE recurrence = 'WEEKLY' AND (week_days IS NULL OR week_days = '')")
          .executeUpdate();

      // CUSTOM antiguas sin fechas: la fecha de su creación.
      entityManager
          .createNativeQuery(
              "UPDATE routines SET specific_dates = to_char(created_at, 'YYYY-MM-DD') "
                  + "WHERE recurrence = 'CUSTOM' AND (specific_dates IS NULL OR specific_dates = '')")
          .executeUpdate();

      // Tareas antiguas: copia del título de su rutina.
      entityManager
          .createNativeQuery(
              "UPDATE daily_tasks SET title = ("
                  + "  SELECT r.title FROM routines r WHERE r.id = daily_tasks.routine_id"
                  + ") WHERE title IS NULL AND routine_id IS NOT NULL")
          .executeUpdate();
    } catch (Exception e) {
      System.out.println("Migración de datos legados omitida o no requerida: " + e.getMessage());
    }
  }

  private void seedElderly(
      ElderlySeed seed,
      List<User> coordinators,
      List<User> caregivers,
      LocalDateTime now,
      LocalDate today) {

    Elderly elderly =
        save(
            Elderly.builder()
                .familyCoordinator(coordinators.get(seed.coordinator()))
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

    // Asignaciones de cuidadores
    List<User> activeCaregivers = new ArrayList<>();
    for (int idx : seed.caregivers()) {
      User caregiver = caregivers.get(idx);
      activeCaregivers.add(caregiver);
      save(
          CaregiverAssignment.builder()
              .elderly(elderly)
              .caregiver(caregiver)
              .status(AssignmentStatus.ACTIVE)
              .build());
    }
    if (seed.inactiveCaregiver() >= 0) {
      save(
          CaregiverAssignment.builder()
              .elderly(elderly)
              .caregiver(caregivers.get(seed.inactiveCaregiver()))
              .status(AssignmentStatus.INACTIVE)
              .build());
    }

    boolean diabetic = false;
    for (int idx : seed.medications()) {
      if (DIABETES_MEDICATIONS.contains(idx)) {
        diabetic = true;
      }
    }

    // Medicación, prescripciones e histórico de tomas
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
        startDate = today.minusDays(60 + random.nextInt(700));
        endDate = null;
      } else {
        startDate = today.minusDays(3 + random.nextInt(8));
        endDate = startDate.plusDays(7 + random.nextInt(14));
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

      seedMedicationLogs(prescription, activeCaregivers, now);
    }

    // Rutinas y tareas diarias
    for (int idx : seed.routines()) {
      RoutineSeed routineSeed = ROUTINES.get(idx);
      Routine.RoutineBuilder routineBuilder =
          Routine.builder()
              .elderly(elderly)
              .title(routineSeed.title())
              .description(routineSeed.description())
              .recurrence(routineSeed.recurrence())
              .scheduledTime(routineSeed.time())
              .startDate(today.minusDays(HISTORY_DAYS));

      if (routineSeed.recurrence() == RoutineRecurrence.WEEKLY) {
        routineBuilder.weekDays(String.valueOf((idx % 7) + 1));
      }

      Routine routine = save(routineBuilder.build());

      seedDailyTasks(elderly, routine, idx, activeCaregivers, now, today);
    }
    seedIsolatedTasks(elderly, activeCaregivers, today);

    // Registros clínicos y de seguimiento
    seedVitalSigns(elderly, activeCaregivers, diabetic, now, today);
    seedIncidents(elderly, activeCaregivers, diabetic, now);
    seedLogEntries(elderly, activeCaregivers, now, today);
    seedHandovers(elderly, activeCaregivers, now, today);
    seedPantryItems(elderly, activeCaregivers, now);
  }

  private void seedPantryItems(Elderly elderly, List<User> caregivers, LocalDateTime now) {
    User coordinator = elderly.getFamilyCoordinator();
    User buyer = caregivers.isEmpty() ? coordinator : caregivers.getFirst();
    save(
        PantryItem.builder()
            .elderly(elderly)
            .name("Pañales")
            .note("Talla M, los de noche")
            .quantity(new BigDecimal("2"))
            .unit("package")
            .brand("Dodot")
            .status(PantryItemStatus.PENDING)
            .addedBy(coordinator)
            .build());
    save(
        PantryItem.builder()
            .elderly(elderly)
            .name("Leche sin lactosa")
            .quantity(new BigDecimal("6"))
            .unit("bottle")
            .status(PantryItemStatus.PENDING)
            .addedBy(buyer)
            .build());
    save(
        PantryItem.builder()
            .elderly(elderly)
            .name("Yogures naturales")
            .quantity(new BigDecimal("1.5"))
            .unit("kg")
            .status(PantryItemStatus.BOUGHT)
            .addedBy(coordinator)
            .boughtBy(buyer)
            .boughtAt(now.minusDays(1))
            .build());
  }

  // ---------------------------------------------------------------------------
  // Generadores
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

  private void seedMedicationLogs(
      Prescription prescription, List<User> caregivers, LocalDateTime now) {
    LocalDate today = now.toLocalDate();
    int frequency = prescription.getFrequencyHours();
    int dosesPerDay = Math.max(1, 24 / frequency);

    LocalDate from = today.minusDays(HISTORY_DAYS);
    if (prescription.getStartDate().isAfter(from)) {
      from = prescription.getStartDate();
    }

    for (LocalDate day = from; !day.isAfter(today); day = day.plusDays(1)) {
      if (prescription.getEndDate() != null && day.isAfter(prescription.getEndDate())) {
        break;
      }
      // Pautas de más de 24h (p. ej. semanal): solo los días que tocan
      if (frequency > 24
          && ChronoUnit.DAYS.between(prescription.getStartDate(), day) % (frequency / 24) != 0) {
        continue;
      }

      for (int dose = 0; dose < dosesPerDay; dose++) {
        LocalDateTime scheduled =
            day.atTime(prescription.getIntakeTime()).plusHours((long) dose * frequency);
        if (!scheduled.toLocalDate().equals(day) || scheduled.isAfter(now)) {
          continue;
        }

        MedicationLog.MedicationLogBuilder log =
            MedicationLog.builder()
                .prescription(prescription)
                .elderly(prescription.getElderly())
                .medication(prescription.getMedication())
                .doseAmount(prescription.getDoseAmount())
                .doseUnit(prescription.getDoseUnit())
                .caregiver(pick(caregivers))
                .scheduledTime(scheduled);

        double roll = random.nextDouble();
        if (roll < 0.88) {
          log.status(MedicationLogStatus.ADMINISTERED)
              .administeredAt(scheduled.plusMinutes(random.nextInt(25)));
        } else if (roll < 0.95) {
          log.status(MedicationLogStatus.NOT_ADMINISTERED).exceptionReason(pick(MISSED_REASONS));
        } else {
          log.status(MedicationLogStatus.NOT_ADMINISTERED).exceptionReason(pick(REFUSED_REASONS));
        }
        save(log.build());
      }
    }
  }

  private void seedDailyTasks(
      Elderly elderly,
      Routine routine,
      int routineIndex,
      List<User> caregivers,
      LocalDateTime now,
      LocalDate today) {

    for (int offset = -HISTORY_DAYS; offset <= FUTURE_DAYS; offset++) {
      LocalDate day = today.plusDays(offset);
      if (!occursOn(routine.getRecurrence(), day, routineIndex)) {
        continue;
      }

      LocalDateTime when = day.atTime(routine.getScheduledTime());
      DailyTask.DailyTaskBuilder task =
          DailyTask.builder()
              .elderly(elderly)
              .routine(routine)
              .title(routine.getTitle())
              .scheduledDate(day);

      if (when.isBefore(now)) {
        task.caregiver(pick(caregivers));
        if (random.nextDouble() < 0.87) {
          task.status(TaskStatus.COMPLETED)
              .completedAt(when.plusMinutes(random.nextInt(45)))
              .notes(random.nextBoolean() ? pick(COMPLETION_NOTES) : null);
        } else {
          task.status(TaskStatus.SKIPPED).notes(pick(SKIP_REASONS));
        }
      } else {
        task.status(TaskStatus.PENDING);
      }
      save(task.build());
    }
  }

  /** Tareas puntuales sin rutina asociada (citas, recados...). */
  private void seedIsolatedTasks(Elderly elderly, List<User> caregivers, LocalDate today) {
    // Una ya realizada en el pasado
    LocalDate pastDay = today.minusDays(1 + random.nextInt(HISTORY_DAYS));
    String pastTask = pick(ISOLATED_TASKS);
    save(
        DailyTask.builder()
            .elderly(elderly)
            .caregiver(pick(caregivers))
            .title(pastTask)
            .scheduledDate(pastDay)
            .status(TaskStatus.COMPLETED)
            .completedAt(pastDay.atTime(10 + random.nextInt(8), random.nextInt(60)))
            .notes(pastTask)
            .build());

    // Dos pendientes en los próximos días
    for (int i = 0; i < 2; i++) {
      String pendingTask = pick(ISOLATED_TASKS);
      save(
          DailyTask.builder()
              .elderly(elderly)
              .title(pendingTask)
              .scheduledDate(today.plusDays(1 + random.nextInt(10)))
              .status(TaskStatus.PENDING)
              .notes(pendingTask)
              .build());
    }
  }

  private void seedVitalSigns(
      Elderly elderly,
      List<User> caregivers,
      boolean diabetic,
      LocalDateTime now,
      LocalDate today) {

    VitalBaseline base =
        new VitalBaseline(
            120 + random.nextInt(25),
            70 + random.nextInt(15),
            62 + random.nextInt(18),
            55 + random.nextInt(30),
            diabetic ? 130 + random.nextInt(30) : 90 + random.nextInt(15));

    for (int d = 0; d < VITALS_DAYS; d++) {
      LocalDate day = today.minusDays(d);
      LocalDateTime morning = day.atTime(9, random.nextInt(30));
      if (morning.isAfter(now)) {
        continue;
      }
      User caregiver = pick(caregivers);

      save(
          vital(
              elderly,
              caregiver,
              VitalSignType.BLOOD_PRESSURE,
              gauss(base.systolic(), 8, 0),
              gauss(base.diastolic(), 5, 0),
              "mmHg",
              morning));

      save(
          vital(
              elderly,
              caregiver,
              VitalSignType.HEART_RATE,
              gauss(base.heartRate(), 6, 0),
              null,
              "lpm",
              morning.plusMinutes(1)));

      float temperature =
          random.nextDouble() < 0.05 ? gauss(37.9f, 0.3f, 1) : gauss(36.4f, 0.25f, 1);
      save(
          vital(
              elderly,
              caregiver,
              VitalSignType.TEMPERATURE,
              temperature,
              null,
              "ºC",
              morning.plusMinutes(2)));

      if (d % 2 == 0) {
        save(
            vital(
                elderly,
                caregiver,
                VitalSignType.OXYGEN_SATURATION,
                Math.min(100f, gauss(96f, 1.5f, 0)),
                null,
                "%",
                morning.plusMinutes(3)));
      }

      if (diabetic) {
        save(
            vital(
                elderly,
                caregiver,
                VitalSignType.GLUCOSE,
                gauss(base.glucose(), 20, 0),
                null,
                "mg/dl",
                day.atTime(7, 45)));
        LocalDateTime evening = day.atTime(20, 15);
        if (evening.isBefore(now)) {
          save(
              vital(
                  elderly,
                  caregiver,
                  VitalSignType.GLUCOSE,
                  gauss(base.glucose() + 25, 25, 0),
                  null,
                  "mg/dl",
                  evening));
        }
      }

      if (d % 7 == 0) {
        save(
            vital(
                elderly,
                caregiver,
                VitalSignType.WEIGHT,
                gauss(base.weight(), 0.4f, 1),
                null,
                "kg",
                morning.plusMinutes(5)));
      }
    }
  }

  private void seedIncidents(
      Elderly elderly, List<User> caregivers, boolean diabetic, LocalDateTime now) {
    List<IncidentSeed> candidates =
        INCIDENTS.stream().filter(i -> diabetic || !i.diabeticOnly()).toList();

    int total = 1 + random.nextInt(4);
    for (int i = 0; i < total; i++) {
      IncidentSeed seed = pick(candidates);
      LocalDateTime occurredAt =
          now.minusDays(random.nextInt(INCIDENT_WINDOW_DAYS))
              .minusHours(random.nextInt(24))
              .minusMinutes(random.nextInt(60));
      save(
          Incident.builder()
              .elderly(elderly)
              .caregiver(pick(caregivers))
              .severity(seed.severity())
              .type(seed.type())
              .description(seed.description())
              .occurredAt(occurredAt)
              .requiresMedicalAttention(seed.requiresMedicalAttention())
              .build());
    }
  }

  private void seedLogEntries(
      Elderly elderly, List<User> caregivers, LocalDateTime now, LocalDate today) {
    for (int d = 0; d < HISTORY_DAYS; d++) {
      LocalDate day = today.minusDays(d);
      int entries = 2 + random.nextInt(3);
      for (int i = 0; i < entries; i++) {
        LocalDateTime recordedAt = day.atTime(8 + random.nextInt(14), random.nextInt(60));
        if (recordedAt.isAfter(now)) {
          continue;
        }
        String[] category = LOG_ENTRIES[random.nextInt(LOG_ENTRIES.length)];
        String note = category[1 + random.nextInt(category.length - 1)];
        String transcript =
            random.nextDouble() < 0.3
                ? "Vale, apunto que " + Character.toLowerCase(note.charAt(0)) + note.substring(1)
                : null;

        save(
            LogEntry.builder()
                .elderly(elderly)
                .caregiver(pick(caregivers))
                .category(category[0])
                .notes(note)
                .rawAudioTranscript(transcript)
                .recordedAt(recordedAt)
                .build());
      }
    }
  }

  private void seedHandovers(
      Elderly elderly, List<User> caregivers, LocalDateTime now, LocalDate today) {
    for (int d = 0; d < HANDOVER_DAYS; d++) {
      LocalDate day = today.minusDays(d);
      LocalDateTime recordedAt = day.atTime(21, random.nextInt(45));
      if (recordedAt.isAfter(now)) {
        continue;
      }
      HandoverSeed seed = pick(HANDOVERS);
      save(
          HandoverAudio.builder()
              .elderly(elderly)
              .caregiver(pick(caregivers))
              .audioUrl("pending://seed-handover/" + elderly.getId() + "/" + day)
              .urlType(AudioUrlType.REMOTE)
              .processingStatus(AudioProcessingStatus.COMPLETED)
              .transcriptionText(seed.transcription())
              .extractedTags(seed.tags())
              .recordedAt(recordedAt)
              .build());
    }
  }

  // ---------------------------------------------------------------------------
  // Utilidades
  // ---------------------------------------------------------------------------

  private boolean occursOn(RoutineRecurrence recurrence, LocalDate day, int routineIndex) {
    return switch (recurrence) {
      case DAILY -> true;
        // Cada rutina semanal cae en un día distinto de la semana
      case WEEKLY -> day.getDayOfWeek().getValue() == (routineIndex % 7) + 1;
        // Rutinas personalizadas: lunes, miércoles y viernes
      case CUSTOM ->
          day.getDayOfWeek() == DayOfWeek.MONDAY
              || day.getDayOfWeek() == DayOfWeek.WEDNESDAY
              || day.getDayOfWeek() == DayOfWeek.FRIDAY;
      case MONTHLY -> day.getDayOfMonth() == (routineIndex % 28) + 1;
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

  /** Valor con distribución normal redondeado a {@code decimals} decimales. */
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
