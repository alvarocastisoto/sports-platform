# Sports Platform móvil

La aplicación usa Angular 22, Ionic 9, Capacitor 9 y estilos SCSS. Las rutas Inicio, Entrenar, Historial y Progreso funcionan en web y el tema sigue la preferencia del sistema.

## Desarrollo web

Usa Node 24.15 o posterior dentro de la serie 24.

```bash
npm ci
npm start
npm test -- --watch=false
npm run build
```

El build genera `dist/mobile-app/browser`, el directorio web indicado en la configuración de Capacitor.

Abre `http://localhost:4200` con Keycloak en el puerto 8180 y el gateway en 8080. Usa **Iniciar sesión** y una cuenta del realm local. En **Entrenar** indica la hora local y la carga total o por mancuerna de cada serie. Tras guardar verás el detalle. **Historial** pagina las sesiones propias desde la más reciente. Los tokens solo viven en memoria. Tras recargar, vuelve a pulsar **Iniciar sesión** para recuperar la ruta. El proveedor puede reutilizar la sesión hasta que pulses **Cerrar sesión**.

En **Inicio → Ajustes de perfil** (`/ajustes`) puedes guardar tu zona horaria, unidades, deportes y objetivos. Escribe un deporte u objetivo por línea. La primera consulta muestra UTC, unidades métricas y listas vacías. Para el arranque manual, inicia también [user-service](../docs/architecture/services.md) en el puerto 8081.

El cliente web usa el callback de localhost. Las compilaciones nativas requieren registrar enlaces de retorno específicos de cada plataforma y configurar sus direcciones de red antes de usar OIDC en un dispositivo.

## Contenedores nativos

Desde `mobile-app`, después del build, ejecuta `npx cap add android` o `npx cap add ios` la primera vez. Ejecuta `npx cap sync` cuando actualices el build web. Para compilar los proyectos nativos, usa Android Studio para Android o Xcode en macOS para iOS. Los proyectos nativos generados son locales en este incremento.

- [Requisitos de Angular](https://angular.dev/reference/versions)
- [Compatibilidad de Ionic Angular](https://ionicframework.com/docs/angular/overview)
- [Entorno de Capacitor](https://capacitorjs.com/docs/getting-started/environment-setup)

## Registro por texto

En **Entrenar**, abre **Introducir por texto**. Escribe una línea por ejercicio, por ejemplo:

```text
Press de banca: 3x8 @ 42,5 kg total RPE 8
Remo 2x10 15 lb por mancuerna
```

La primera cifra indica series y la segunda, repeticiones. Especifica siempre la unidad y si es carga total o por mancuerna. Si hay una línea ambigua, el formulario conserva los ejercicios manuales y muestra el número de línea para corregirlo. **Preparar vista previa** añade las series al formulario sin guardar. Revisa la fecha local, modifica las series y pulsa **Confirmar y guardar** para registrar la sesión.
