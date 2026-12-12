# Arquitectura objetivo

Los límites de los servicios y el uso de REST para el MVP están aprobados. El registro y el historial de fuerza ya se sirven por el gateway. La importación y la [analítica](analytics.md) son diseños futuros. Los contratos iniciales están en [contracts.md](contracts.md) y las decisiones en [ADR-0001](adr/0001-service-boundaries-and-data-ownership.md) y [ADR-0002](adr/0002-rest-and-domain-events.md).

## Servicios y fronteras

```mermaid
flowchart LR
    Client[Cliente móvil/web] -->|HTTPS REST + JWT| Gateway[api-gateway\nperímetro, rutas]
    Gateway -->|REST + JWT| User[user-service\nperfil y preferencias]
    Gateway -->|REST + JWT| Training[training-service\nregistro canónico]
    Integration[integration-service\nimportar, normalizar, deduplicar] -->|REST autenticado\ncrear sesión| Training
    Training -->|WorkoutRecorded\nKafka futuro| Kafka[(Kafka futuro)]
    Kafka --> Analytics[analytics-service\nproyecciones]
    OIDC[Keycloak\nidentidad y credenciales] -.->|OIDC/JWT| Client
    Gateway -.->|validar JWT| OIDC
    User -.->|validar JWT| OIDC
    Training -.->|validar JWT| OIDC
    Integration -.->|validar JWT| OIDC
```

El gateway es el punto de entrada, pero cada servicio protegido debe validar la identidad y autorizar propiedad del recurso. Keycloak es proveedor de identidad, no almacén de perfiles deportivos. La flecha Kafka muestra una integración prevista; hasta implementarla, el registro no debe depender de ella.

| Componente | Dueño de datos / persistencia | Responsabilidades y fronteras |
| --- | --- | --- |
| api-gateway | Sin base de datos de dominio | Enrutamiento y controles del perímetro; no replica reglas de propiedad ni accede a tablas de servicios. |
| user-service | PostgreSQL y credenciales/migraciones propias | Perfil deportivo, preferencias, objetivos y asociación con el identificador de sujeto OIDC. No almacena credenciales de autenticación. |
| training-service | PostgreSQL y credenciales/migraciones propias | Fuente canónica de sesiones y sus ejercicios/series; valida dueño y reglas del registro. |
| integration-service | PostgreSQL y credenciales/migraciones propias | Importaciones, normalización, deduplicación y estado de conectores. Solicita crear registros al training-service; no escribe su base. |
| analytics-service | PostgreSQL y credenciales/migraciones propias | Proyecciones derivadas y estadísticas. Consume hechos; no es fuente canónica ni escribe training-service. |
| Keycloak | Base `keycloak`, rol `keycloak` | Identidad, credenciales y emisión OIDC. La base/rol son de Keycloak, no datos de dominio de los servicios. |
| PostgreSQL local | Una instancia de desarrollo; bases y roles separados | Compose solo inicia PostgreSQL y Keycloak y crea la base/rol de Keycloak al inicializar un volumen vacío. No provisiona bases de dominio ni ejecuta migraciones de aplicación. |

Una instancia local PostgreSQL puede alojar varias bases aisladas. Cada servicio de dominio usa su propia base, usuario/credencial y changelog Liquibase; solo su propietario puede modificar sus tablas. La configuración de aplicación y la creación/migración de cada base quedan a cargo del ciclo de despliegue de ese dominio. Nunca compartir credenciales de aplicación ni consultar directamente datos de otro servicio.

## Flujos previstos y orden

1. **Arranque local de identidad**: Compose inicia PostgreSQL y Keycloak. El script de inicialización configura únicamente el rol y la base de Keycloak. Las bases de dominio y sus credenciales se preparan separadamente por servicio; Liquibase migra solo la base propia.
2. **Registro de entrenamiento**: cliente obtiene JWT OIDC y envía la operación al gateway. Gateway enruta al training-service. Este valida JWT, deriva el propietario del `sub` verificado, valida y persiste sesión, ejercicios y series dentro de su transacción local y responde. Ningún `userId` del cuerpo autoriza la escritura.
3. **Consulta de entrenamientos**: cliente consulta su colección/detalle mediante gateway. Training-service limita los resultados al sujeto autenticado y pagina la colección.
4. **Actividad importada**: integration-service recibe/importa, normaliza y deduplica datos y solicita la creación autorizada al training-service. Training conserva el registro canónico; integración no escribe su almacenamiento. El contrato de importación interno será distinto del POST público. Training comprobará la autorización del servicio y la vinculación verificada con el deportista. El [ADR-0004](adr/0004-garmin-integration.md) propone el flujo para Garmin, pendiente de verificar el acceso.
5. **Analítica eventual**: cuando Kafka se implemente, training-service publicará `WorkoutRecorded` y analytics-service consumirá el hecho de forma idempotente para actualizar proyecciones. La respuesta síncrona de registro no espera a analytics; no se presupone atomicidad PostgreSQL/Kafka ni entrega exactamente una vez. Evaluar outbox antes de exigir publicación fiable.

Orden de implementación sugerido: (a) decisión de límites y contratos; (b) configuración aislada de PostgreSQL, credenciales y migraciones para cada dominio; (c) identidad/autorización y REST de registro/consulta en training; (d) integración que usa el contrato de training; (e) evento, publicación fiable, consumo idempotente y proyecciones de analytics. Kafka y los flujos que dependen de él no son prerrequisito para el MVP REST.

La seguridad del MVP se describe en [ADR-0003](adr/0003-oidc-resource-security.md). La entrega de eventos queda pendiente. Ver [contratos REST y evento iniciales](contracts.md).
