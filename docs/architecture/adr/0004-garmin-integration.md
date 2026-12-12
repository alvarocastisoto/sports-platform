# ADR-0004 · Importación de actividades de Garmin

- Estado propuesto, pendiente de verificar los requisitos oficiales.
- Fecha 2026-12-12 · KAN-38.

## Contexto y acceso disponible

**Sports Platform no tiene acceso acreditado en las evidencias revisadas.** Ni KAN-38 ni el repositorio documentan una aprobación de Garmin para la aplicación. La configuración de `integration-service` y las variables y secretos declarados en el entorno de trabajo no identifican credenciales de Garmin. Podría existir una concesión fuera de este entorno. No se ha probado ninguna sincronización.

El 2026-12-12 el intento de consultar la [presentación del programa Garmin Connect](https://developer.garmin.com/gc-developer-program/overview/) falló en el navegador (`ERR_TUNNEL_CONNECTION_FAILED`) y por HTTP (403). Esto impidió leer la documentación y no permite inferir una denegación comercial. Las siguientes referencias del dominio de Garmin quedan pendientes de comprobar a esa fecha, incluida la vigencia de las rutas.

| Referencia pendiente | Evidencia necesaria para evaluar la integración |
| --- | --- |
| [FAQ del programa](https://developer.garmin.com/gc-developer-program/faq/) | Elegibilidad de la organización y el uso previsto, proceso de solicitud, costes o licencias por producto, condiciones para pasar de evaluación a producción y restricciones de almacenamiento y redistribución. |
| [Activity API](https://developer.garmin.com/gc-developer-program/activity-api/) | Tipos de sesión, identificadores estables, resúmenes o muestras, campos y unidades, formatos, historial recuperable y tratamiento de correcciones y bajas. |
| [Health API](https://developer.garmin.com/gc-developer-program/health-api/) | Métricas disponibles, granularidad, cobertura por dispositivo, permisos y condiciones de uso de cada categoría de salud. |

Para completar la investigación, registrar la fecha y la fuente de cada requisito comprobado. Si la información es restringida, solicitar confirmación a Garmin sobre el flujo de consentimiento y revocación, las credenciales de aplicación y usuario, su caducidad y renovación, los mecanismos de entrega y autenticación, las cuotas por aplicación o usuario, sus ventanas y la respuesta al excederlas. No se conocen cifras ni se garantiza la disponibilidad de ningún campo.

Antes de implementar, el responsable del producto debe acreditar la aprobación para la aplicación, la API y el entorno concretos, revisar los términos aplicables y confirmar la provisión segura de credenciales. Registrar solo referencias a la autorización, sin copiar secretos ni material restringido. La autorización del deportista se comprobará por separado.

## Decisión propuesta

Evaluar primero Activity para importar sesiones si su contrato permite representarlas fielmente. Dejar Health fuera del flujo inicial hasta justificar una finalidad y permisos específicos. Mantener el registro manual mientras falte acceso. El diseño sigue los [límites de los servicios](0001-service-boundaries-and-data-ownership.md), el [contrato REST interno previsto](0002-rest-and-domain-events.md) y la [identidad OIDC](0003-oidc-resource-security.md).

1. **Vinculación.** `integration-service` iniciará el flujo oficial desde una sesión autenticada. Asociará una solicitud de un solo uso al emisor y sujeto OIDC verificados. Al completarla, comprobará la correspondencia con esa solicitud y registrará la cuenta externa verificada, finalidad, permisos, versión del consentimiento y fecha. No pedirá la contraseña de Garmin. Custodiará los secretos de aplicación fuera de Git y los tokens cifrados con acceso limitado al conector.
2. **Sincronización.** Usar únicamente la modalidad de entrega autorizada y verificar el origen antes de procesar datos. Comprobar vínculo, generación y permisos en cada entrega y reintento. Procesar solo el intervalo consentido y disponible. Normalizar instantes a UTC y conservar unidades explícitas. Si faltan datos exigidos por training, dejar la sesión pendiente de conciliación sin inventar ejercicios, series ni cargas.
3. **Escritura.** Usar una operación REST interna distinta del POST público. `training-service` comprobará la identidad técnica, el permiso de importación y la vigencia del vínculo para el deportista antes de guardar. Derivará el propietario del vínculo verificado y rechazará cualquier discrepancia. Queda por acordar cómo acreditar esa vigencia entre servicios sin compartir tablas.
4. **Deduplicación.** Identificar cada sesión por propietario, proveedor, cuenta externa y actividad externa. La clave debe sobrevivir a la reconexión de la misma cuenta. Integración guardará el avance tras la confirmación de training. Training impondrá unicidad en la misma transacción que crea la sesión y devolverá el mismo identificador al repetir una entrega idéntica, incluso si se perdió la respuesta. Ante cambios de contenido o identificadores ambiguos, conciliar sin sobrescribir ediciones locales. La hora por sí sola no identifica una actividad.
5. **Recuperación.** Limitar los reintentos a fallos transitorios, con espera creciente y respetando las cuotas y las indicaciones del proveedor. Al agotar los intentos, detener el trabajo afectado y permitir su revisión. Si se pierde la autorización, suspender la importación.

## Revocación y privacidad

Al desconectar localmente o recibir una revocación válida del proveedor, invalidar el vínculo, incrementar su generación y cancelar los trabajos pendientes. Rechazar entregas de generaciones anteriores aunque se haya vuelto a conectar la cuenta. Retirar el acceso remoto por el mecanismo oficial disponible y eliminar las credenciales locales. Conciliar las escrituras en curso al revocar para detectar registros que se hayan confirmado durante la desconexión.

Limitar los datos al mínimo necesario para identificar y representar la sesión. Excluir rutas GPS, muestras biométricas y archivos originales de la persistencia inicial. Evitar datos deportivos, identificadores personales y tokens en registros de diagnóstico. Antes de activar la integración, definir plazos de conservación, borrado y tratamiento de las sesiones ya importadas y sus derivados según el consentimiento y los términos aplicables. Cada servicio aplicará el borrado en sus propios datos, incluidas las claves de deduplicación cuando corresponda.

## Alternativas y consecuencias

El registro manual sigue disponible sin depender de Garmin. Incorporar Health al mismo tiempo ampliaría el tratamiento de datos sin una finalidad definida. Se descartan los endpoints privados y la extracción de credenciales. Reutilizar el POST público confundiría la identidad del servicio con la del deportista y carecería de garantías frente a entregas repetidas.

La implementación queda para una tarea posterior. Deberá probar entregas concurrentes, pérdida de respuesta tras guardar, reconexión, intentos de importar para otro usuario, cuotas agotadas y revocación durante un reintento. El resultado esperado es una sola sesión por clave autorizada, sin exponer datos entre usuarios ni reanudar trabajos revocados.
