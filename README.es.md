# Resource Booking API

[![CI](https://github.com/ArchDev19/resource-booking-api/actions/workflows/ci.yml/badge.svg)](https://github.com/ArchDev19/resource-booking-api/actions/workflows/ci.yml)
[![CodeQL](https://github.com/ArchDev19/resource-booking-api/actions/workflows/codeql.yml/badge.svg)](https://github.com/ArchDev19/resource-booking-api/actions/workflows/codeql.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> 🇬🇧 [Read in English](README.md)

API REST multi-tenant para reservar recursos compartidos de una empresa (salas, equipos,
vehículos) **sin reservas dobles, incluso con concurrencia**. También aplica políticas de reserva,
flujos de aprobación y plazos de cancelación, y mantiene un registro de auditoría de solo
inserción.

Está construida como referencia de un backend de nivel productivo: un monolito modular con un
núcleo hexagonal, invariantes que garantiza PostgreSQL, pruebas de concurrencia reales y una
imagen de contenedor escaneada. Cada decisión importante está registrada en un
[ADR](docs/adr/README.md) (en inglés).

## Puntos destacados

- **Sin reservas dobles, garantizado por la base de datos.** Una restricción de exclusión de
  PostgreSQL sobre `tstzrange` rechaza de forma atómica las reservas activas que se solapan. Un
  test con 12 hilos demuestra que gana exactamente una. Ese mismo test detectó un deadlock con
  alta contención, que se resolvió con un *advisory lock* por recurso
  ([ADR-0006](docs/adr/0006-booking-overlap-protection-and-lifecycle.md)).
- **Autorización multi-tenant.** Los roles (`ADMIN`, `MANAGER`, `MEMBER`) son por organización y se
  leen de la BD en cada petición, así que revocarlos tiene efecto inmediato. Quien no es miembro
  recibe `404`, sin pistas de que la organización existe
  ([ADR-0004](docs/adr/0004-tenant-scoped-authorization-with-database-roles.md)).
- **Autenticación segura.** JWT de vida corta y refresh tokens rotativos con detección de
  reutilización, bcrypt con la política NIST, login resistente a ataques de tiempo y rate
  limiting por IP ([ADR-0003](docs/adr/0003-stateless-jwt-with-rotating-refresh-tokens.md)).
- **Correcta bajo concurrencia.**
  - El *write skew* del "último admin" se evita con un bloqueo de fila.
  - Las actualizaciones perdidas se evitan con `ETag`/`If-Match` (`412`).
  - Las carreras de tokens se resuelven con un compare-and-set atómico.

  Cada caso tiene un test que falla si se quita la solución.
- **Auditoría de solo inserción**, escrita en la misma transacción que el cambio y protegida por
  triggers de la BD ([ADR-0007](docs/adr/0007-in-transaction-append-only-audit-trail.md)).
- **Entrega endurecida.** Imagen sin root, de solo lectura y fijada por digest; cabeceras de
  seguridad; gitleaks, Trivy y CodeQL en CI ([ADR-0008](docs/adr/0008-production-hardening.md)).

## Arquitectura

```mermaid
flowchart LR
    client[Cliente] -- "HTTPS · JWT" --> api
    subgraph api["Monolito modular Spring Boot"]
        direction TB
        identity[identity] --- organization[organization]
        organization --- resource[resource]
        resource --- booking["booking<br/>(hexagonal, dominio puro)"]
        audit[audit]
    end
    api --> db[("PostgreSQL<br/>restricción de exclusión · triggers")]
```

Los módulos solo se comunican a través de sus servicios de aplicación públicos, y ArchUnit lo
verifica. El dominio de reservas es Java puro detrás de un puerto de persistencia. Los diagramas
de módulos, del hexágono, del modelo ER y de los flujos clave están en
[docs/architecture.md](docs/architecture.md).

## Stack tecnológico

| Área | Elección | Motivo |
|---|---|---|
| Lenguaje / framework | Java 25, Spring Boot 4.2 | Java LTS; ecosistema maduro en seguridad, datos y observabilidad |
| Base de datos | PostgreSQL 18, Flyway | Los tipos de rango y las restricciones de exclusión resuelven el problema central en la BD ([ADR-0002](docs/adr/0002-postgresql-flyway-and-no-cache.md)) |
| Seguridad | Spring Security (OAuth2 Resource Server), Bucket4j | Validación estándar de JWT; rate limiting con token bucket |
| Documentación de la API | springdoc-openapi | Contrato generado desde el código y versionado en [`docs/openapi.json`](docs/openapi.json) |
| Testing | JUnit 5, Testcontainers, ArchUnit, JaCoCo | Tests de integración sobre PostgreSQL real; reglas de arquitectura ejecutables |
| Calidad | Spotless (google-java-format), CodeQL | Sin discusiones de estilo; análisis estático de seguridad |
| Entrega | Docker (multi-stage), GitHub Actions, Trivy, gitleaks | Imagen reproducible; los escaneos bloquean el merge |

## Inicio rápido

Requisitos: **JDK 25** y **Docker**.

```bash
cp .env.example .env                 # define POSTGRES_PASSWORD y JWT_SECRET (openssl rand -base64 32)
docker compose up -d                 # PostgreSQL en localhost:5432
./mvnw spring-boot:run               # API en http://localhost:8080
./scripts/seed.sh                    # organización, usuarios, recursos y reservas de ejemplo
```

O todo en contenedores: `docker compose --profile app up -d --build --wait`.

- Swagger UI: <http://localhost:8080/swagger-ui.html> · OpenAPI: `/v3/api-docs`
- Usuarios de ejemplo (contraseña `demo-password-123`, solo para uso local): `ana.admin@demo.test`,
  `bruno.manager@demo.test`, `carla.member@demo.test`
- Colecciones de peticiones: [Bruno](docs/bruno) (con aserciones) y [archivos `.http`](docs/http)
  para IntelliJ y VS Code

## Resumen de la API

Todos los endpoints están bajo `/api/v1` y, salvo los de autenticación, requieren
`Authorization: Bearer <token>`.

| Área | Endpoints |
|---|---|
| Autenticación | `POST /auth/register` · `/auth/login` · `/auth/refresh` · `/auth/logout` · `GET /users/me` |
| Organizaciones | `POST /organizations` · `GET /organizations` · `GET /organizations/{id}` · `PUT /organizations/{id}/booking-policy` |
| Miembros | `GET, POST /organizations/{id}/members` · `PATCH, DELETE /organizations/{id}/members/{userId}` |
| Recursos | `GET, POST /organizations/{id}/resources` · `GET, PUT, DELETE /organizations/{id}/resources/{rid}` |
| Disponibilidad | `GET /organizations/{id}/resources/{rid}/availability?from&to&minDuration` |
| Reservas | `GET, POST /organizations/{id}/bookings` · `GET …/bookings/{bid}` · `POST …/{bid}/approve` · `/reject` · `/cancel` |
| Auditoría | `GET /organizations/{id}/audit-events?entityType&entityId&actorId&action&from&to` |

### Ejemplo: reservar una sala

```http
POST /api/v1/organizations/{orgId}/bookings
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9…
Content-Type: application/json

{"resourceId": "…", "start": "2026-12-01T09:00:00+01:00", "end": "2026-12-01T10:30:00+01:00"}
```

```http
HTTP/1.1 201 Created
Location: /api/v1/organizations/{orgId}/bookings/{bookingId}

{"id": "…", "status": "CONFIRMED", "start": "2026-12-01T08:00:00Z", "end": "2026-12-01T09:30:00Z", …}
```

### Errores

Todos los errores usan Problem Details ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)) con un
`code` estable y legible por máquina, y el `requestId` que aparece en los logs y en la auditoría:

```json
{
  "status": 409,
  "title": "Conflict",
  "detail": "The resource is already booked for an overlapping time",
  "code": "slot-unavailable",
  "requestId": "6d0fe948-10f8-4d12-be32-c5c4d390f7fe"
}
```

| Estado | Significado | Códigos de ejemplo |
|---|---|---|
| 400 | Entrada inválida | `validation-failed`, `invalid-sort`, `invalid-slug` |
| 401 | Credenciales ausentes o inválidas | `unauthenticated`, `invalid-credentials`, `invalid-refresh-token` |
| 403 | Es miembro, pero su rol no alcanza | `insufficient-role` |
| 404 | No existe, **o no tienes permiso para verlo** | `organization-not-found`, `booking-not-found` |
| 409 | Conflicto con el estado actual | `slot-unavailable`, `resource-name-taken`, `concurrent-modification` |
| 412 / 428 | `If-Match` desactualizado o ausente | `precondition-failed`, `precondition-required` |
| 422 | Regla de negocio | `booking-too-long`, `cancellation-window-closed`, `last-admin` |
| 429 | Límite de peticiones (`Retry-After`) | `rate-limit-exceeded` |

### Ciclo de vida de una reserva

```mermaid
stateDiagram-v2
    [*] --> CONFIRMED: solicitud (sin aprobación)
    [*] --> PENDING: solicitud (requiere aprobación)
    PENDING --> CONFIRMED: aprobar (MANAGER)
    PENDING --> REJECTED: rechazar (MANAGER)
    PENDING --> CANCELLED: cancelar
    CONFIRMED --> CANCELLED: cancelar (dueño dentro del plazo, o MANAGER)
```

## Testing

```bash
./mvnw test     # solo tests unitarios; no necesita Docker, tarda segundos
./mvnw verify   # + tests de integración sobre PostgreSQL real, formato y umbral de cobertura
```

Al momento de escribir esto: **200 tests unitarios** y **160 de integración**, con 97.7 % de
cobertura de líneas y 91.8 % de ramas. El build falla por debajo del 80 % de líneas.

| Capa | Qué cubre | Ejemplo |
|---|---|---|
| Tests unitarios de dominio | Reglas y ciclo de vida de reservas, franjas horarias, cálculo de huecos libres | `BookingTest`, `AvailabilityTest` |
| Tests de casos de uso | Autorización y orquestación contra un puerto en memoria | `BookingServiceTest` |
| Integración HTTP | Cada endpoint vía MockMvc con tokens reales y PostgreSQL | `BookingApiIT`, `MembershipApiIT` |
| Concurrencia | El mismo hueco reservado por 12 hilos, *write skew* del último admin, reutilización de tokens, escrituras obsoletas | `BookingConcurrencyIT`, `LastAdminConcurrencyIT` |
| Reglas de la BD | Restricciones y triggers probados con SQL directo, saltándose la aplicación | `BookingSchemaIT`, `DatabaseMigrationIT` |
| Arquitectura | Fronteras entre módulos, dominio sin framework | `ArchitectureTest` (11 reglas) |
| Contrato | `docs/openapi.json` debe coincidir con el código | `OpenApiContractIT` |

Los tests de concurrencia se validaron **quitando la solución y comprobando que fallan**. Por
ejemplo, sin el bloqueo de la organización, el test del último admin falla 10 de 10 veces.

## CI/CD

Cada push y pull request ejecuta:

1. **Build, lint y tests**: Spotless, tests unitarios y de integración, umbral de cobertura y
   Trivy sobre las dependencias.
2. **Escaneo de secretos**: gitleaks sobre todo el historial de git.
3. **Imagen de contenedor**: build, escaneo de la imagen con Trivy y una prueba de humo con
   `docker compose` en la que el contenedor debe quedar `healthy` corriendo como UID 10001.
4. **CodeQL** (`security-and-quality`), también cada semana.

Dependabot mantiene al día las dependencias de Maven, GitHub Actions, Docker y Compose.

## Estructura del proyecto

```
src/main/java/dev/portfolio/resourcebooking/
  shared/        errores, seguridad, rate limiting, paginación/orden/ETags, evento de auditoría, request id
  identity/      usuarios, JWT, rotación de refresh tokens
  organization/  tenants, membresías y roles, política de reservas
  resource/      recursos reservables: filtros, ETags, archivado
  booking/       domain/ application/ infrastructure/ api/: el núcleo hexagonal
  audit/         auditoría de solo inserción
src/main/resources/db/migration/   migraciones Flyway V1–V7
docs/            architecture.md · adr/ · openapi.json · bruno/ · http/
scripts/seed.sh  datos de ejemplo a través de la API pública
```

## Decisiones de diseño

| ADR | Decisión |
|---|---|
| [0001](docs/adr/0001-modular-monolith-with-pragmatic-hexagonal-modules.md) | Monolito modular; hexagonal solo donde las reglas lo justifican |
| [0002](docs/adr/0002-postgresql-flyway-and-no-cache.md) | PostgreSQL como único almacén, Flyway, sin caché por ahora |
| [0003](docs/adr/0003-stateless-jwt-with-rotating-refresh-tokens.md) | JWT sin estado + refresh tokens rotativos con detección de reutilización |
| [0004](docs/adr/0004-tenant-scoped-authorization-with-database-roles.md) | Roles por tenant leídos de la BD; 404 para quien no es miembro |
| [0005](docs/adr/0005-resource-catalog-soft-delete-etags-and-safe-filtering.md) | Borrado lógico, concurrencia con ETag, orden por lista blanca |
| [0006](docs/adr/0006-booking-overlap-protection-and-lifecycle.md) | Restricción de exclusión, advisory lock, dominio puro, endpoints de acción |
| [0007](docs/adr/0007-in-transaction-append-only-audit-trail.md) | Auditoría mediante eventos, en la misma transacción, solo inserción |
| [0008](docs/adr/0008-production-hardening.md) | Imagen de contenedor, cabeceras de seguridad, CORS, escaneo de la cadena de suministro |

## Limitaciones conocidas y siguientes pasos

Son recortes de alcance deliberados, cada uno discutido en su ADR:

- Los contadores del rate limit viven en memoria (uno por instancia). Pasarlos a Redis cuando
  haya varias instancias.
- Paginación por offset. Cambiar a paginación por cursor (*keyset*) si los catálogos crecen mucho.
- No hay envío de correos, así que los miembros se agregan por el email de una cuenta existente
  (no hay invitaciones).
- Las solicitudes en `PENDING` retienen su hueco hasta que se deciden. Una expiración programada
  podría liberar las que quedan olvidadas.
- Aún no hay firma de imagen ni SBOM. Agregar `cosign` y una atestación SBOM cuando haya un
  registry.
- Row-Level Security de PostgreSQL como segunda capa de aislamiento entre tenants.

## Contribuir y licencia

Consulta [CONTRIBUTING.md](CONTRIBUTING.md) y [SECURITY.md](SECURITY.md). Licencia
[MIT](LICENSE).
