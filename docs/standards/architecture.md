# Arquitectura · Sports Platform

Estado: propuesta v0.1, pendiente de aprobación. Describe la arquitectura objetivo, no funcionalidades ya implementadas. Consultar el README y los POM para conocer el estado real.

## 1. Límites y responsabilidades

Monorepositorio Maven con aplicaciones desplegables de forma independiente. Mantener Java 25 y el stack acordado; comprobar versiones y compatibilidad real antes de cambiar dependencias. El POM raíz centraliza versiones y agrega módulos; no convierte los servicios en un único ejecutable.

| Servicio | Responsabilidad | Puerto local según README |
| --- | --- | --- |
| api-gateway | Entrada de API, enrutamiento, CORS y controles de acceso en el perímetro | 8080 |
| user-service | Perfil deportivo, preferencias, objetivos, vínculo con identidad externa | 8081 |
| training-service | Registro, catálogo, parser determinista e historial de entrenamientos | 8082 |
| integration-service | Importación, normalización, deduplicación y conectores deportivos | 8083 |
| analytics-service | Proyecciones, estadísticas, progresos y récords | 8084 |

El proveedor OIDC (Keycloak) gestiona identidad y credenciales. Los servicios validan autorización y propiedad de los recursos; el gateway no sustituye esta comprobación.

Cada servicio de dominio posee sus datos y migraciones Liquibase. Se permite una instancia PostgreSQL local compartida con bases de datos y credenciales separadas. No hay acceso directo a las tablas, entidades JPA, repositorios ni transacciones internas de otros servicios. El gateway no necesita persistencia de dominio por defecto.

## 2. Organización interna

Adoptar inicialmente package-by-feature con capas simples dentro de cada funcionalidad. Respetar los paquetes base com.sportsplatform.<service> existentes. Ejemplo orientativo para training-service:

    workout/
      controller/
      service/
      repository/
      entity/
      dto/
      mapper/
    exercise/
      ...
    config/
    exception/
    security/

Crear paquetes solo cuando tengan contenido y propósito. Un componente pequeño puede permanecer directamente bajo su funcionalidad. No duplicar estructuras vacías ni imponer persistencia al gateway.

Dirección habitual: controller -> service -> repository. Las entidades no dependen de controladores o DTO HTTP. Las reglas no triviales pueden extraerse a componentes de dominio puros; no implantar una arquitectura hexagonal completa, CQRS o una jerarquía de puertos por defecto. Introducir adaptadores explícitos en fronteras externas donde aíslen una dependencia real (Garmin, mensajería, etc.). Documentar las desviaciones relevantes.

## 3. Comunicación y consistencia

- REST para consultas y operaciones síncronas cuando el solicitante necesita respuesta inmediata. Definir contratos, errores, validación y autorización; publicar OpenAPI cuando corresponda.
- Kafka para hechos de dominio y trabajo asíncrono que aporte valor. No usarlo para cada operación CRUD. Eventos en pasado, con identificador estable, versión de esquema, fecha y referencia de agregado; minimizar datos privados.
- Analítica consume hechos de entrenamiento y mantiene sus proyecciones. Integración normaliza actividades e invoca el contrato autorizado de training-service (REST o mensajería según ADR); training-service conserva la propiedad del registro.
- Diseñar consumidores idempotentes, manejar reintentos limitados y fallos; definir DLQ y estrategia de reprocesamiento cuando se implemente mensajería. No asumir entrega exactamente una vez.
- Las escrituras de negocio usan transacciones locales. Si debe garantizarse publicación fiable junto a una escritura, evaluar outbox transaccional mediante ADR antes de publicar eventos críticos; no fingir atomicidad entre PostgreSQL y Kafka.
- Definir timeouts y reintentos solo cuando sean seguros. Evitar cadenas síncronas extensas y dependencias cíclicas.

## 4. Seguridad y datos

- OAuth2/OIDC con Keycloak, validar emisor, audiencia cuando corresponda, vigencia y permisos. Para móvil, diseñar flujo de autorización con PKCE y almacenamiento apropiado de credenciales antes de implementarlo.
- Obtener identidad de credenciales verificadas; no confiar en userId recibido del cliente para autorizar. Pruebas de aislamiento entre usuarios en endpoints protegidos.
- Secretos por configuración externa, no en Git ni logs. Minimizar datos personales y deportivos en eventos, trazas y respuestas.
- Migraciones Liquibase versionadas por servicio; no editar migraciones ya aplicadas salvo estrategia explícitamente aprobada. Probar migración e integridad con PostgreSQL real cuando corresponda.
- Fechas de instantes en UTC, zona horaria del usuario explícita cuando afecte a fechas deportivas. Unidades, cargas por mancuerna y totales deben modelarse sin ambigüedad.
- RunWar queda fuera del alcance inicial. El intercambio futuro de actividades exige consentimiento y contratos separados.

## 5. Desarrollo incremental y ADR

- Cada incremento debe producir una capacidad verificable. Evitar inicializar componentes sin utilidad para la tarea, aunque los módulos base ya existan.
- Una tarea que afecte varios servicios debe identificar propietarios, contratos y orden de implementación antes de cambiar código.
- ADR para cambios relevantes: contexto, decisión, alternativas, consecuencias y estado. Ejemplos: nuevos servicios, cambios de contratos incompatibles, mensajería crítica, seguridad o tecnología.
- No introducir nuevas dependencias, patrones distribuidos o cambios de arquitectura por iniciativa del Worker sin evaluación del Lead. Cambios significativos requieren aprobación humana.
- Mantener pruebas y configuración ejecutables por servicio y, cuando proceda, desde la raíz. El entorno de desarrollo y la infraestructura de producción no deben confundirse.

## 6. Pendientes explícitos

En el árbol revisado existen los cinco módulos Maven y sus pruebas de arranque, y hay una configuración Docker Compose local que inicia PostgreSQL y Keycloak; el script de inicialización configura la base y el rol de Keycloak. Compose no crea bases de dominio ni ejecuta sus migraciones. No se debe inferir que rutas, integración de Keycloak con las aplicaciones, Kafka o lógica de negocio estén implementadas por aparecer en documentos. Ver README para el alcance comprobado del entorno y docs/architecture para la propuesta pendiente de aprobación. La siguiente fase verificará migraciones, autenticación y registro real mediante incrementos separados.
