# ADR-0005 · Importación de actividades de Garmin

- Estado propuesto. Investigación bloqueada para Activity API y Health API.
- KAN-38 · Creado el 2026-12-12 y revisado el 2026-12-13.

## Contexto y acceso disponible

**No se ha acreditado acceso de Sports Platform a Activity API ni a Health API.** KAN-38 y el repositorio no aportan confirmación de Garmin. La configuración de `integration-service` no declara credenciales del proveedor. Puede existir autorización fuera de este entorno. No se han solicitado datos de deportistas ni probado sincronizaciones.

El 2026-12-13, al repetir la comprobación del día anterior, el proxy rechazó con HTTP 403 el túnel CONNECT a `developer.garmin.com` para las cuatro rutas de la tabla. El rechazo ocurrió antes de recibir respuesta del portal. Por tanto, sigue sin conocerse la vigencia de esas páginas y el resultado no indica una denegación de Garmin.

## Fuentes oficiales verificadas el 2026-12-13

| Fuente de Garmin | Qué acredita | Límite de la evidencia |
| --- | --- | --- |
| [Perfil FIT, mensaje session](https://github.com/garmin/fit-python-sdk/blob/055f54749df93bf73179eadcf4c3505dc1305192/garmin_fit_sdk/profile.py#L4747-L5082) | El formato distingue deporte, modalidad, inicio, tiempo transcurrido y de cronómetro (s), distancia (m) y frecuencia cardiaca media (latidos/min). | La definición de un campo no garantiza su presencia en una sesión ni que Activity entregue un archivo FIT. |
| [Perfil FIT, mensaje set](https://github.com/garmin/fit-python-sdk/blob/055f54749df93bf73179eadcf4c3505dc1305192/garmin_fit_sdk/profile.py#L14520-L14655) | Puede representar duración (s), repeticiones, peso (kg), tipo de serie, categoría y subtipo. | Antes de mapear una serie hay que resolver el ejercicio y la interpretación de la carga, incluida la distinción entre peso total y por mancuerna. |
| [Cliente oficial de Personal API](https://github.com/garmin/connect-personal-api-python/blob/958ef5883ba3b74f1b27a5c00dafc4e96351e723/README.md#L1-L18) y [ejemplos de consulta](https://github.com/garmin/connect-personal-api-python/blob/958ef5883ba3b74f1b27a5c00dafc4e96351e723/README.md#L162-L174) | El cliente intercambia una clave personal por un token de portador. Permite filtrar actividades por fecha inicial y tipo, consultar detalles y descargar archivos. | Es otro producto. Sus ejemplos no acreditan autorización multiusuario, cuotas ni profundidad histórica de Activity o Health. Se excluye del diseño. |

## Evidencia pendiente para Activity y Health

Las siguientes rutas son referencias por comprobar. Para resolver cada punto, registrar la fuente oficial, la fecha, el producto y el entorno al que aplica la respuesta. Si la documentación es restringida, obtener confirmación de Garmin y conservar solo la referencia autorizada.

| Referencia sin verificar | Preguntas pendientes |
| --- | --- |
| [Programa Garmin Connect](https://developer.garmin.com/gc-developer-program/overview/) | ¿Es elegible este uso multiusuario? ¿Cómo se solicita acceso y qué distingue evaluación de producción? ¿Qué credenciales se emiten y cómo se renuevan o revocan? |
| [FAQ](https://developer.garmin.com/gc-developer-program/faq/) | ¿Qué licencias, costes y condiciones de conservación o redistribución aplican por producto? ¿Qué cuotas, ventanas y respuestas al exceso se establecen por aplicación o usuario? No se presupone gratuidad. |
| [Activity API](https://developer.garmin.com/gc-developer-program/activity-api/) | ¿Qué permisos concede y retira el deportista? ¿Cómo se autentican las entregas? ¿Hay recuperación anterior al vínculo, con qué antigüedad y tamaño de intervalo? ¿Qué deportes, identificadores, formatos, resúmenes, muestras, series de fuerza, correcciones y bajas se entregan? |
| [Health API](https://developer.garmin.com/gc-developer-program/health-api/) | ¿Qué métricas, unidades y granularidad se ofrecen por dispositivo? ¿Qué consentimiento, mecanismos de entrega, revocación y límites históricos corresponden a cada categoría? |

Antes de implementar, el responsable del producto debe acreditar la aprobación para la aplicación, la API y el entorno concretos, revisar los términos aplicables y confirmar la provisión segura de credenciales. Registrar solo referencias a la autorización, sin copiar secretos ni material restringido. La autorización del deportista se comprobará por separado.

## Decisión propuesta

Evaluar primero Activity para importar sesiones si su contrato permite representarlas fielmente. Dejar Health fuera del flujo inicial hasta justificar una finalidad y permisos específicos. Mantener el registro manual mientras falte acceso. El diseño sigue los [límites de los servicios](0001-service-boundaries-and-data-ownership.md), el [contrato REST interno previsto](0002-rest-and-domain-events.md) y la [identidad OIDC](0003-oidc-resource-security.md).

1. **Vinculación.** `integration-service` iniciará el flujo oficial desde una sesión autenticada. Asociará una solicitud de un solo uso al emisor y sujeto OIDC verificados. Al completarla, comprobará la correspondencia con esa solicitud y registrará la cuenta externa verificada, finalidad, permisos, versión del consentimiento y fecha. No pedirá la contraseña de Garmin. Custodiará los secretos de aplicación fuera de Git y los tokens cifrados con acceso limitado al conector.
2. **Sincronización.** Usar únicamente la modalidad de entrega autorizada y verificar el origen antes de procesar datos. Comprobar vínculo, generación y permisos en cada entrega y reintento. Procesar solo el intervalo consentido y disponible. Normalizar instantes a UTC y conservar unidades explícitas. Si faltan datos exigidos por training, dejar la sesión pendiente de conciliación sin inventar ejercicios, series ni cargas.
   - **Histórico.** Mantener desactivada la carga retrospectiva hasta confirmar que existe y que el consentimiento la cubre. Si se permite, importar solo la intersección del período solicitado, consentido y recuperable. Dividirlo según los límites documentados y guardar el avance por vínculo tras confirmar cada tramo. Reanudar desde el último tramo confirmado y compartir la clave de deduplicación con las entregas nuevas. Mostrar como pendiente cualquier hueco sin verificar.
3. **Escritura.** Usar una operación REST interna distinta del POST público. `training-service` comprobará la identidad técnica, el permiso de importación y la vigencia del vínculo para el deportista antes de guardar. Derivará el propietario del vínculo verificado y rechazará cualquier discrepancia. Queda por acordar cómo acreditar esa vigencia entre servicios sin compartir tablas.
4. **Deduplicación.** Identificar cada sesión por propietario, proveedor, cuenta externa y actividad externa. La clave debe sobrevivir a la reconexión de la misma cuenta. Integración guardará el avance tras la confirmación de training. Training impondrá unicidad en la misma transacción que crea la sesión y devolverá el mismo identificador al repetir una entrega idéntica, incluso si se perdió la respuesta. Ante cambios de contenido o identificadores ambiguos, conciliar sin sobrescribir ediciones locales. La hora por sí sola no identifica una actividad.
5. **Recuperación.** Limitar los reintentos a fallos transitorios, con espera creciente y respetando las cuotas y las indicaciones del proveedor. Al agotar los intentos, detener el trabajo afectado y permitir su revisión. Si se pierde la autorización, suspender la importación.

## Revocación y privacidad

Al desconectar localmente o recibir una revocación válida del proveedor, invalidar el vínculo, incrementar su generación y cancelar los trabajos pendientes. Rechazar entregas de generaciones anteriores aunque se haya vuelto a conectar la cuenta. Retirar el acceso remoto por el mecanismo oficial disponible y eliminar las credenciales locales. Conciliar las escrituras en curso al revocar para detectar registros que se hayan confirmado durante la desconexión.

Limitar los datos al mínimo necesario para identificar y representar la sesión. Excluir rutas GPS, muestras biométricas y archivos originales de la persistencia inicial. Evitar datos deportivos, identificadores personales y tokens en registros de diagnóstico. Antes de activar la integración, definir plazos de conservación, borrado y tratamiento de las sesiones ya importadas y sus derivados según el consentimiento y los términos aplicables. Cada servicio aplicará el borrado en sus propios datos, incluidas las claves de deduplicación cuando corresponda.

## Alternativas y consecuencias

El registro manual sigue disponible sin depender de Garmin. Incorporar Health al mismo tiempo ampliaría el tratamiento de datos sin una finalidad definida. Se descartan los endpoints privados y la extracción de credenciales. Reutilizar el POST público confundiría la identidad del servicio con la del deportista y carecería de garantías frente a entregas repetidas.

La implementación queda para una tarea posterior. Deberá probar entregas concurrentes, pérdida de respuesta tras guardar, reconexión, intentos de importar para otro usuario, cuotas agotadas y revocación durante un reintento. El resultado esperado es una sola sesión por clave autorizada, sin exponer datos entre usuarios ni reanudar trabajos revocados.
