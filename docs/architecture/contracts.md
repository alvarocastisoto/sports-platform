# Contratos iniciales

Las API de entrenamientos y perfil usan el prefijo `/api/v1` y JSON en camelCase. Los entrenamientos usan instantes ISO-8601 y UUID. El contrato OpenAPI se consulta con un access token en `GET /v3/api-docs` de cada servicio.

## Autenticación y errores

Las operaciones requieren `Authorization: Bearer <JWT>` emitido por el proveedor OIDC configurado. Los servicios validan firma, emisor, vigencia y audiencia según la configuración del cliente; autorización de propiedad se basa en el `sub` verificado. El identificador de usuario es derivado del token, nunca aceptado como autoridad desde ruta o cuerpo. La importación futura usará un contrato interno separado y permisos de servicio específicos. Training deberá verificar la autorización de la importación para el deportista vinculado antes de persistir. El sujeto técnico identifica al servicio llamante y no determina el propietario. El mecanismo de vinculación queda pendiente de diseño.

Errores con `application/problem+json` (RFC 9457): `type`, `title`, `status`, `detail`, `instance` y `code` estable. No incluir tokens, secretos, SQL ni datos privados ajenos. Códigos HTTP previstos: `400` entrada inválida/paginación incorrecta, `401` token ausente o inválido, `403` operación no permitida, `404` recurso inexistente o no visible para ese sujeto, `409` conflicto de duplicado/invariante y `500` fallo inesperado con detalle genérico.

## Catálogo privado de ejercicios (training-service)

Cada sujeto dispone de un catálogo independiente en `/api/v1/workouts/catalog`. La aplicación Ionic permite buscar, seleccionar una variante o crearla de forma explícita desde cada fila del entrenamiento. El texto libre sigue siendo válido.

| Operación | Resultado |
| --- | --- |
| `GET ?q=triceps` | `200` y lista de hasta 50 ejercicios activos propios, ordenada por nombre, variante y equipo. Búsqueda parcial literal por esos campos o alias. Sin filtro muestra los primeros 50. |
| `POST` | `201`, cabecera `Location` y ejercicio con su nuevo UUID `exerciseId`. |
| `GET /{exerciseId}` | `200` y ejercicio activo propio. |
| `PUT /{exerciseId}` | Sustituye los campos y alias conservando el UUID. Devuelve `200` y el ejercicio. |
| `DELETE /{exerciseId}` | `204` y baja lógica. Conserva los vínculos históricos. |

Ejemplo de alta o sustitución:

```json
{"name":"Press francés","variant":"Sentado","equipment":"Barra","aliases":["Tríceps"]}
```

El nombre es obligatorio. Nombre, consulta y cada alias admiten hasta 200 caracteres. Variante y equipo admiten hasta 100 caracteres y por defecto son cadenas vacías. Se permiten hasta 30 alias explícitos (por defecto ninguno). Un alias vacío, repetido o equivalente al nombre del mismo ejercicio devuelve `400`. Otro ejercicio puede compartir el alias. Repetir la combinación activa de nombre, variante y equipo del mismo sujeto devuelve `409 DUPLICATE_EXERCISE`. Un UUID ajeno, retirado o inexistente devuelve `404 EXERCISE_NOT_FOUND`.

Para comparar se descompone Unicode en NFD, se eliminan las marcas, se pasa a minúsculas con `Locale.ROOT`, se compactan espacios Unicode y se recortan los extremos. Se conservan los signos de puntuación. Por ejemplo, «TRÍCEPS» y «triceps» coinciden.

## Sesiones de entrenamiento (training-service)

La vista previa y el registro manual resuelven `exerciseName` con las mismas reglas. Una coincidencia exacta normalizada con el nombre o un alias de un solo ejercicio activo propio aporta su `exerciseId`. Si hay varias variantes coincidentes o ninguna coincidencia, el ID queda nulo y se conserva el texto sin crear entradas. El cliente puede elegir una variante enviando su UUID junto al nombre o alias correspondiente. Una discrepancia devuelve `400`. El detalle conserva el nombre registrado aunque cambie el catálogo. Las sesiones anteriores a la migración conservan sus nombres y series con ID nulo.

### `POST /api/v1/workouts/preview`

Requiere el mismo Bearer que el registro. Recibe `{"text":"Remo: 2x10 @ 12,5 kg por mancuerna"}`. Devuelve `200` con `exercises` en el formato de creación e `issues` con el número de línea (desde 1) y un mensaje por entrada inválida. El texto admite hasta 20 000 caracteres, 100 líneas y 300 caracteres por línea. Se ignoran líneas en blanco. La unidad y la modalidad son obligatorias. Se admite punto o coma decimal y la notación compacta `Remo 2x10 12.5 kg por mancuerna`.

