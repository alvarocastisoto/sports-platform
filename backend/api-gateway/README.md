# Gateway local

El gateway reenvía `/api/v1/users` y sus subrutas a `USER_SERVICE_URL` (por defecto `http://127.0.0.1:8081`). Las rutas `/api/v1/workouts` y sus subrutas se reenvían a `TRAINING_SERVICE_URL` (por defecto `http://127.0.0.1:8082`). Conserva la ruta y sus parámetros. Estos prefijos siguen la propuesta de contratos de KAN-14, pendiente de aprobación. Las operaciones de perfil y entrenamiento se publican desde sus servicios.

Desde la raíz, con el gateway en ejecución, comprueba el rechazo de una ruta desconocida y la política CORS:

```bash
curl -i --user user http://127.0.0.1:8080/api/v1/unknown
curl -i -X OPTIONS http://127.0.0.1:8080/api/v1/workouts \
  -H 'Origin: http://localhost:4200' \
  -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: Authorization, Content-Type'
```

Para el primer comando, curl solicita la contraseña de desarrollo generada al arrancar Spring Boot. Sin autenticar, el gateway devuelve HTTP 401. Espera HTTP 404 para la ruta desconocida autenticada y HTTP 200 para el preflight autorizado. Configura `WEB_APP_ORIGIN` con el origen exacto del frontend cuando uses otro host o puerto. CORS permite preflight para GET y POST desde ese origen. El flujo de escritura autenticado mediante OIDC se verifica al integrar KAN-18 y KAN-19.

Para probar el reenvío sin depender de un controlador de negocio, deja libre el puerto 8082. Ejecuta cada comando en una terminal distinta desde la raíz con Node y JDK 25 disponibles.

```bash
node -e "require('node:http').createServer((req,res)=>res.end(req.method+' '+req.url)).listen(8082,'127.0.0.1')"
./mvnw -pl backend/api-gateway spring-boot:run
curl -i --user user 'http://127.0.0.1:8080/api/v1/workouts?limit=20'
```

Usa la contraseña temporal del gateway. Espera HTTP 200 y `GET /api/v1/workouts?limit=20`. Detén los dos procesos con Ctrl+C. La prueba `./mvnw -pl backend/api-gateway verify` comprueba ambas rutas con servidores HTTP locales, el 404 y CORS.
