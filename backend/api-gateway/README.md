# Gateway local

El gateway reenvía `/api/v1/users` y sus subrutas a `USER_SERVICE_URL` (por defecto `http://127.0.0.1:8081`). Las rutas `/api/v1/workouts` y sus subrutas van a `TRAINING_SERVICE_URL` (por defecto `http://127.0.0.1:8082`). Conserva la ruta, parámetros y Bearer. El origen web configurado puede consultar y actualizar [el perfil propio](../../docs/architecture/contracts.md#perfil-propio-user-service) mediante `GET` y `PUT` en `/api/v1/users/me`.

El gateway envía únicamente `GET /api/v1/analytics/summary` a `ANALYTICS_SERVICE_URL` (por defecto `http://127.0.0.1:8084`). Consulta los [parámetros del resumen](../../docs/architecture/analytics.md). El contrato OpenAPI protegido se consulta directamente en el servicio.

Arranca Keycloak según el README raíz y ejecuta `./mvnw -pl backend/api-gateway spring-boot:run`. Desde Bash verifica el 401 sin token y el preflight 200 del origen permitido.

```bash
curl -i http://127.0.0.1:8080/api/v1/workouts
curl -i -X OPTIONS http://127.0.0.1:8080/api/v1/workouts \
  -H 'Origin: http://localhost:4200' \
  -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: Authorization, Content-Type'
```

Para probar el reenvío en local con training detenido, ejecuta en otra terminal:

```bash
node -e "require('node:http').createServer((req,res)=>res.end(req.method+' '+req.url)).listen(8082,'127.0.0.1')"
```

Usa un access token local del cliente web obtenido mediante PKCE. Este ejemplo evita incluirlo en los argumentos de curl y en el historial del shell.

```bash
read -rs TOKEN
printf 'Authorization: Bearer %s\n' "$TOKEN" | curl -i -H @- 'http://127.0.0.1:8080/api/v1/workouts?limit=20'
unset TOKEN
```

Espera HTTP 200 y `GET /api/v1/workouts?limit=20`. Detén el servidor de prueba con Ctrl+C. La prueba `./mvnw -pl backend/api-gateway verify` comprueba ambas rutas con servidores locales, el 404 autenticado, CORS y validación de JWT firmados.
