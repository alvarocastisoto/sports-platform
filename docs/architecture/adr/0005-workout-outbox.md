# ADR-0005 · Entrega de hechos de fuerza

Estado propuesto para KAN-32, 13 de diciembre de 2026. Concreta [ADR-0002](0002-rest-and-domain-events.md) y respeta [ADR-0001](0001-service-boundaries-and-data-ownership.md).

## Contexto y decisión

Training es dueño de la sesión. REST necesita confirmar la escritura aunque Kafka o analytics estén caídos. Un envío previo al commit puede anunciar una operación revertida. Un envío directo posterior puede perderse entre el commit y el envío. Elegimos una outbox en PostgreSQL y un publicador por sondeo. CDC exigiría operar un conector adicional. Una transacción Kafka por sí sola no incluye la base.

La migración 0005 añade una fila única por sesión y revisión sin FK a la sesión eliminable. La misma transacción guarda el JSON del [contrato v1](../contracts.md#eventos-de-sesión-v1) desde los datos persistidos o la revisión terminal. El publicador procesa hasta 50 filas por ciclo con un segundo entre ciclos. Cada envío toma su propia transacción y bloquea solo una fila de la cola con `FOR UPDATE SKIP LOCKED`. Ocupa una conexión mientras espera al broker. Se debe reservar capacidad del pool para REST. No hay llamadas entre servicios.

El cliente idempotente espera `acks=all` con 5 s para obtener metadatos o búfer, 10 s de entrega y 12 s de espera del futuro. Solo la confirmación permite marcar la fila. Si el proceso cae antes de confirmar PostgreSQL, el registro vuelve a ser elegible con idéntico contenido e identificador. La entrega es al menos una vez, sujeta a recuperación de la infraestructura y atención a cuarentena. Una réplica local no garantiza supervivencia a pérdida de disco.

## Extensión a carreras en KAN-36

La migración 0006 añade una cola independiente para [carreras v1](../contracts.md#eventos-de-carrera-v1). Así un publicador anterior de fuerza nunca lee datos de carrera. Las dos colas reutilizan el algoritmo de entrega, caducidad y recuperación. Los indicadores de carrera son `runPublicationJob`, `training.run.outbox.acks` y `training.run.outbox.failures`. Para consultar, reactivar o reconstruir carreras con las sentencias anteriores, sustituir `workout_outbox`, `workouts`, `workout_deletions` y `workout_id` por `run_outbox`, `runs`, `run_deletions` y `run_id` respectivamente. Ambos trabajos comparten los indicadores de configuración de publicación y carga histórica.

## Operación y recuperación

- En Compose se usa Apache Kafka 4.4.0 en KRaft con un nodo, volumen y creación automática de topics. El listener externo se limita a loopback. En producción hay que precrear `training.workouts.v1`, aplicar TLS, autenticación, ACL de escritura solo para training y lectura solo para consumidores autorizados, replicación suficiente y mínimo de réplicas sincronizadas. Configurar al menos 4 MiB por mensaje en broker, réplicas y consumidor para las 10 000 series admitidas.
- Usar retención por tiempo de siete días en Kafka, con limpieza por segmentos. Evitar compactación por clave porque puede llegar tarde una revisión inferior. La tarea horaria retira filas publicadas hace más de siete días. Pendientes y cuarentena requieren seguimiento hasta resolverlas, incluso si se borró la sesión. Los nombres y medidas históricos pueden permanecer durante estas ventanas. Restringir acceso a datos y copias, revisar plazos antes de producción.
- Tras un fallo se termina el ciclo y se programa la fila a los 2, 4, 8 segundos y así sucesivamente hasta 512 s. Al fallo 12 se aísla en PostgreSQL, que sigue disponible aunque Kafka no lo esté. Se pueden publicar revisiones posteriores. Alertar por fallos, cuarentena y retraso. Con un token válido, el componente `/actuator/health/workoutPublicationJob` pasa a `DEGRADED` con fallos pendientes o antigüedad superior a cinco minutos. El health global conserva `UP` si la base y demás dependencias están sanas. El componente mide la entrega pendiente, no sondea Kafka en vacío. Micrometer registra `training.outbox.acks` y `training.outbox.failures` por intento. Los detalles no se exponen públicamente.
- Inspeccionar desde la base propia de training con un rol operativo autorizado. Una vez corregida la causa, sustituir el parámetro de psql por el UUID afectado. El procedimiento conserva el JSON original.

```sql
SELECT quarantined, attempts, count(*), min(created_at)
FROM workout_outbox WHERE published_at IS NULL GROUP BY quarantined, attempts;

SELECT event_id FROM workout_outbox WHERE quarantined;
UPDATE workout_outbox SET attempts = 0, quarantined = false, next_attempt_at = now()
WHERE event_id = :'event_id' AND quarantined AND published_at IS NULL;
```

## Recuperación inicial y reconstrucción

1. Migrar todos los escritores a esta versión. En una instancia de training arrancar con `--training.outbox.backfill-enabled=true` y quitar el argumento tras la carga. Repetir tras una interrupción. Cada lote recorre hasta 100 UUID en una transacción. Un bloqueo compartido de la cabecera estabiliza las series. Se encola solo la última revisión disponible de cada sesión y los borrados de `workout_deletions`. La restricción única impide duplicar filas retenidas, también en cuarentena. No se inventan revisiones perdidas.
2. Para releer dentro de la ventana, usar offsets anteriores o un grupo nuevo. Si falta historial, iniciar la proyección vacía con un grupo nuevo desde el principio de los datos disponibles. Antes de la carga del paso 1, con el publicador detenido, ejecutar en training la siguiente sentencia para reenviar las revisiones vigentes que aún conservan marca de entrega. Después iniciar training con la carga habilitada. Esto también permite recuperar un topic perdido. Las revisiones purgadas se regeneran con otro eventId y el mismo par de sesión y revisión.

```sql
UPDATE workout_outbox o SET published_at = NULL, attempts = 0, next_attempt_at = now()
WHERE published_at IS NOT NULL AND (
    EXISTS (SELECT 1 FROM workouts w WHERE w.id = o.workout_id AND w.revision = o.revision)
 OR EXISTS (SELECT 1 FROM workout_deletions d WHERE d.workout_id = o.workout_id AND d.revision = o.revision)
);
```

3. Comprobar que se vacía la cola, resolver cuarentenas y verificar el avance de offsets antes de cambiar de proyección. KAN-33 implementará el consumidor en su propia base. Debe deduplicar y guardar la revisión máxima junto con la modificación de la proyección en una transacción local antes de confirmar offsets. Conservar la marca terminal aunque el borrado llegue primero.
