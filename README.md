# sports-platform

El POM raíz agrega cinco aplicaciones independientes y centraliza Java 25, Spring Boot 4.1.2, Spring Cloud 2025.1.4 y springdoc 3.2.0. Cada módulo declara sus dependencias y produce su propio JAR.

| Módulo | Responsabilidad | Puerto local |
| --- | --- | --- |
| api-gateway | Entrada de la API con Spring Cloud Gateway WebFlux | 8080 |
| user-service | Perfiles, preferencias y objetivos | 8081 |
| training-service | Registro, catálogo e historial de entrenamientos | 8082 |
| integration-service | Importación y normalización de actividades | 8083 |
| analytics-service | Progreso, récords y estadísticas | 8084 |

Para verificar un módulo desde Bash con el JDK 25 activo, ejecuta `./mvnw -pl backend/api-gateway clean verify`. Sustituye la ruta por la de cualquier otro módulo de la tabla. Las pruebas consultan `GET /actuator/health` y comprueban HTTP 200 y estado `UP`.

Abre el POM raíz como proyecto Maven en IntelliJ, selecciona Maven Wrapper y configura el ejecutor con el JDK del proyecto.

```powershell
. .\scripts\Use-Java25.ps1
.\mvnw.cmd clean verify
.\mvnw.cmd -pl backend/api-gateway verify
```

Las pruebas arrancan cada aplicación en un puerto aleatorio. Las pruebas de integración usan PostgreSQL real con Testcontainers. El arranque normal de cada servicio de dominio requiere su propia base. Consulta el [aprovisionamiento de user, integration y analytics](docs/architecture/services.md) y la sección de training. Consulta la [guía del gateway](backend/api-gateway/README.md) para probar sus rutas iniciales. Keycloak proporciona identidad al gateway, a training, a user-service y a analytics.

## Arranque rápido local

Con Java 25, Node 24.15+ (serie 24) y Docker Desktop iniciado con contenedores Linux, ejecuta desde la raíz:

```powershell
node scripts/start-dev.mjs
```

El lanzador compila gateway, user-service, training y analytics, instala dependencias web, crea un proyecto Compose local aislado por checkout, aprovisiona las bases propias de usuario, training y analytics y una cuenta de prueba, espera a los servicios y abre http://localhost:4200. Las credenciales aleatorias se guardan en `.local/dev-credentials.json` (ignorado por Git); el usuario y la contraseña de prueba aparecen en la terminal. No reutiliza el volumen del arranque manual. Ctrl+C detiene los procesos y contenedores de este lanzador sin eliminar sus datos. Los puertos 5432, 8180, 9092, 8080, 8081, 8082, 8084 y 4200 deben estar disponibles; detén antes el arranque manual. Usa `--no-open` para no abrir el navegador. El lanzador no ejecuta la suite de pruebas: consulta la sección de verificación del MVP.

## OIDC en gateway, user-service y training

Compose importa el realm local `sports-platform` en Keycloak. El cliente público `sports-platform-web` usa Authorization Code con PKCE S256, con origen `http://localhost:4200` y callback exacto `http://localhost:4200/auth/callback`. No se configura secreto, usuario ni otro grant para la aplicación web. El mapper incluye `sports-platform-api` en el access token solamente. Gateway y servicios validan Bearer JWT contra el issuer `OIDC_ISSUER_URI` (por defecto `http://localhost:8180/realms/sports-platform`), audiencia, firma, vigencia y `sub` no vacío; health permanece público. Ver [ADR 0003](docs/architecture/adr/0003-oidc-resource-security.md).

El arranque con importación omite los realms ya existentes. Para desarrollo con un realm previo, confirma el cliente, el callback y la audiencia antes de probar. Crea usuarios de prueba desde la consola del realm y asigna una contraseña local no temporal. Nunca guardes esas credenciales en Git.

Consulta la [guía del entorno](docs/entorno-backend.md) para el diagnóstico inicial del equipo y la [propuesta de arquitectura](docs/architecture/README.md) para límites, contratos y flujos previstos.

## Base de training local

Compose no aprovisiona bases de dominio. Después de iniciar PostgreSQL, crea o verifica la base `training` y el rol propietario dedicado ejecutando desde la raíz:

```sh
./scripts/provision-training-db.sh
```

