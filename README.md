# sports-platform

El POM raíz agrega cinco aplicaciones independientes y centraliza Java 25, Spring Boot 4.1.2, Spring Cloud 2025.1.4 y springdoc 3.2.0. Cada módulo declara sus dependencias y produce su propio JAR.

| Módulo | Responsabilidad | Puerto local |
| --- | --- | --- |
| api-gateway | Entrada de la API con Spring Cloud Gateway WebFlux | 8080 |
| user-service | Perfiles, preferencias y objetivos | 8081 |
| training-service | Registro, catálogo e historial de entrenamientos | 8082 |
| integration-service | Importación y normalización de actividades | 8083 |
| analytics-service | Progreso, récords y estadísticas | 8084 |

Abre el POM raíz como proyecto Maven en IntelliJ, selecciona Maven Wrapper y configura el ejecutor con el JDK del proyecto.

```powershell
. .\scripts\Use-Java25.ps1
.\mvnw.cmd clean verify
.\mvnw.cmd -pl backend/api-gateway verify
```

Las pruebas arrancan cada aplicación en un puerto aleatorio. En los servicios de dominio desactivan la configuración del origen de datos solo durante la prueba. El arranque normal de esos servicios requiere configurar sus respectivos PostgreSQL y changelogs Liquibase. Quedan pendientes las rutas del gateway, Keycloak, Kafka y la lógica de negocio.

Consulta la [guía del entorno](docs/entorno-backend.md) para el diagnóstico inicial del equipo.