El parser determinista admite hasta 100 ejercicios separados por saltos de línea o punto y coma. El punto final es opcional. Para nombres con números separados por espacios usa la sintaxis con dos puntos y `@`, por ejemplo `Remo 2: 3x8 @ 40 kg total`.

| Texto | Interpretación |
| --- | --- |
| `Press banca 10/8/6 con 80 kg total` | Tres series de 10, 8 y 6 repeticiones con la misma carga. |
| `Curl alterno 8x20 kg y 10/9/8 con 17,5 kg por mancuerna` | Una serie de 8 con 20 y tres con 17,5 por mancuerna. |
| `Remo 3x10 con 60 lb total RPE 8 y 6 con 65 lb total` | Tres series con RPE 8 y una sin RPE. |
| `Prensa 3x10 con 60 kg por lado` | Pide sustituir la carga por el total real con unidad. Se desconoce la resistencia de la máquina. |

Cada grupo unido por «y» necesita su unidad. Se admite una modalidad común al final o una por grupo. Si falta, se pide concretar `total` o `por mancuerna`, incluso si el catálogo identifica el ejercicio. El atajo repeticiones×peso se admite solo entre grupos, con hasta dos cifras enteras de carga para evitar separadores omitidos. En caso de duda escribe `8 con 120 kg total`. El RPE explícito se aplica solo al grupo correspondiente.

El cliente conserva el texto y todo el borrador si hay incidencias. Reintentar una entrada fallida no incorpora duplicados. Una entrada válida añade ejercicios, sin reemplazar ediciones manuales. La respuesta incluye `ambiguousExercises`, una lista de posiciones desde 1 dentro de los ejercicios devueltos que tienen varias coincidencias exactas. El formulario pide elegir una variante o confirmar el nombre escrito.

Una petición de corrección devuelve `exercises` vacío y `correction` con el destino y el cambio. Los índices empiezan en 1 y corresponden al borrador visible. Se admite una corrección por petición.

- `Cambia ejercicio 1 por Remo` devuelve `exerciseNumber`, `exerciseName` y el `exerciseId` si hay coincidencia única. En este caso `ambiguousExercises` se refiere al destino del borrador. Para nombres con cifras o símbolos especiales usa el campo manual.
- `Corrige ejercicio 1 serie 2 a 8 repeticiones` devuelve `exerciseNumber`, `setNumber` y `repetitions`.
- `Cambia ejercicio 1 serie 2 a 17,5 kg` devuelve `exerciseNumber`, `setNumber`, `weight` y `weightUnit`. Conserva la modalidad de la serie.

Los campos de corrección no aplicables quedan nulos. El cliente valida que existe el destino antes de aplicar el cambio. La vista previa nunca escribe en la base de datos. El alta o la edición con revisión se envía al confirmar desde el formulario.

### `POST /api/v1/workouts`

Crea una sesión propia. No admite `userId` ni dueño en el cuerpo. Respuesta `201 Created`, cabecera `Location: /api/v1/workouts/{workoutId}` y representación creada. Validar carga decimal no negativa, unidad explícita, repeticiones enteras positivas y RPE opcional en escala 1–10. Se admiten hasta 100 ejercicios con 100 series por ejercicio.

```json
{
  "performedAt": "2026-12-08T10:15:00Z",
  "exercises": [
    {
      "exerciseName": "Press de banca",
      "sets": [
        { "repetitions": 8, "weight": 40.0, "weightUnit": "kg", "weightMode": "TOTAL", "rpe": 7 }
      ]
    }
  ]
}
```

El nombre del ejercicio es obligatorio. La serie indica peso en `kg` o `lb`, con hasta tres decimales, y carga `TOTAL` o `PER_DUMBBELL`. El RPE admite un decimal. La hora se almacena como instante y se presenta en la zona del usuario.

### `GET /api/v1/workouts`

Devuelve resúmenes sin series de las sesiones propias, ordenadas por `performedAt` descendente y desempate estable por `workoutId`. Paginación basada en cursor:

`?limit=20&cursor=<opaque>` (límite predeterminado 20, máximo 100). Respuesta `200`:

```json
{
  "items": [
    {
      "workoutId": "c09e0786-4f12-4562-9350-d8ab8a9b610f",
      "performedAt": "2026-12-08T10:15:00Z"
    }
  ],
  "nextCursor": null
}
```

Cursor opaco y ligado al filtro/orden; una página vacía devuelve `items: []` y `nextCursor: null`. Parámetros inválidos reciben `400`. No incluir registros ajenos aunque se manipule cursor.

### `GET /api/v1/workouts/{workoutId}`

Devuelve `200` con representación de la sesión propia, `404` si no existe o no pertenece al sujeto para evitar revelar existencia ajena. La respuesta incluye `workoutId`, `revision` y los mismos campos del cuerpo de creación, con todos los ejercicios y sus series. El alta devuelve el mismo detalle. La revisión inicial es 1, también para las sesiones anteriores a la migración. La lista conserva su formato y el cliente obtiene la revisión del detalle que muestra antes de modificarlo.

