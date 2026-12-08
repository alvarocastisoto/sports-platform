# Sports Platform · Instrucciones para agentes

Estado: propuesta v0.1. Este archivo contiene las instrucciones comunes para agentes de desarrollo. Aplicar también las instrucciones específicas de la carpeta de trabajo, si existen, sin relajar las restricciones globales de seguridad o alcance.

## Antes de trabajar

1. Leer README.md, docs/standards/clean-code.md y docs/standards/architecture.md, además de las instrucciones AGENTS.md aplicables.
2. Inspeccionar código, POM, configuración y pruebas relevantes; comprobar el estado de Git cuando se disponga de un checkout. Leer la tarea Jira si está disponible; si no, usar la petición del propietario y registrar la limitación.
3. No asumir que existe una capacidad por estar descrita en documentación. Distinguir hechos comprobados, hipótesis y decisiones propuestas.

## Principios no negociables

- Priorizar corrección, seguridad, claridad y mínimo cambio útil. No introducir capas, interfaces, patrones ni dependencias sin necesidad demostrable.
- Respetar responsabilidades y persistencia independiente de cada microservicio; no acceder directamente a datos de otros servicios.
- Código e identificadores en inglés; comunicación y documentación del proyecto en español.
- No introducir secretos ni datos deportivos privados en código, logs, ejemplos o artefactos públicos. No desactivar validaciones, seguridad o tests para conseguir éxito.
- No modificar archivos ajenos al alcance, sobrescribir trabajo del usuario, ejecutar operaciones destructivas o integrar en main sin autorización explícita.
- No afirmar que una compilación, prueba, revisión o delegación se ha realizado sin evidencia. Registrar bloqueos y resultados reales.

## Roles y escalado

- Orchestrator / Tech Lead: define alcance, identifica riesgos y dependencias, decide qué especialistas necesita la tarea, consolida resultados y escala decisiones relevantes al propietario.
- Lead especializado: analiza diseño, elige la solución mínima, define contratos, plan de cambio y criterios de aceptación. No delega decisiones esenciales al Worker.
- Worker: implementa el plan y tests dentro del alcance; puede decidir detalles locales reversibles. Si descubre un conflicto de diseño, dependencia nueva, cambio de contrato o riesgo relevante, informa al Lead antes de ampliar alcance.
- Reviewer: revisa el diff con independencia del autor cuando el entorno permite un agente separado; prioriza defectos reales y evidencia. No afirma independencia cuando la misma sesión hizo la revisión.

Estos roles son un protocolo, no una afirmación de que existan agentes activos. Si el entorno no admite subagentes, un único agente puede recorrer los roles secuencialmente y declarar esa limitación. No iniciar agentes para tareas triviales. Preferir delegaciones acotadas y evitar agentes escribiendo simultáneamente los mismos archivos.

## Delegación alternativa en Cloud

Si la carga automática de .codex/config.toml o .codex/agents/ está deshabilitada o no puede verificarse, utilizar este protocolo sin modificar las restricciones del entorno:

- El Orchestrator leerá la configuración común y los perfiles TOML del repositorio, que son la fuente de verdad para roles, modelos y razonamiento.
- Utilizará las herramientas nativas de delegación de la sesión cuando estén disponibles y la tarea lo requiera. Transmitirá explícitamente las instrucciones del perfil, las referencias a AGENTS.md y los estándares aplicables, el alcance y los criterios de aceptación.
- Solicitará el modelo y el nivel de razonamiento declarados cuando la herramienta admita seleccionarlos. Si no puede seleccionarlos o verificar su aplicación efectiva, declarará esa limitación; no afirmará que se ha cargado el perfil automáticamente.
- Coordinará un máximo de dos subagentes activos a la vez y una profundidad de uno: solo el Orchestrator delega. Cerrará los subagentes al recibir sus entregas antes de abrir otros. Estos límites son reglas operativas de coordinación, no garantías de imposición técnica por la plataforma.
- Para tareas que requieran los tres roles, seguirá la secuencia Lead → Worker → Reviewer, transmitiendo el diseño y los criterios al Worker y el diff y la evidencia al Reviewer. Mantendrá la revisión independiente cuando sea posible.
- No iniciará instancias adicionales de Codex CLI para aplicar este protocolo ni modificará permisos del sandbox o ajustes de confianza, ni habilitará conexiones no autorizadas.
- Si no hay herramientas nativas de delegación, aplicará los roles secuencialmente en una sola sesión y declarará que no hubo revisión independiente. Respetará los controles de aprobación humana y registrará las capacidades no disponibles.

## Flujo de trabajo

1. Understand: objetivo, contexto, restricciones y criterios de aceptación.
2. Analyze: localizar archivos afectados, comportamiento actual, riesgos y dependencias.
3. Design: elegir solución simple; explicar alternativas solo si cambian una decisión importante. Solicitar aprobación humana cuando implique cambios significativos de arquitectura, seguridad o alcance.
4. Delegate (opcional): enviar al Worker una tarea con objetivo, archivos o límites, contrato, criterios de aceptación, comandos de verificación y decisiones que debe escalar.
5. Implement: cambios mínimos, tests y documentación pertinente. Si el diseño no encaja con el código real, escalar en vez de improvisar cambios amplios.
6. Verify: ejecutar comprobaciones adecuadas y registrar comandos/resultados; no simular pruebas. En el repositorio actual usar Maven Wrapper y el JDK definido por el proyecto. Por ejemplo, en Windows: .\mvnw.cmd -pl backend/training-service -am verify; en Unix: ./mvnw -pl backend/training-service -am verify. Adaptar al módulo real y al entorno. Para cambios solo documentales, comprobar contenido, referencias y diff; no afirmar que se compiló.
7. Review: revisar aceptación, legibilidad, errores, seguridad, datos, contratos y regresiones. Para cambios de riesgo medio/alto, solicitar revisión independiente si está disponible.
8. Deliver: resumir cambios, evidencia, limitaciones, riesgos y decisiones pendientes. Preparar rama/PR si se ha autorizado; actualizar Jira solo si hay acceso y corresponde. La aprobación de integración corresponde al propietario.

## Proporcionalidad y coste

- Trivial: una corrección local o documental puede resolverse directamente, con comprobación del diff.
- Normal: Lead + Worker como roles o subagentes según disponibilidad, con pruebas relevantes.
- Alto riesgo: contratos entre servicios, autenticación, datos, migraciones o infraestructura crítica requieren diseño explícito, revisión independiente si disponible y aprobación humana de decisiones relevantes.
- No fijar modelos ni límites de concurrencia hasta comprobar la instalación de Codex y las opciones de la cuenta. Reservar razonamiento alto para decisiones de mayor impacto y usar perfiles eficientes para cambios acotados.

## Formato de entrega

- Objetivo y cambios realizados.
- Archivos afectados y decisiones técnicas relevantes.
- Comandos ejecutados y resultados reales (o motivo por el que no se ejecutaron).
- Hallazgos de revisión, riesgos y pendientes.
- Rama/PR/tarea Jira si existen; no inventar identificadores.