El script es idempotente y mantiene la contraseña y propietario existentes. Si el rol no existe lo crea con LOGIN y sin privilegios administrativos; si un rol existente puede administrar roles o bases, es superusuario, tiene REPLICATION/BYPASSRLS, o una base `training` existente pertenece a otro rol, aborta sin corregirlo automáticamente. Revoca `CONNECT` de `PUBLIC` en `training`, concede conexión al rol de training y comprueba propietario, ACL de `PUBLIC` y que `keycloak`, si existe, no puede conectarse a `training`. No cambia los permisos de conexión de la base `keycloak`. En el contenedor PostgreSQL, establece o rota interactivamente la contraseña del rol sin ponerla en historial ni argumentos:

```sh
docker compose exec postgres psql -U postgres -d postgres
```

En el prompt de `psql`, ejecuta literalmente `\password training_service` y responde a sus indicaciones. Para iniciar training en una terminal local, exporta la URL y el usuario y lee la contraseña sin eco:

```sh
POSTGRES_ADDRESS="$(docker compose port postgres 5432)"
export TRAINING_DB_URL="jdbc:postgresql://${POSTGRES_ADDRESS}/training"
export TRAINING_DB_USERNAME=training_service
IFS= read -rsp 'Contraseña de training: ' TRAINING_DB_PASSWORD; echo
export TRAINING_DB_PASSWORD
./mvnw -pl backend/training-service spring-boot:run
```

Liquibase aplica el changelog propio al iniciar cada servicio. La primera migración de training crea solamente la tabla `workouts`; la base permanece propiedad del rol `training_service`. La URL, el nombre de usuario y la contraseña son obligatorios; el servicio no usa credenciales de respaldo. La prueba de integración ejecuta PostgreSQL 18.7 real con Testcontainers y comprueba migración repetida, persistencia y aislamiento entre bases. Ejecútala con `./mvnw -pl backend/training-service -am verify` desde un entorno con Docker operativo. `user-service` también requiere su base PostgreSQL propia `users`, URL `USER_DB_URL`, usuario `USER_DB_USERNAME` y contraseña `USER_DB_PASSWORD`; no consulta la base de training. En el arranque rápido, las credenciales se generan y la base `users` se aprovisiona con el rol dedicado `user_service`.

## Eventos de entrenamiento

Compose inicia Apache Kafka 4.4.0 en `127.0.0.1:9092`. Para cambiar de puerto configura `KAFKA_PORT` en Compose y exporta `SPRING_KAFKA_BOOTSTRAP_SERVERS=127.0.0.1:PUERTO` para training. Comprueba el broker con `docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:29092 --list`. El topic se crea al publicar por primera vez.