### `PUT /api/v1/workouts/{workoutId}?revision=N`

Sustituye fecha, ejercicios y series de una sesión propia con el cuerpo y las validaciones del alta. Devuelve `200` con el mismo UUID y la revisión N+1, incluso si el contenido es idéntico. Cada pareja exacta de identificador y nombre del detalle anterior puede conservarse una vez por aparición, aunque el ejercicio haya cambiado de nombre, se haya retirado o el texto libre siga sin vínculo. Los cambios y las filas nuevas se resuelven contra el catálogo privado actual. Un fallo en cualquier fila revierte también la fecha, la revisión y las series anteriores.

### `DELETE /api/v1/workouts/{workoutId}?revision=N`

Tras confirmación del usuario, elimina la sesión y sus filas dependientes. Devuelve `204` sin cuerpo. En la misma transacción se guarda únicamente el UUID y la revisión terminal N+1 en `workout_deletions`. El borrado no modifica el catálogo.

Ambas operaciones comparan en la base de datos el UUID, el propietario del JWT y la revisión vista por el cliente. La revisión es un entero positivo obligatorio. Si falta o es inválida se devuelve `400 INVALID_REQUEST`. Una sesión ajena, inexistente o eliminada devuelve `404 WORKOUT_NOT_FOUND`. Una revisión obsoleta de una sesión propia vigente devuelve `409 WORKOUT_REVISION_CONFLICT`. El cliente conserva el borrador ante un conflicto hasta que el usuario decida descartarlo y recargar. Nunca reintenta automáticamente con una revisión nueva. Después de una modificación se vuelve a consultar el historial desde la primera página y se recalcula el resumen al entrar en Inicio.

## Eventos de sesión v1

Training publica JSON UTF-8 en `training.workouts.v1` con el UUID de sesión como clave de texto. [ADR-0005](adr/0005-workout-outbox.md) detalla entrega, retención y recuperación. Este contrato solo se aplica a sesiones confirmadas. La vista previa y el catálogo no emiten eventos.

```json
{
  "eventId": "cd9d6f1c-3a8b-4632-9dd3-111111111111",
  "eventType": "WorkoutRecorded",
  "schemaVersion": 1,
  "occurredAt": "2026-12-08T10:15:01Z",
  "workoutId": "c09e0786-4f12-4562-9350-d8ab8a9b610f",
  "revision": 1,
  "subjectId": "oidc-subject-opaque",
  "performedAt": "2026-12-08T10:15:00Z",
  "exercises": [{
    "exerciseId": null,
    "exerciseName": "Press de banca",
    "sets": [{"repetitions": 8, "weight": 40.000, "weightUnit": "kg", "weightMode": "TOTAL", "rpe": null}]
  }]
}
```

- `WorkoutRecorded` lleva la revisión 1. `WorkoutUpdated` tiene la misma forma y una revisión mayor. Ambas son instantáneas completas y ordenadas. El sujeto opaco procede del sub validado del único emisor. El nombre registrado permite mostrar la variante histórica y agrupar nombres sin UUID. El UUID del catálogo y el RPE pueden ser nulos. Se mantienen los decimales, unidades y modalidades del registro. Se excluyen tokens, perfil, alias y texto del parser.
- `WorkoutDeleted` lleva únicamente los seis primeros campos del ejemplo con el tipo correspondiente y la revisión terminal N+1. Es un hecho JSON con valor, incluso para borrados históricos sin sujeto. Retirar por UUID global y conservar la marca terminal.
- `occurredAt` indica la generación del hecho en UTC, también durante una carga histórica. `performedAt` es el instante deportivo. El UUID del evento se conserva en reintentos. Deduplicar por `eventId` y aplicar solo revisiones mayores por `workoutId`, incluso tras un salto de revisión. No asumir orden de llegada ni reactivar sesiones borradas.
- `schemaVersion` es independiente de la revisión. Admitir campos opcionales nuevos en v1 e ignorar los desconocidos. Un cambio incompatible requiere otra versión y topic, con transición coordinada de consumidores.

## Carreras manuales v1

Training expone `/api/v1/workouts/runs`. El recurso identifica el deporte y comparte la autenticación y las reglas de propiedad de fuerza. Cada historial se pagina por separado. La migración 0006 guarda el origen `MANUAL` en el servidor. KAN-37 podrá reutilizar la representación normalizada de distancia, inicio y tiempos para FIT, GPX y TCX. La identificación externa, deduplicación y autorización de importación corresponden al futuro flujo de integración.

