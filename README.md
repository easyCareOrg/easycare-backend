# easyCare Backend

API REST y motor de sincronización offline-first de **easyCare**, la plataforma de coordinación de cuidados a domicilio para personas mayores, familiares coordinadores y cuidadores.

- **Web oficial:** [easycare-web.vercel.app](https://easycare-web.vercel.app/) · **Design System:** [`/design-system`](https://easycare-web.vercel.app/design-system)
- **Vídeo demo en YouTube:** [youtu.be/BFPipB4TUiY](https://youtu.be/BFPipB4TUiY)
- **Cliente móvil asociado:** [easyCareOrg/easycare-mobile](https://github.com/easyCareOrg/easycare-mobile)

## Funcionalidades principales

- **Círculos de cuidado e invitaciones:** gestión de roles (`FAMILY_COORDINATOR`, `CAREGIVER`, `ELDERLY`), membresías activas/inactivas y códigos de invitación.
- **Sincronización offline-first (`/api/sync`):** pull incremental y push transaccional diseñados para clientes móviles con base de datos local (WatermelonDB).
- **Seguimiento clínico y diario:** medicación y pautas, registro de tomas, constantes vitales (estándar y personalizadas), rutinas, tareas diarias, incidencias, alertas, visitas médicas, bitácora, lista de despensa y control horario de turnos.
- **Relevos de audio y escáner de recetas con IA:** transcripción de audios de relevo con Groq Whisper, extracción estructurada y escáner de recetas médicas mediante visión artificial con seguimiento en tiempo real por SSE.
- **Almacenamiento seguro de adjuntos:** subida a Cloudinary como recursos `authenticated` con URLs firmadas temporales.
- **Autenticación y seguridad:** JWT stateless (access + refresh tokens con rotación y ventana de gracia), Google Sign-In, autorización por pertenencia al círculo de cuidado y CORS configurable por entorno.

## Arquitectura y stack tecnológico

- **Lenguaje y framework:** Java 21 · Spring Boot 4 · Spring Security · Spring Data JPA / Hibernate
- **Base de datos:** PostgreSQL 17
- **Mapeo y utilidades:** MapStruct · Lombok · SpringDoc OpenAPI (Swagger UI)
- **Servicios externos:** Cloudinary (multimedia firmado) · Groq API (Whisper, LLM y visión) · Google OAuth 2.0
- **Calidad y despliegue:** Maven Wrapper (`mvnw`) · Spotless (Google Java Format) · Docker (build multi-etapa con usuario no-root) · GitHub Actions CI

## Requisitos previos

- **Java JDK 21** (por ejemplo, Eclipse Temurin)
- **Docker** y **Docker Compose** (para levantar PostgreSQL 17 localmente)

No es necesario instalar Maven globalmente; el repositorio incluye Maven Wrapper (`./mvnw` / `./mvnw.cmd`).

## Configuración de variables de entorno

Copia la plantilla `.env.example` a `.env` y completa los valores que necesites:

```bash
cp .env.example .env
```

Variables principales:

| Variable | Requerida | Descripción |
| :--- | :---: | :--- |
| `JWT_SECRET` | **Sí** (fuera de `dev`) | Clave en Base64 de al menos 256 bits (`openssl rand -base64 32`). Sin valor por defecto fuera del perfil `dev`. |
| `SPRING_DATASOURCE_URL` | No | URL JDBC de PostgreSQL (por defecto `jdbc:postgresql://localhost:5440/easycare_db`). |
| `SPRING_DATASOURCE_USERNAME` | No | Usuario de PostgreSQL (por defecto `postgres`). |
| `SPRING_DATASOURCE_PASSWORD` | No | Contraseña de PostgreSQL (por defecto `devpassword`). |
| `POSTGRES_PASSWORD` | No | Contraseña usada por `docker-compose.yml` (por defecto `devpassword`). |
| `CORS_ALLOWED_ORIGINS` | No | Lista CSV de orígenes web permitidos (vacía por defecto fuera de `dev`). |
| `PORT` | No | Puerto HTTP del servidor (por defecto `8090`). |
| `GOOGLE_CLIENT_IDS` | Opcional | CSV de Client IDs de Google OAuth 2.0 (Web, Android, iOS). |
| `CLOUDINARY_*` | Opcional | Credenciales de Cloudinary para audios, adjuntos y recetas. |
| `GROQ_API_KEY` | Opcional | Clave de Groq para transcripción de relevos y escáner de recetas. |

> **Perfiles de entorno:** por defecto la aplicación arranca con configuración endurecida (`ddl-auto=validate`, `show-sql=false`, Swagger desactivado, `DatabaseSeeder` desactivado y `JWT_SECRET` obligatorio). Para desarrollo local, activa el perfil `dev` (`SPRING_PROFILES_ACTIVE=dev` o `-Dspring-boot.run.profiles=dev`).

## Arranque en desarrollo local

1. **Clonar el repositorio:**
   ```bash
   git clone https://github.com/easyCareOrg/easycare-backend.git
   cd easycare-backend
   ```

2. **Levantar PostgreSQL con Docker Compose (puerto `5440`):**
   ```bash
   docker compose up -d
   ```

3. **Arrancar la aplicación en perfil `dev`:**
   - Linux / macOS:
     ```bash
     ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
     ```
   - Windows (PowerShell / CMD):
     ```powershell
     ./mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
     ```

4. **Documentación interactiva (Swagger UI, habilitada en perfil `dev`):**
   - [http://localhost:8090/swagger-ui/index.html](http://localhost:8090/swagger-ui/index.html)

> El seeder de datos ficticios (`DatabaseSeeder`) solo se activa con `easycare.seed.enabled=true` (habilitado en perfil `dev`) y únicamente si la URL de PostgreSQL apunta a una dirección loopback (`localhost` / `127.0.0.1` / `::1`).

## Ejecución de tests y formateo

El proyecto utiliza **Spotless** (Google Java Format) y tests unitarios e integración contra PostgreSQL.

1. Asegúrate de tener PostgreSQL en marcha (`docker compose up -d`).
2. Ejecuta la comprobación de formato y la suite completa:
   - Linux / macOS:
     ```bash
     ./mvnw spotless:check verify
     ```
   - Windows:
     ```powershell
     ./mvnw.cmd spotless:check verify
     ```
3. Para aplicar el formato automáticamente antes de commitear:
   ```bash
   ./mvnw spotless:apply
   ```

## Construcción con Docker

```bash
docker build -t easycare-backend .
docker run --rm -p 8090:8090 --env-file .env easycare-backend
```

## Licencia

Distribuido bajo licencia **MIT**. Consulta el archivo [LICENSE](LICENSE) para más información.