Training guarda cada [evento v1](docs/architecture/contracts.md#eventos-de-sesión-v1) junto con la sesión. Si el broker está caído, REST sigue disponible. Sigue el [ADR-0005](docs/architecture/adr/0005-workout-outbox.md) para cargar históricos, revisar la cola y recuperar entregas. La verificación de training usa Kafka y PostgreSQL reales mediante Testcontainers. Analytics consume el mismo topic y sirve el [resumen de fuerza](docs/architecture/analytics.md) mediante el gateway. Para el arranque manual configura su base independiente, el mismo broker y el emisor OIDC. Ejecuta `./mvnw -pl backend/analytics-service spring-boot:run`.

## PostgreSQL y Keycloak locales

Docker Compose inicia PostgreSQL 18.7 y Keycloak 26.8.2 para desarrollo. Copia `.env.example` a `.env` y define `POSTGRES_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN` y `KEYCLOAK_ADMIN_PASSWORD` con valores locales propios. No guardes credenciales reales en Git. Los puertos publicados por defecto son PostgreSQL `127.0.0.1:5432` y la consola de Keycloak `http://127.0.0.1:8180`; puedes cambiar `POSTGRES_PORT` o `KEYCLOAK_PORT` en `.env` para evitar conflictos.

Inicia y espera a que los servicios estén listos:

```sh
docker compose up -d --wait
docker compose ps
docker compose exec -T postgres psql -U postgres -d postgres -c 'SELECT 1'
```

El script `docker/postgres/init-keycloak.sh` corre solo al inicializar un volumen vacío. Crea el rol de login `keycloak`, sin privilegios de superusuario, y la base de datos `keycloak` con ese rol como propietario. Keycloak persiste sus datos en esa base PostgreSQL. El volumen nombrado `postgres_data` conserva la base al detener o recrear contenedores; no uses `docker compose down -v` salvo que quieras eliminarla.

Para rotar la contraseña de conexión después de la inicialización, entra a `docker compose exec postgres psql -U postgres -d postgres` y ejecuta `\password keycloak`, que la solicita sin incluirla en el comando. Actualiza `KEYCLOAK_DB_PASSWORD` en `.env` con el mismo valor y recrea Keycloak con `docker compose up -d --force-recreate keycloak`. Cambiar solo `.env` no modifica el rol ni vuelve a ejecutar el script de inicialización. Para restablecer todo desde cero, elimina el volumen conscientemente con `docker compose down -v` y vuelve a iniciar; esto borra los datos persistidos, incluidos los realms.

El acceso administrativo inicial usa `KEYCLOAK_ADMIN` y `KEYCLOAK_ADMIN_PASSWORD`. La contraseña bootstrap se consume al crear el usuario administrador inicial y editar `.env` después no cambia su credencial existente; rota la contraseña desde la consola. La consola está en `http://127.0.0.1:8180/admin/`. Los healthchecks esperan `pg_isready` y el endpoint interno de Keycloak `/health/ready` en el puerto de gestión 9000.

## Aplicación móvil

En Entrenar e Historial elige Fuerza o Carrera. Para registrar una [carrera manual](docs/architecture/contracts.md#carreras-manuales-v1), indica la hora local, los kilómetros y la duración total. El tiempo en movimiento es opcional. Abre el detalle para consultar ritmos, corregir datos o confirmar la eliminación.

Consulta el [arranque web y la configuración de Capacitor](mobile-app/README.md).

## Integración continua

El [workflow de CI](.github/workflows/ci.yml) se ejecuta en cada PR dirigida a `main` y en cada push a `main`. En Ubuntu 24.04 con Docker, Maven Wrapper y Temurin 25 compilan los cinco módulos y ejecutan las pruebas unitarias y de integración con PostgreSQL en Testcontainers. El frontend usa las versiones de Node y npm declaradas en [package.json](mobile-app/package.json) y se instala con `npm ci`. Tras probar y compilar Angular, Playwright usa Chromium y los JAR generados en el mismo job para verificar el MVP con Compose.

Si falla un paso, el job falla. En la pestaña **Actions** se pueden consultar los resultados y descargar durante siete días el artefacto `surefire` con los informes XML de Maven, incluso si fallan las pruebas. Playwright informa el resultado E2E en los logs del job; no se publica su reporte HTML porque incluye los valores introducidos en los campos de prueba.

Las cachés de dependencias usan los POM y la configuración del Wrapper para Maven, y `package-lock.json` para npm. El flujo E2E genera sus propias credenciales temporales y no requiere secretos del repositorio.

## Verificación completa del MVP

Necesitas Java 25, Docker con contenedores Linux, Compose v2 y Node 24.15 o posterior de la serie 24. Desde la raíz, deja libres los puertos 24200, 28080, 28081, 28082, 28180, 29092 y 25432. Detén antes cualquier instancia manual del proyecto que los use.

```bash
./mvnw verify
cd mobile-app
npm ci
npm test -- --watch=false
npm run build
npx playwright install chromium
cd ..
node scripts/verify-mvp.mjs
```

En Windows usa `.\mvnw.cmd verify`. Si tienes Edge instalado, puedes omitir la instalación de Chromium y ejecutar `$env:PLAYWRIGHT_CHANNEL="msedge"` en PowerShell antes del último comando.

El script usa los JAR generados por Maven, crea un proyecto Compose temporal con credenciales aleatorias y una copia del realm con callback en el puerto 24200. Aprovisiona las bases de user-service y training, y crea dos cuentas de prueba. Arranca ambos servicios, gateway e Ionic. Playwright verifica inicio y cierre de sesión, registro, historial, detalle, aislamiento y corrección de series por texto antes de confirmar. Al terminar retira los servicios, la copia del realm y el volumen de ese proyecto temporal. El arranque manual conserva su infraestructura y sus puertos.

Para uso interactivo inicia Compose y aprovisiona training según la guía anterior. En la terminal que usará `user-service`, define y exporta `USER_DB_PASSWORD` como un UUID local (puedes leerlo sin eco con `IFS= read -rsp 'Contraseña de user-service: ' USER_DB_PASSWORD; printf '\n'; export USER_DB_PASSWORD`). Ejecuta `bash scripts/provision-user-db.sh`, exporta `USER_DB_URL=jdbc:postgresql://127.0.0.1:5432/users` y `USER_DB_USERNAME=user_service`, y arranca `./mvnw -pl backend/user-service spring-boot:run`. En otra terminal ejecuta `./mvnw -pl backend/api-gateway spring-boot:run`; después, desde `mobile-app`, ejecuta `npm start` para el frontend. Abre [la aplicación](http://localhost:4200). La integración web usa el emisor de Keycloak en localhost y los puertos predeterminados.
