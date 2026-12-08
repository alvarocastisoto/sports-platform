# Entorno backend de sports-platform

> Actualización: IntelliJ tiene seleccionado Temurin 25.0.5+8 para el proyecto. El script de PowerShell apunta a ese JDK y el POM raíz agrega los cinco módulos de backend y usa Maven Wrapper 3.10.1. El diagnóstico de abajo recoge el estado inicial. Consulta el README para ejecutar el módulo actual.

Revisión: 15 de noviembre de 2026, Europe/Madrid.

## Alcance y estado

Primer incremento: inventario, compatibilidades, carpeta del proyecto y comprobación de herramientas. El entorno completo todavía no está validado. La configuración del SDK del proyecto en IntelliJ y las actualizaciones indicadas siguen pendientes. No hay aplicación, pom.xml, Maven Wrapper ni servicios de infraestructura creados.

Ruta del proyecto: `C:\Users\varov\Documents\sports-platform`.

## 1. Qué se ha comprobado en este equipo

| Herramienta | Resultado observado |
| --- | --- |
| IntelliJ IDEA | 2026.1, build 261.22158.277. Instalado en `C:\Program Files\JetBrains\IntelliJ IDEA 2026.1`. |
| SDK registrados en IntelliJ | `temurin-21` y `temurin-25`. Registrar un SDK no equivale a seleccionarlo para este proyecto. |
| Java por defecto en Windows | Temurin 21.0.12.1. `JAVA_HOME` del usuario apunta a Java 21. |
| Java 25 instalado | Temurin 25.0.4.1+1-LTS, en `C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot`. El nombre de la carpeta difiere ligeramente de la versión real. |
| Compilador y ejecución | Una clase temporal se compiló con `javac --release 25` y se ejecutó con Java 25. Resultado: `JAVA25_COMPILE_AND_RUN_OK`. La clase temporal se eliminó. |
| Maven | 3.9.16 en `C:\ProgramData\chocolatey\lib\maven\apache-maven-3.9.16`. `mvn -version` finalizó con código 0 y Java 25.0.4.1 tras activar el entorno. |
| Git | 2.51.0.windows.1. No se ha inicializado todavía un repositorio. |
| WSL | 2.6.1.0; Ubuntu y docker-desktop registrados como WSL 2. |
| Docker Desktop | 4.48.0. Se inició durante la comprobación. Motor 28.5.1, `linux/amd64`, contexto `desktop-linux`. |
| Docker Compose | 2.40.2-desktop.1, invocado mediante `docker compose`. |
| Prueba de Docker | `docker run --rm hello-world` descargó la imagen y mostró `Hello from Docker!`; código 0. No demuestra aún PostgreSQL, Keycloak, Kafka ni Testcontainers. |

La comprobación inicial de WSL tenía acceso restringido desde la herramienta; repetida con acceso a la sesión de Windows, funcionó. No hay evidencia de una avería de WSL.

## 2. Versiones y compatibilidad elegidas

El backend se verificó en Linux con las versiones declaradas en el POM y el Wrapper. El inventario original y las propuestas para servicios adicionales se mantienen como referencia histórica.

