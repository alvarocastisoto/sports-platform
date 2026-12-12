# ADR-0002: REST síncrono y eventos de dominio

- Estado: aprobada para el MVP el 12 de diciembre de 2026.
- Fecha: 2026-12-08.

## Contexto

El MVP necesita confirmar de inmediato el registro y consultar sesiones propias. La integración externa debe preservar training-service como fuente canónica; analytics puede tolerar proyecciones retrasadas. No se debe incorporar Kafka a cada operación CRUD ni atribuir atomicidad a PostgreSQL y Kafka.

## Decisión

Usar REST síncrono para crear/consultar sesiones a través del gateway y para la solicitud autenticada de integration-service a training-service. Training-service valida JWT y propiedad en el contrato público. La importación usará otro contrato y deberá acreditar la autorización para el deportista vinculado. Training responde sin esperar a analytics. Proponer `POST /api/v1/workouts`, `GET /api/v1/workouts` paginado y `GET /api/v1/workouts/{workoutId}` como contratos MVP.

Cuando mensajería se implemente, training-service emitirá `WorkoutRecorded` para analytics, que consumirá de forma idempotente y eventual. El evento lleva identificador, tipo, versión, tiempos e identificadores mínimos. Antes de exigir fiabilidad de publicación, decidir outbox transaccional, reintentos, DLQ, retención y reprocesamiento en un ADR/plan de implementación. No asumir entrega exactamente una vez.

## Alternativas

- Kafka para crear cada sesión y responder después: descartado para MVP por complejidad y semántica asíncrona innecesaria en una operación que requiere respuesta inmediata.
- Acceso de analytics a la base de training: descartado, rompe propiedad y acopla despliegues.
- Publicación directa sin estrategia de consistencia junto con la transacción: no aprobada como mecanismo fiable; existe ventana de pérdida/fallo entre commit y publicación.

## Consecuencias

El REST hace explícitos autenticación, errores, validación y paginación. Analytics acepta retraso y puede reconstruirse desde eventos solo si se define retención/replay adecuado. La publicación y el consumo Kafka siguen pendientes y no son requisito para habilitar el REST MVP. La seguridad para identidad de servicio y el nivel de garantía del evento deben concretarse antes de integrar productores/consumidores.