| Operación relativa | Respuesta |
| --- | --- |
| `POST` | 201 con detalle y Location |
| `GET ?limit=20&cursor=…` | 200 con `items` de detalle y `nextCursor` opaco o nulo. Omitir cursor al inicio. Límite de 1 a 100, por defecto 20, orden descendente por inicio y UUID |
| `GET /{runId}` | 200 con detalle |
| `PUT /{runId}?revision=N` | 200 con sustitución completa y revisión incrementada |
| `DELETE /{runId}?revision=N` | 204 y revisión terminal |

Ejemplo sintético para alta o edición

```json
{"performedAt":"2026-03-05T07:29:23+01:00","distanceMeters":5250,"elapsedSeconds":1575,"movingSeconds":1470}
```

El inicio requiere fecha, hora y desplazamiento ISO y se devuelve en UTC (años 0001 a 9999). Ionic usa la hora local del dispositivo. La distancia y la duración total con pausas son enteros positivos de 32 bits. El tiempo en movimiento se admite ausente o nulo y, si se proporciona, debe ser positivo y como máximo igual a la duración total. Ionic acepta km con coma o punto y hasta tres decimales y tiempos en mm:ss o h:mm:ss.

El detalle añade `runId`, `revision` desde 1, `elapsedPaceSecondsPerKm` y `movingPaceSecondsPerKm`. El servidor calcula cada ritmo como 1000 × segundos del tipo correspondiente / metros. El ejemplo devuelve 300 y 280 s/km. Sin tiempo en movimiento, ese tiempo y su ritmo son nulos. Solo la presentación redondea al segundo.

Los errores son 400 `INVALID_REQUEST` para datos o paginación inválidos, 401 sin autenticación, 404 `RUN_NOT_FOUND` para carreras ajenas o inexistentes y 409 `RUN_REVISION_CONFLICT` si la revisión positiva enviada ha quedado obsoleta.

## Eventos de carrera v1

Kafka usa `training.runs.v1`, clave textual UUID de carrera y JSON UTF-8. Fuerza conserva `training.workouts.v1` y sus mensajes. Los tres hechos de carrera incluyen `eventId` UUID estable en reintentos, `eventType`, `schemaVersion` 1, `occurredAt` UTC, `runId` y `revision`.

- `RunRecorded` y `RunUpdated` añaden la instantánea completa con `subjectId`, `performedAt` UTC, `distanceMeters`, `elapsedSeconds` y, solo si se conoce, `movingSeconds`. La ausencia en una actualización elimina el valor anterior.
- `RunDeleted` solo contiene los seis campos comunes. El borrado es terminal incluso si llega antes que el alta.
- La entrega admite duplicados y desorden. Deduplicar por evento y conservar la mayor revisión por carrera. Para agregados, aplicar las [reglas de cobertura y ritmo](analytics.md) sobre las medidas originales.

## Perfil propio (user-service)

`GET /api/v1/users/me` devuelve `200` con el perfil del sujeto autenticado. Si aún no lo ha guardado, responde con estos valores sin crear una fila:

```json
{ "timeZone": "UTC", "unitSystem": "METRIC", "sports": [], "goals": [] }
```

`PUT /api/v1/users/me` crea o sustituye el perfil completo en una operación atómica. Devuelve `200` con los datos guardados. Los cuatro campos son obligatorios:

```json
{
  "timeZone": "Europe/Madrid",
  "unitSystem": "METRIC",
  "sports": ["Natación", "Carrera"],
  "goals": ["Nadar dos veces por semana", "Correr 5 km"]
}
```

La zona debe pertenecer al catálogo IANA del JDK. Las unidades admitidas son `METRIC` (kg, km) e `IMPERIAL` (lb, mi). Cada lista conserva el orden y admite hasta 10 textos de una sola línea, sin caracteres de control, de hasta 50 caracteres por deporte y 200 por objetivo. Se eliminan los espacios exteriores y se rechazan entradas vacías o repetidas. Para borrar una lista, envía `[]`.

Los campos desconocidos, incluidos identificadores de usuario, y los valores inválidos devuelven `400` con código `INVALID_PROFILE`. Sin un Bearer válido se recibe `401`. Solo el `sub` verificado identifica al propietario. El servicio guarda las preferencias sin modificar las sesiones ni consultar la base de training.

## Resumen propio de fuerza (analytics-service)

`GET /api/v1/analytics/summary` requiere Bearer y los parámetros locales `from`, `to`, `zone` y `bucket`. Véanse [fórmulas, ejemplo y períodos](analytics.md). El gateway conserva la consulta y el token. Analytics valida de nuevo la firma, el emisor, la audiencia, la vigencia y el sujeto. Solo consulta su proyección por el `sub` verificado. Responde con 200 incluso sin cobertura, 400 `INVALID_REQUEST` ante una ventana inválida o 401 sin token válido. El contrato de eventos v1 permanece intacto.
