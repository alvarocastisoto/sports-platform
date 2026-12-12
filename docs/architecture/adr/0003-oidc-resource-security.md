# ADR 0003: OIDC para aplicaciones web y APIs

- Estado: Aprobado
- Fecha: 2026-12-12

## Contexto

Las APIs necesitan autenticar llamadas web con identidad de Keycloak, sin credenciales propias ni sesiones de servidor. Cada servicio conserva la validación del token aunque la petición pase por el gateway.

## Decisión

Compose importa el realm `sports-platform`. El cliente `sports-platform-web` es público y usa Authorization Code con PKCE S256, con origen `http://localhost:4200` y callback único `http://localhost:4200/auth/callback`; no habilita implicit, password grant ni service account. El mapper añade la audiencia `sports-platform-api` únicamente al access token.

Gateway WebFlux y training MVC validan JWT Bearer con clave JWKS, issuer, audiencia `sports-platform-api`, expiración, `nbf` y sujeto no vacío. No aceptan Basic ni mantienen sesión. El issuer se configura con `OIDC_ISSUER_URI` y su valor local predeterminado es `http://localhost:8180/realms/sports-platform`. Health y preflight permanecen accesibles según sus políticas existentes; el gateway reenvía el encabezado Bearer junto con la ruta.

## Consecuencias

Keycloak administra la autenticación; gateway y training verifican cada JWT de forma independiente. La autorización de propiedad se basa en el `sub` ya verificado. La separación efectiva entre ámbitos de usuarios es el incremento posterior KAN-19/20.

## Alternativas

- Basic de Spring Boot: descartado porque no representa identidad OIDC ni satisface el contrato de acceso web.
- Validación solo en gateway: descartada porque permitiría eludir el gateway y omite la seguridad propia del servicio.
