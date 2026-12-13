# Analítica de fuerza

Analytics consume las sesiones de fuerza de training y calcula el resumen al consultar su proyección local. Los resultados reflejan las revisiones ya recibidas. La visualización corresponde a KAN-34.

## Fuerza

Dentro de cada usuario, comparar por `exerciseId` y modalidad de carga. El UUID identifica una variante concreta y permanece estable tras editar o retirar el ejercicio. Mostrar el `exerciseName` guardado en cada sesión. La [normalización del catálogo](contracts.md#catálogo-privado-de-ejercicios-training-service) se aplica en training al registrar la sesión. No volver a resolver alias en analytics ni fusionar UUID por similitud de nombre.

Para el histórico sin UUID y los nombres libres o ambiguos, mantener una serie separada por nombre recortado y modalidad, conservando acentos y mayúsculas. No inferir sinónimos, lateralidad ni el número de mancuernas.

- Convertir libras a kilogramos multiplicando por 0,45359237. Calcular con decimales y redondear únicamente al presentar el resultado.
- Para `TOTAL`, sumar repeticiones por carga en kg de cada serie. Es volumen de carga externa en kg·repetición. Para `PER_DUMBBELL` publicar el mismo cálculo por mancuerna en otra serie. No duplicar el peso ni mezclar modalidades.
- Récord de carga registrada por ejercicio y modalidad: máximo peso observado. Conservar repeticiones, fecha e identificador de sesión. En empates gana el primer instante y después el UUID menor. Actualizar el récord solo al superar el anterior.
- Publicar por separado el mejor levantamiento de una repetición. Para la estimación de 1RM por Epley usar `kg × (1 + repeticiones / 30)`. Como convención del producto solo entran series de 2 a 10 repeticiones con carga positiva y RPE informado de 9 a 10. Indicar que es una estimación y devolver el máximo elegible por período. Si no hay series elegibles, devolver nulo.
- Progreso absoluto = valor actual menos anterior. Progreso relativo = diferencia dividida por el anterior y multiplicada por 100. Con base cero o desconocida omitir el porcentaje. Mostrar sesiones y series elegibles frente a las observadas.

Caso de aceptación: 8 repeticiones con 30 kg totales y RPE 9 aportan 240 kg·repetición y una estimación de 38 kg. Una serie de 10 con 12 kg por mancuerna aporta 120 por mancuerna y queda fuera de ese total. Sin RPE sigue contando para el volumen.

## Carrera y calendario

Los datos futuros de carrera deben aportar distancia en metros, instante UTC y duración en segundos, distinguiendo tiempo transcurrido de tiempo en movimiento. El ritmo en segundos por km se calcula como `1000 × suma(segundos) / suma(metros)` sobre actividades con ambas medidas positivas del mismo tipo. La distancia acumulada admite actividades con distancia válida aunque falte la duración. Informar cuántas actividades entran en cada métrica. No imputar valores faltantes ni incluir dos veces una actividad importada.

Ejemplo de referencia: 1 km en 300 s y 3 km en 1080 s producen 4 km y 345 s/km. Si solo se conoce la duración de la primera, el ritmo es 300 s/km con cobertura de una de dos actividades.

Agrupar por semana ISO desde el lunes o mes natural en una zona IANA explícita. Usar intervalos cerrados al inicio y abiertos al final, convirtiendo cada límite local a UTC por separado. Asignar la actividad a su instante de inicio. Comparar períodos completos de igual granularidad y marcar períodos parciales. Un período sin cobertura devuelve nulo. Cero representa una observación confirmada.

## Interfaz REST

`GET /api/v1/analytics/summary?from=2026-11-30&to=2026-12-07&zone=Europe%2FMadrid&bucket=week` requiere Bearer. Fechas locales, intervalo de hasta 366 días, granularidad `week` o `month`. Rechazar zona, fechas o granularidad inválidas con 400. La identidad procede solo del token validado. Sin token válido devolver 401. El cliente ECharts recibe datos ordenados y representa huecos para los nulos. Los cálculos pertenecen al servicio.

```json
{
  "zone": "Europe/Madrid",
  "bucket": "week",
  "periods": [{
    "from": "2026-11-30",
    "to": "2026-12-07",
    "partial": false,
    "sessions": 1,
    "strength": [{
      "exerciseName": "Press de banca",
      "weightMode": "TOTAL",
      "volumeKgReps": 240,
      "estimatedOneRepMaxKg": 38,
      "bestSingleKg": null,
      "maxLoadKg": 30,
      "eligibleSets": 1,
      "observedSets": 1
    }],
    "running": null
  }]
}
```

## Datos y límites de confianza

Training publica los [hechos de fuerza v1](contracts.md#eventos-de-sesión-v1). El [ADR-0005](adr/0005-workout-outbox.md) define entrega y reconstrucción. KAN-33 implementa la proyección idempotente en la base propia de analytics. Cada revisión reemplaza la contribución anterior y el borrado la retira definitivamente. No consultar tablas de training ni almacenar texto de entrada, credenciales o rutas GPS.

## Lectura del resumen

El ejemplo anterior muestra los campos principales. El esquema completo está en `GET /v3/api-docs` del servicio con Bearer. Cada período incluye `sets` y `sessions` sin duplicar sesiones que tengan varios ejercicios. Sin observaciones, ambos contadores y `strength` son nulos. `running` permanece nulo hasta disponer de hechos de carrera.

- `strength` incluye el UUID opcional, el último nombre registrado en el período y la modalidad. Se ordena por primera aparición, con desempate por UUID de sesión y orden de serie. `loadRecord` y `bestSingle` conservan nombre histórico, sesión, instante, repeticiones y kg. `personalRecords` reúne los mejores levantamientos del intervalo consultado, incluidos sus extremos parciales. Sin sesiones es una lista vacía.
- `eligibleSessions` y `eligibleSets` indican cobertura de Epley frente a `observedSessions` y `observedSets`. Una sesión elegible tiene al menos una serie elegible en esa agrupación.
- `progress` compara volumen, cargas, estimación y recuentos con la misma agrupación del período inmediatamente anterior dentro de la consulta. `sessionProgress` y `setProgress` comparan recuentos globales. Se devuelven `absolute` y `percentage` por métrica. Sin base comparable el cambio es nulo. Con base cero solo es nulo el porcentaje. Una ventana recortada o aún sin concluir es parcial y no se compara. Nunca se saltan huecos.
- Se conserva la precisión decimal en pesos y volúmenes. El resultado de Epley y su diferencia se presentan con seis decimales y los porcentajes con dos, redondeando las mitades hacia fuera de cero.
