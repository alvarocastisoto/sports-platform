# ADR-0001: límites de servicios y propiedad de datos

- Estado: aprobada para el MVP el 12 de diciembre de 2026.
- Fecha: 2026-12-08.

## Contexto

El monorepositorio tiene cinco aplicaciones independientes y un entorno local Compose con PostgreSQL y Keycloak. Definir propiedad evita dependencias por acceso directo a tablas y mantiene aisladas migraciones, credenciales y fallos. La identidad OIDC debe distinguirse del perfil deportivo.

## Decisión

El gateway no tiene base de dominio. User-service es dueño del perfil; training-service es dueño del registro canónico de entrenamientos; integration-service es dueño del estado de importación y de la normalización/deduplicación; analytics-service es dueño de proyecciones derivadas. Keycloak posee sus credenciales y base propia. Cada dominio gestiona base, credencial de aplicación y changelog Liquibase propios. PostgreSQL puede compartir instancia local con bases/roles separados. Compose inicia solo PostgreSQL y Keycloak y configura la base/rol de Keycloak; no crea ni migra bases de dominio.

Ningún servicio lee o escribe tablas de otro. Integration-service invoca el contrato autorizado de training para crear registros; analytics consume hechos y mantiene su propia proyección. Los servicios protegidos verifican identidad y propiedad, aun cuando el gateway aplique controles del perímetro.

## Alternativas

- Una base/esquema y credencial compartidos entre dominios: descartado porque permite acoplamiento y migraciones cruzadas.
- Un servicio común de persistencia o tablas compartidas: descartado por convertir fronteras de servicio en dependencias de implementación.
- Guardar perfil deportivo y credenciales de autenticación juntos: descartado; la identidad corresponde a Keycloak y el perfil al user-service.

## Consecuencias

Se requiere configuración separada de cada base/credencial y migración por servicio; el desarrollo local necesita pasos fuera de Compose para bases de dominio. Las operaciones entre servicios usan contratos explícitos y pueden tener consistencia eventual. El aislamiento de propiedad debe cubrir endpoints, no solo el gateway. Las rutas administrativas de configuración y detalles de aprovisionamiento siguen por definir.
