# Bases de datos de user, integration y analytics

`user-service`, `integration-service` y `analytics-service` usan PostgreSQL independiente, su propio rol de inicio de sesión y su propio changelog Liquibase. En `users`, Liquibase crea `user_profiles` con el sujeto OIDC como clave primaria y los campos del [perfil deportivo](contracts.md#perfil-propio-user-service). Hibernate usa `ddl-auto=validate`.

## Aprovisionamiento local

El siguiente procedimiento crea las tres bases y los tres roles una vez en una instancia PostgreSQL vacía para estos servicios. Ejecútalo como administrador local de PostgreSQL, por ejemplo `postgres`, conectado a la base `postgres`. Las contraseñas se definen en el prompt interactivo de `psql`, sin incluirlas en las consultas:

```sql
\set ON_ERROR_STOP on

CREATE ROLE user_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
\password user_service
CREATE DATABASE users OWNER user_service;
REVOKE CONNECT ON DATABASE users FROM PUBLIC;
GRANT CONNECT ON DATABASE users TO user_service;

CREATE ROLE integration_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
\password integration_service
CREATE DATABASE integration OWNER integration_service;
REVOKE CONNECT ON DATABASE integration FROM PUBLIC;
GRANT CONNECT ON DATABASE integration TO integration_service;

CREATE ROLE analytics_service LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
\password analytics_service
CREATE DATABASE analytics OWNER analytics_service;
REVOKE CONNECT ON DATABASE analytics FROM PUBLIC;
GRANT CONNECT ON DATABASE analytics TO analytics_service;
```

Ejecuta el SQL de forma interactiva para que `\password` oculte cada contraseña:

```sh
docker compose exec postgres psql -U postgres -d postgres
```

Los nombres de base y roles son `users` / `user_service`, `integration` / `integration_service` y `analytics` / `analytics_service`. Cada rol solo puede iniciar sesión, no puede crear roles o bases, no tiene permisos de superusuario, replicación ni `BYPASSRLS`, y es propietario de su propia base. Se revoca el permiso `CONNECT` heredado por `PUBLIC` en cada base. Este procedimiento no cambia las bases o permisos de training ni Keycloak.

Configura cada servicio con la URL JDBC, el usuario y la contraseña de su propia base. Las tres propiedades son obligatorias y no tienen valores de respaldo:

| Servicio | Puerto | Variables requeridas |
| --- | ---: | --- |
| user-service | 8081 | `USER_DB_URL`, `USER_DB_USERNAME`, `USER_DB_PASSWORD` |
| integration-service | 8083 | `INTEGRATION_DB_URL`, `INTEGRATION_DB_USERNAME`, `INTEGRATION_DB_PASSWORD` |
| analytics-service | 8084 | `ANALYTICS_DB_URL`, `ANALYTICS_DB_USERNAME`, `ANALYTICS_DB_PASSWORD` |

Por ejemplo, la URL de user es `jdbc:postgresql://localhost:5432/users`. Mantén las contraseñas en configuración local fuera de Git. Con las variables configuradas, ejecuta `./mvnw -pl backend/user-service spring-boot:run`. Liquibase aplica el changelog propio al arrancar. El servicio valida los JWT con el mismo `OIDC_ISSUER_URI` que el gateway.
