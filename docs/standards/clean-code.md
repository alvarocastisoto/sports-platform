# Clean Code · Sports Platform

Estado: propuesta v0.1, pendiente de aprobación del propietario del proyecto.

## 1. Objetivo y prioridades

Construir software que otra persona pueda entender, modificar y probar sin conocer las conversaciones que lo originaron. Priorizar, en este orden: corrección y seguridad, claridad, mantenibilidad y rendimiento demostrado. Preferir la solución más simple que cumpla los requisitos; no confundir menos líneas con menor complejidad.

Las reglas de este documento son obligatorias salvo excepción justificada y aprobada cuando sea arquitectónicamente relevante.

## 2. Principios y decisiones

- KISS / YAGNI: resolver el problema actual; no crear capas, extensiones, dependencias ni configuraciones especulativas.
- SOLID: usar responsabilidades cohesionadas y dependencias explícitas. No crear interfaces o implementaciones vacías solo para aparentar desacoplamiento; sí cuando exista una frontera real, un contrato necesario o una sustitución justificada.
- DRY: evitar duplicar conocimiento de negocio, no extraer abstracciones por coincidencias superficiales. No compartir entidades ni lógica interna entre microservicios.
- Composición antes que herencia. Preferir API estándar y herramientas del stack antes que nuevas librerías.
- No optimizar sin evidencia. Si un problema de rendimiento motiva complejidad adicional, medirlo y documentar el resultado.
- No introducir cambios ajenos al objetivo de la tarea, ni reformatear archivos completos sin motivo.

## 3. Legibilidad

- Identificadores de código y contratos en inglés, expresivos y consistentes con el dominio; documentación del proyecto y explicaciones al propietario en español.
- Métodos con una responsabilidad reconocible; nombres que expresen intención. Evitar abreviaturas oscuras, booleanos ambiguos, números mágicos y nombres como data, manager o utils cuando exista uno más preciso.
- Preferir guard clauses, condiciones claras y flujo lineal. Evitar ternarios anidados, cadenas de transformaciones difíciles de depurar y funciones con demasiadas responsabilidades.
- Preferir valores inmutables, tipos de dominio cuando aporten significado y dependencias por constructor. Evitar estado global mutable y efectos secundarios ocultos.
- Comentar el porqué de restricciones o decisiones no evidentes, no narrar el qué del código. Eliminar código muerto en el alcance de la tarea.
- No usar límites arbitrarios de líneas o parámetros como criterio único. Si un método exige demasiado contexto para comprenderlo, revisar su diseño.

### Ejemplo de criterio

En vez de una cadena de condiciones que valide, calcule, persista y publique una actividad en un único bloque, separar las responsabilidades reales. Si una validación es una comparación trivial, mantenerla en el lugar donde se entiende mejor; no crear una jerarquía de validadores para una sola regla.

## 4. Java y Spring

- Controladores HTTP delgados: validación de entrada, llamada al caso de uso y respuesta. Reglas de negocio en servicios o componentes de dominio, no en controladores ni consultas que oculten decisiones del negocio.
- Separar DTOs y entidades JPA; usar records para DTOs inmutables cuando encajen. Mapear explícitamente; evaluar un mapper dedicado solo si la conversión lo requiere.
- Usar inyección por constructor. Evitar inyección de campos, reflexión propia, excepciones genéricas y Lombok o nuevas dependencias sin justificación.
- Preferir bucles claros frente a Streams complicados; usar Streams cuando faciliten la lectura. No usar Optional como campo de entidad o parámetro por defecto.
- Definir límites transaccionales en la capa de aplicación, no dispersarlos sin motivo. Usar Bean Validation en entradas y validar invariantes donde corresponda.
- Manejar errores mediante excepciones específicas y respuestas coherentes. No silenciar excepciones, devolver null para ocultar fallos ni registrar secretos, tokens o datos deportivos privados.
- Representar unidades explícitamente. No usar cálculos de coma flotante para cantidades que exijan precisión decimal exacta; escoger tipos según el dominio. No inventar cargas, repeticiones ni datos ambiguos.

## 5. Angular, Ionic y TypeScript

- Mantener componentes enfocados en presentación e interacción; extraer servicios para comunicación y lógica reutilizable cuando aporte valor.
- Tipar datos y contratos; evitar any, conversiones forzadas y suscripciones anidadas sin necesidad. Gestionar el ciclo de vida de suscripciones.
- Usar formularios, señales o RxJS según el problema y las convenciones del proyecto, sin introducir múltiples estrategias de estado para una misma necesidad.
- Mantener HTML semántico, navegación por teclado, etiquetas accesibles, estados de carga, error y vacío. Priorizar interfaz táctil y responsive; no introducir PrimeNG.
- Evitar lógica compleja en plantillas, estilos globales que afecten componentes ajenos y duplicación de valores de diseño.

## 6. Pruebas y revisión

- Probar comportamiento y reglas de negocio, incluyendo caminos felices, límites y errores relevantes. Evitar tests que solo comprueben detalles internos o dependan del orden de ejecución.
- Usar unit tests para lógica aislada, integración para persistencia, contratos y seguridad, y pruebas de flujo cuando el riesgo lo requiera. Los mocks no sustituyen una prueba de integración necesaria.
- Ejecutar primero las pruebas relevantes y después la verificación más amplia aplicable. No modificar expectativas, desactivar tests ni relajar seguridad para conseguir una ejecución verde.
- En revisión, comprobar alcance, claridad, aislamiento, autorización, errores, persistencia, contratos y pruebas. Señalar archivo y ubicación, impacto y propuesta mínima.
- Clasificar observaciones: bloqueante (seguridad, datos, contrato, fallo funcional o criterio incumplido), importante (riesgo demostrado de mantenibilidad) y sugerencia (mejora opcional). No bloquear por preferencias personales.

## 7. Definition of Done

- Requisitos y criterios de aceptación satisfechos con evidencia.
- Diff mínimo y comprensible; sin secretos, código muerto ni cambios ajenos.
- Pruebas relevantes añadidas o actualizadas y resultados reales registrados.
- Contratos, migraciones y documentación actualizados si procede.
- Riesgos, excepciones y validaciones no ejecutadas identificados expresamente.
- Revisión proporcional al riesgo; aprobación humana antes de integrar en main.

Este estándar no sustituye controles automatizados. Incorporar herramientas de formato, análisis y arquitectura progresivamente mediante tareas separadas.
