# sga-people-service

Servicio independiente Spring Boot 4.2 / Java 25.

- API versionada bajo /v1 y base PostgreSQL de propiedad exclusiva del servicio.
- Migraciones Flyway en src/main/resources/db/migration.
- Health checks en /health/live y /health/ready.
- CRUD paginado de personas, validación de documentos/correos, búsqueda y filtro por categoría/estado.
- El gateway valida la sesión institucional y reenvía el rol autorizado; los endpoints internos exigen `SERVICE_API_TOKEN`.
- Inactivar una persona sincroniza el estado de sus cuentas y revoca sesiones mediante Identity.
- La creación de cuentas de acceso consulta internamente `GET /v1/people/{id}` para confirmar que la persona esté activa.
- Arranque local: docker build -t sga-people-service:local ..

Endpoints principales: `GET/POST /v1/people`, `GET/PATCH /v1/people/{id}` y `PATCH /v1/people/{id}/status`.