| Herramienta | Versión comprobada | Compatibilidad y fuente oficial |
| --- | --- | --- |
| Java | Eclipse Temurin 25.0.5+8 LTS | Boot 4.1.2 admite Java 17 a 27. [Temurin 25.0.5+8](https://github.com/adoptium/temurin25-binaries/releases/tag/jdk-25.0.5%2B8) · [Requisitos de Boot 4.1.2](https://github.com/spring-projects/spring-boot/blob/v4.1.2/documentation/spring-boot-docs/src/docs/antora/modules/ROOT/pages/system-requirements.adoc) |
| Spring Boot | 4.1.2 | Versión fijada en el POM raíz. [Publicación oficial](https://github.com/spring-projects/spring-boot/releases/tag/v4.1.2) |
| Spring Cloud | 2025.1.4 | Cloud Commons 5.0.4 admite Boot 4.0.x y 4.1.x. [BOM del release train](https://github.com/spring-cloud/spring-cloud-release/blob/v2025.1.4/spring-cloud-dependencies/pom.xml) · [Verificador de compatibilidad](https://github.com/spring-cloud/spring-cloud-commons/blob/v5.0.4/spring-cloud-commons/src/main/java/org/springframework/cloud/configuration/CompatibilityVerifierProperties.java) |
| Maven | 3.10.1 mediante Wrapper | Boot requiere Maven 3.6.3 o posterior. [Distribución oficial](https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.10.1/) |

Con el JDK 25 activo, se ejecutaron los siguientes comandos. El Wrapper mostró Maven 3.10.1 con Java 25.0.5 y el reactor completó las cinco pruebas de arranque.

```bash
./mvnw -version
./mvnw clean verify
```

Las pruebas de arranque de dominio prescinden del origen de datos. Las pruebas contra PostgreSQL y el flujo de aplicación se siguen en sus incidencias de integración.

### Inventario inicial y tecnologías adicionales

| Componente | Base elegida / estado |
| --- | --- |
| Java | Eclipse Temurin **25 LTS**. Actualizar de 25.0.4.1 a **25.0.5+8**, parche estable publicado y verificado. |
| Spring Boot | **4.1.2**, estable. Admite Java 25. |
| Spring Cloud | **2025.1.4**. La línea 2025.1 admite Boot 4.1 desde 2025.1.2. Añadir el BOM cuando incorporemos un componente Cloud. |
| Maven | Propuesta para el futuro Wrapper: **3.10.1**, estable actual. El **3.9.16** instalado sigue mantenido y ha servido para el diagnóstico. |
| PostgreSQL | **18.7**, estable. PostgreSQL 18 también aparece entre las versiones soportadas por Keycloak. |
| Keycloak | **26.8.2**, en su contenedor oficial. Integrar mediante OAuth2/OIDC de Spring Security. |
| Kafka | Propuesta inicial: **4.2.2**, alineada con `kafka-clients` de Boot 4.1.2. Kafka **4.4.0** es una versión más reciente; la alineación inicial es una decisión conservadora, no una declaración de incompatibilidad. |
| Liquibase | **5.0.4**, gestionado por Boot. Verificar una migración real con Java 25 antes de cerrar la compatibilidad práctica. |
| JUnit Jupiter | **6.0.3**, gestionado por Boot 4.1.2, aunque JUnit tenga publicaciones más nuevas. |
| Testcontainers | **2.0.5**, gestionado por Boot; integración con `spring-boot-testcontainers`. |
| Docker Desktop / Compose | Instalados y operativos. La publicación estable de Desktop consultada es **4.99.0**, con Compose **5.7.0**. Pendiente actualizar y repetir la prueba antes de validar toda la infraestructura. |

Boot gestiona también el controlador PostgreSQL JDBC y otras bibliotecas. Evitaremos fijar versiones individuales sin una necesidad demostrada. El BOM de Boot gestiona dependencias Java; las imágenes de Docker se fijarán por separado con etiquetas concretas y se comprobarán al descargarlas.

Keycloak ejecutado en contenedor utiliza su propio Java. No hay que cambiarlo para que coincida con el JDK 25 de nuestra aplicación.

Liquibase declara Java 17 como mínimo, pero su documentación cita pruebas regulares con Java 17 y 21. Eso no constituye una certificación explícita de Java 25. La prueba integrada de migración resolverá esa incertidumbre.

Fuentes oficiales consultadas:

- [Temurin 25.0.5 publicado](https://adoptium.net/news/2026/10/eclipse-temurin-17021-21013-2505-2701-available)
- [Requisitos de Spring Boot](https://docs.spring.io/spring-boot/system-requirements.html)
- [Matriz de compatibilidad de Spring Cloud](https://spring.io/projects/spring-cloud/)
- [Dependencias gestionadas por Boot](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html)
- [Descargas oficiales de Maven](https://maven.apache.org/download.cgi)
- [PostgreSQL 18.7](https://www.postgresql.org/about/news/postgresql-187-1712-1616-1520-1425-and-19-rc-2-released-3442/)
- [Keycloak: versión](https://www.keycloak.org/downloads) y [bases de datos](https://www.keycloak.org/server/db)
- [Kafka: versiones](https://kafka.apache.org/downloads/) y [Java soportado en 4.2](https://kafka.apache.org/42/operations/java-version/)
- [Liquibase: requisitos](https://docs.liquibase.com/community/get-started-5-0-4/system-requirements)
- [Testcontainers con Boot](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html)
- [Versiones de Docker Desktop](https://docs.docker.com/desktop/release-notes/)

## 3. Paso inmediato: IntelliJ, JDK y terminal

1. Abre IntelliJ y selecciona **Open** con la carpeta `C:\Users\varov\Documents\sports-platform`.
2. En **File > Project Structure > SDKs**, revisa `temurin-25`. Su ruta comprobada es `C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot`.
3. Para actualizar el parche, utiliza **Download JDK**, versión **25**, distribución **Eclipse Temurin**, y comprueba que ofrece **25.0.5**. Si no está disponible en el catálogo del IDE, usa la descarga oficial de Adoptium. No descargues una versión EA. Comprueba `bin\java.exe -version` en la nueva ruta y consérvala para el script.
4. En **Project**, selecciona el JDK 25 que vayas a usar como **Project SDK** y **Language level: 25**, sin funcionalidades preview. Después de actualizar, selecciona el SDK nuevo en todos los lugares indicados aquí.
5. Configura **Project Encoding** y **Global Encoding** como **UTF-8** en **Settings > Editor > File Encodings**.
6. En la terminal PowerShell de IntelliJ ejecuta:

```powershell
Set-Location 'C:\Users\varov\Documents\sports-platform'
. .\scripts\Use-Java25.ps1
java -version
javac -version
mvn -version
```

Los tres comandos deben indicar Java 25. El punto y espacio inicial del script son intencionados: permiten aplicar su configuración en la terminal actual.

El script modifica únicamente `JAVA_HOME` y `PATH` del proceso actual; las nuevas terminales conservan la configuración general de Windows hasta que lo ejecutes en ellas. No se ha modificado el perfil de PowerShell ni el `JAVA_HOME` permanente.

Cuando instales el nuevo parche, usa `-JdkHome` con su ruta real. Por ejemplo, invoca el mismo script y añade ese parámetro; no adivines el nombre de la nueva carpeta. Su valor por defecto sigue apuntando al JDK 25.0.4.1 instalado y probado.

El Java con el que arranca IntelliJ (JetBrains Runtime) es independiente del SDK de compilación del proyecto. Mantén el runtime recomendado por JetBrains.

Referencia: [Java soportado por IntelliJ](https://www.jetbrains.com/help/idea/supported-java-versions.html).

## 4. Maven en IntelliJ

En **Settings > Build, Execution, Deployment > Build Tools > Maven**:

- Durante esta preparación, Maven home puede apuntar al Maven 3.9.16 ya comprobado: `C:\ProgramData\chocolatey\lib\maven\apache-maven-3.9.16`.
- En **Runner > JRE**, elige el **Project JDK** / Java 25. Mantén **Skip tests** desmarcado.
- Si la versión del IDE muestra **JDK for importer**, selecciona también Java 25 / Project JDK. Se puede localizar usando el buscador de Settings.
- Mantén desactivado **Work offline** para poder resolver dependencias.
- Mantén el repositorio Maven local y el archivo de ajustes del usuario predeterminados salvo que aparezca una necesidad concreta.

Al crear el proyecto mínimo añadiremos Maven Wrapper con 3.10.1 y seleccionaremos **Use Maven wrapper**. Aún no existen `mvnw.cmd` ni `pom.xml`, por lo que los comandos siguientes son criterios del próximo incremento, no comandos ejecutables ahora:

```powershell
.\mvnw.cmd -version
.\mvnw.cmd clean verify
```

Fuentes: [Maven en IntelliJ](https://www.jetbrains.com/help/idea/maven.html) y [Maven Runner](https://www.jetbrains.com/help/idea/maven-runner.html).

## 5. Plugins

Se han encontrado instalados los componentes Java, Maven, JUnit, YAML, Properties, Spring, Docker, Database Tools y Lombok. Su presencia en disco no verifica que todas sus funciones estén activas.

En **Settings > Plugins > Installed**, comprobar Java, Maven, JUnit, YAML y Properties. La configuración local incluye `com.intellij.modules.ultimate` entre los módulos deshabilitados: revisar en el IDE qué asistencia de Spring, Docker y bases de datos está disponible. Las pruebas de compilación por Maven y de Docker por terminal ya funcionan independientemente de esa asistencia.

Usaremos los componentes oficiales que necesitemos. Lombok y procesadores de anotaciones se configurarán solo si se decide incluirlos en el proyecto.

## 6. Docker y siguientes incrementos

Docker ya está iniciado y comprobado con un contenedor sencillo. En Docker Desktop, revisar **Use the WSL 2 based engine** y mantener el contexto Linux. La integración adicional con Ubuntu solo será necesaria si se ejecutan comandos dentro de Ubuntu; por ahora utilizamos PowerShell de Windows.

Después de actualizar Docker, repetir:

```powershell
docker version
docker info --format '{{.OSType}}'
docker compose version
docker run --rm hello-world
```

Esperado: información de Client y Server, `linux`, versión de Compose y mensaje de prueba correcto.

El avance se hará por estos puntos de verificación:

1. **Base del equipo**: SDK 25 seleccionado en IntelliJ, parche del JDK actualizado, terminal y Maven coherentes, Docker actualizado y prueba repetida.
2. **Proyecto mínimo**: una sola aplicación Spring Boot, Maven Wrapper fijado y prueba de arranque del contexto; sin funcionalidades de negocio. Resultado requerido: `clean verify` correcto.
3. **PostgreSQL y Liquibase**: Compose con PostgreSQL, conexión SQL, primera migración y repetición sin aplicar cambios duplicados. Prueba con PostgreSQL real mediante Testcontainers.
4. **Keycloak**: añadir su contenedor y persistencia propia; verificar documento OIDC y validación de un token con Spring Security.
5. **Kafka**: añadir un nodo local KRaft; verificar creación de un tema, producción y consumo. Después, prueba integrada.

Cada incorporación tendrá su comprobación antes de pasar a la siguiente. No se ha validado aún ninguna de las integraciones de los puntos 2 a 5.
