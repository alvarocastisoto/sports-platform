# Contratos iniciales

Estado: propuesta v0.1, no implementada ni aprobada. Contratos REST públicos atraviesan el gateway; el gateway enruta sin alterar la semántica. Base path sugerido: `/api/v1`. JSON usa nombres `camelCase`, fechas de instante ISO-8601 UTC y UUID como identificadores opacos.

## Autenticación y errores

Las operaciones requieren `Authorization: Bearer <JWT>` emitido por el proveedor OIDC configurado. Los servicios validan firma, emisor, vigencia y audiencia según la configuración del cliente; autorización de propiedad se basa en el `sub` verificado. El identificador de usuario es derivado del token, nunca aceptado como autoridad desde ruta o cuerpo. La importación futura usará un contrato interno separado y permisos de servicio específicos. Training deberá verificar la autorización de la importación para el deportista vinculado antes de persistir. El sujeto técnico identifica al servicio llamante y no determina el propietario. El mecanismo de vinculación queda pendiente de diseño.

Errores con `application/problem+json` (RFC 9457): `type`, `title`, `status`, `detail`, `instance` y `code` estable. No incluir tokens, secretos, SQL ni datos privados ajenos. Códigos HTTP previstos: `400` entrada inválida/paginación incorrecta, `401` token ausente o inválido, `403` operación no permitida, `404` recurso inexistente o no visible para ese sujeto, `409` conflicto de duplicado/invariante y `500` fallo inesperado con detalle genérico.

## Sesiones de entrenamiento (training-service)

### `POST /api/v1/workouts`

Crea una sesión propia. No admite `userId` ni dueño en el cuerpo. Respuesta `201 Created`, cabecera `Location: /api/v1/workouts/{workoutId}` y representación creada. Validar carga decimal no negativa, unidad explícita, repeticiones enteras positivas y RPE opcional en escala 1–10. Los campos y restricciones son propuesta inicial a confirmar con el dominio.

```json
{
  "performedAt": "2026-12-08T10:15:00Z",
  "exercises": [
    {
      "exerciseId": "f74251ed-b899-4f4d-975c-f3b71cd69b61",
      "sets": [
        { "repetitions": 8, "weight": 40.0, "weightUnit": "kg", "rpe": 7 }
      ]
    }
  ]
}
```

`exerciseId` representa la referencia propuesta si el MVP dispone de un catálogo inicial. KAN-19 definirá cómo obtiene el cliente un ejercicio válido o si la primera versión acepta un nombre en su lugar. El alcance del MVP no requiere un servicio de catálogo separado. Un registro admite varios ejercicios y cada ejercicio varias series. `performedAt` se almacena como instante UTC; zona local del usuario no se infiere. Acordar si peso representa carga total o por mancuerna antes de habilitar cargas con semántica ambigua.

### `GET /api/v1/workouts`

Devuelve resúmenes sin series de las sesiones propias, ordenadas por `performedAt` descendente y desempate estable por `workoutId`. Paginación propuesta basada en cursor:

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

Devuelve `200` con representación de la sesión propia, `404` si no existe o no pertenece al sujeto para evitar revelar existencia ajena. La respuesta incluye `workoutId` y los mismos campos del cuerpo de creación, con todos los ejercicios y sus series. KAN-20 publicará la representación definitiva en OpenAPI. Actualización y borrado quedan fuera del MVP.

## Hecho futuro `WorkoutRecorded`

Evento propuesto para analytics, cuando se implemente Kafka; no implica publicar datos actualmente. Esquema versionado y mínimo:

```json
{
  "eventId": "cd9d6f1c-3a8b-4632-9dd3-111111111111",
  "eventType": "WorkoutRecorded",
  "schemaVersion": 1,
  "occurredAt": "2026-12-08T10:15:01Z",
  "workoutId": "c09e0786-4f12-4562-9350-d8ab8a9b610f",
  "subjectId": "oidc-subject-opaque",
  "performedAt": "2026-12-08T10:15:00Z"
}
```

Clave Kafka propuesta: `workoutId`; destino/topic, política de retención, privacidad de `subjectId`, versionado compatible, outbox, reintentos, DLQ y reprocesamiento quedan por definir antes de implementación. La versión 1 permite contar sesiones y agruparlas por fecha. Las métricas de cargas y series requieren datos adicionales en un nuevo hecho o versión compatible, sin consultar la base de training. Consumidor deduplica por `eventId` y actualiza sus proyecciones idempotentemente; entrega al menos una vez es posible.

## Perfil propio (user-service)

`GET /api/v1/users/me` obtiene el perfil asociado al sujeto autenticado. Devuelve `200` con los datos del perfil o `404` si todavía no existe. La representación del perfil se definirá cuando el backlog incluya sus campos. El registro de sesiones no necesita consultar este contrato.
