# ADR 0004 · OIDC para Android en desarrollo local

Estado propuesto para KAN-40. Amplía el [ADR 0003](0003-oidc-resource-security.md).

## Contexto y decisión

El navegador del sistema debe devolver el control a Android y el WebView de Capacitor usa el origen `https://localhost`. Compartir el cliente web obligaría a ampliar sus redirecciones y orígenes. El realm local define un cliente público independiente `sports-platform-android` sin secreto, con Authorization Code y PKCE S256. Solo acepta `com.sportsplatform.mobile://auth/callback` al iniciar sesión y `com.sportsplatform.mobile://auth/logout` al salir. El mapper añade la audiencia `sports-platform-api` solo al token de acceso.

## Puesta en marcha y consecuencias

Desde la raíz, ejecuta `node scripts/start-dev.mjs --android`. Esta opción activa `ANDROID_DEV_CORS_ENABLED=true` en el gateway para añadir únicamente `https://localhost` al origen web. Se mantienen los métodos, cabeceras y validaciones JWT. El permiso adicional está desactivado por defecto.

En otra terminal, con un único emulador o dispositivo de prueba conectado, ejecuta ambos comandos. Repítelos tras reconectarlo.

```sh
adb reverse tcp:8180 tcp:8180
adb reverse tcp:8080 tcp:8080
```

Así Android conserva el emisor exacto `http://localhost:8180/realms/sports-platform` y accede al gateway en `http://localhost:8080`. Estos puertos HTTP y el esquema privado se limitan a desarrollo. Otra aplicación podría registrar el mismo esquema. PKCE protege el canje del código interceptado. Para producción se requiere HTTPS y se debe evaluar el uso de Android App Links verificados.

Keycloak omite los realms existentes al arrancar. Si falta el cliente, guarda el objeto de `sports-platform-android` del array `clients` de [realm-sports-platform.json](../../../docker/keycloak/realm-sports-platform.json) en un JSON independiente. En la consola de Keycloak selecciona el realm `sports-platform` y usa **Clients → Import client** con ese archivo. Si ya existe, comprueba los valores anteriores y el mapper de audiencia. Conserva el volumen y los usuarios locales.
