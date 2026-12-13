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

## Android de desarrollo

El proyecto Android está versionado. El APK incluye el frontend y usa el navegador del sistema para Keycloak. Necesitas un dispositivo de pruebas Android 8.0 o posterior (API 26+) con WebView actualizado, un navegador compatible con Custom Tabs y depuración USB, o un emulador con Chrome. Usa solamente cuentas de prueba.

### Conectar el APK al backend local

1. Instala Docker con Compose v2, JDK 25, Node 24.15+ de la serie 24, npm 11.19.1 y Android Platform Tools. Añade `adb` al PATH. Deja libres 5432, 8180, 8080, 8081, 8082 y 4200.
2. Desde la raíz ejecuta `node scripts/start-dev.mjs --android --no-open`. Espera a que muestre las credenciales temporales. Déjalo activo durante la prueba. El lanzador ejecuta `npm ci`, así que espera a que termine antes de compilar en el mismo checkout.
3. Si el volumen de Keycloak es anterior a KAN-40, importa únicamente el cliente `sports-platform-android` como indica el [ADR 0004](../docs/architecture/adr/0004-android-local-oidc.md). Un reinicio conserva el realm existente.
4. Descarga y descomprime el artefacto `sports-platform-android-debug` del job Android de Actions o compila el APK siguiendo la sección siguiente. Desde el directorio del APK ejecuta estos comandos con un único dispositivo autorizado.

```sh
adb devices
adb reverse tcp:8180 tcp:8180
adb reverse tcp:8080 tcp:8080
adb reverse --list
adb install -r app-debug.apk
adb shell am start -n com.sportsplatform.mobile/.MainActivity
```

Si has cambiado el nombre del archivo, ajusta la ruta de instalación. Si hay varios dispositivos, añade `-s SERIAL` después de `adb`. Repite los dos comandos de red tras reconectar. Con una firma debug distinta, Android rechaza la actualización. Usa el mismo entorno de firma o un emulador limpio para conservar los datos del dispositivo original.

Al salir, la app borra los tokens en memoria. Confirma también la salida en Keycloak para cerrar la sesión del navegador. Si cancelas esa confirmación, la sesión SSO sigue activa. La app solicita autenticación explícita en cada inicio de sesión Android.

El emisor debe ser `http://localhost:8180/realms/sports-platform`. El WebView empaquetado en `https://localhost` envía las solicitudes a `http://localhost:8080/api/v1/workouts`. Los túneles USB mantienen esas direcciones sin exponer los servicios a la LAN. Comprueba desde el navegador de Android que `http://localhost:8080/actuator/health` responde `UP` y que el emisor seguido de `/.well-known/openid-configuration` devuelve el documento OIDC. Si el login funciona pero la API falla, comprueba el parámetro `--android` del lanzador y el mapper de audiencia del cliente.

### Compilar y verificar

Usa JDK completo (21 para el job Android, también probado localmente con 25), Capacitor 9.2.0, Gradle Wrapper 9.8.2, Android Gradle Plugin 9.4.1 y SDK 37. Configura `ANDROID_HOME` y añade `cmdline-tools/latest/bin` y `platform-tools` al PATH. Con las licencias del SDK aceptadas, ejecuta desde `mobile-app` en Bash.

```sh
sdkmanager 'platform-tools' 'platforms;android-37.0' 'build-tools;36.0.0'
npm ci
npm test -- --watch=false
npm run android:debug
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose android/app/build/outputs/apk/debug/app-debug.apk
```

En Windows, tras `npm ci`, ejecuta `npm run android:sync`, entra en `android` y ejecuta `.\gradlew.bat :app:assembleDebug`. Para Android Studio usa también `npm run android:sync` antes de abrir el proyecto Android. El build web normal usa el proxy de Angular y carece de la configuración de desarrollo Android.

La salida es `mobile-app/android/app/build/outputs/apk/debug/app-debug.apk`. La clave debug se genera localmente. Cada compilación de CI conserva solo el APK durante siete días. El permiso HTTP se restringe a localhost en la variante debug. Los enlaces privados de retorno se registran en esa variante. No distribuir como release. La configuración de producción necesita destinos HTTPS y enlaces verificados propios.

### Prueba de aceptación

- Inicia sesión en el navegador del sistema. Comprueba el regreso automático a la app, cancela un intento y vuelve a entrar. Para probar arranque en frío, finaliza el proceso de la app mientras está en segundo plano durante el login y completa la autenticación.
- En Entrenar usa el ejemplo de texto de abajo. Prueba una línea sin tipo de carga, corrígela, edita una repetición y confirma. Comprueba el detalle y abre la misma sesión desde Historial. Atrás debe regresar al listado. Desde Inicio debe minimizar la aplicación.
- Comprueba en vertical y horizontal el desplazamiento, la visibilidad del teclado y los controles cerca de las barras del sistema. Pulsa Cerrar sesión, confirma en Keycloak y verifica que se vuelve a la pantalla de acceso.
- Al terminar detén el lanzador con Ctrl+C y elimina solo los túneles de prueba con `adb reverse --remove tcp:8180` y `adb reverse --remove tcp:8080`.

Para iOS, después del build web usa `npx cap add ios` la primera vez y `npx cap sync ios` en actualizaciones. La integración OIDC nativa descrita aquí corresponde a Android.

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
