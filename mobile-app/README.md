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

## Contenedores nativos

Desde `mobile-app`, después del build, ejecuta `npx cap add android` o `npx cap add ios` la primera vez. Ejecuta `npx cap sync` cuando actualices el build web. Para compilar los proyectos nativos, usa Android Studio para Android o Xcode en macOS para iOS. Los proyectos nativos generados son locales en este incremento.

- [Requisitos de Angular](https://angular.dev/reference/versions)
- [Compatibilidad de Ionic Angular](https://ionicframework.com/docs/angular/overview)
- [Entorno de Capacitor](https://capacitorjs.com/docs/getting-started/environment-setup)
