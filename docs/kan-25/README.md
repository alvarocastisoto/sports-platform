# KAN-25 · Diario de fuerza

El acceso y la portada comparten una ilustración de discos de entrenamiento. El verde lima señala la acción principal y el foco. En móvil la navegación queda al alcance del pulgar. En escritorio el formulario comparte espacio con la entrada por texto. El resumen cuenta ejercicios y series de la sesión más reciente. Progreso enlaza al historial e identifica las estadísticas pendientes.

## Comparativa

Capturas de Chromium 156 con cuentas de prueba, datos sintéticos y tema oscuro. La portada final incluye las sesiones adicionales creadas por las pruebas. La referencia es `bbaf774`. Las imágenes muestran el área visible. El formulario y la vista previa se desplazan verticalmente.

| Pantalla | Móvil 360 × 800 | Escritorio 1280 × 900 |
| --- | --- | --- |
| Acceso | [Antes](antes/360-login.png) · [Después](despues/360-login.png) | [Antes](antes/1280-login.png) · [Después](despues/1280-login.png) |
| Inicio | [Antes](antes/360-inicio.png) · [Después](despues/360-inicio.png) | [Antes](antes/1280-inicio.png) · [Después](despues/1280-inicio.png) |
| Entrenar | [Antes](antes/360-entrenar.png) · [Después](despues/360-entrenar.png) | [Antes](antes/1280-entrenar.png) · [Después](despues/1280-entrenar.png) |
| Vista previa | [Antes](antes/360-preview.png) · [Después](despues/360-preview.png) | [Antes](antes/1280-preview.png) · [Después](despues/1280-preview.png) |
| Historial | [Antes](antes/360-historial.png) · [Después](despues/360-historial.png) | [Antes](antes/1280-historial.png) · [Después](despues/1280-historial.png) |
| Detalle | [Antes](antes/360-detalle.png) · [Después](despues/360-detalle.png) | [Antes](antes/1280-detalle.png) · [Después](despues/1280-detalle.png) |
| Progreso | [Antes](antes/360-progreso.png) · [Después](despues/360-progreso.png) | [Antes](antes/1280-progreso.png) · [Después](despues/1280-progreso.png) |

## Verificación

- Se ejecutaron `npm ci`, `npm test -- --watch=false` (7 pruebas) y `npm run build` en `mobile-app`. La carga inicial pasó de 486,46 a 511,85 kB. Angular avisa a los 500 kB. La transferencia estimada pasó de 127,44 a 133,49 kB.
- Las cuatro pruebas de `mobile-app/e2e/workout.spec.ts` pasaron con Chromium, Keycloak, gateway, training y PostgreSQL reales. Cubren acceso y salida, rechazo sin token, aislamiento entre cuentas, registro manual, historial y detalle, corrección de texto, confirmación única y conservación de un borrador mixto con interacción táctil.
- Para reproducir el flujo completo se puede seguir la [guía del MVP](../../README.md#verificación-completa-del-mvp). En Cloud se compilaron solo los dos servicios necesarios con Java 25 y Maven Wrapper, sin ejecutar la suite Java. Se adaptó temporalmente el lanzador de pruebas para mantener los servicios entre capturas y usar copias legibles del script de inicialización y del realm dentro de Docker. Playwright usó el Chromium del sistema.
- Se revisaron las siete vistas también en modo claro a 430 y 1440 px. No se detectaron desbordamientos horizontales ni infracciones automáticas con axe-core (WCAG 2.0 y 2.1 A/AA) en las vistas capturadas. Al tabular a 360 y 1280 px se comprobó el contorno de 3 px en acceso, salida, navegación y acción principal. La revisión móvil usó emulación táctil de Chromium. Queda fuera de esta prueba el hardware Android.

## Revisión

Se corrigió la pérdida de unidad o modalidad al incorporar texto a una fila sin cifras. Las vistas descartan respuestas antiguas cuando se vuelve a entrar durante una carga. La revisión independiente detectó un recorte en la ilustración del acceso. Se ajustó la posición de los discos dentro del SVG y se repitieron las capturas del acceso y de Inicio.

La delegación nativa aceptó GPT-6.3 Astra para Lead, Worker y Reviewer con los niveles de razonamiento de los perfiles del repositorio. Los dos perfiles de backend se aplicaron al alcance del frontend. La herramienta no certifica el modelo efectivo ni la carga automática de los perfiles.
