import { randomUUID } from "node:crypto";
import { execFileSync, spawn } from "node:child_process";
import { readFileSync, readdirSync } from "node:fs";
import { setTimeout as delay } from "node:timers/promises";
import { fileURLToPath } from "node:url";

process.chdir(fileURLToPath(new URL("../", import.meta.url)));
const project = "sports-test-" + randomUUID().slice(0, 8);
const password = randomUUID();
const dbPassword = randomUUID().replaceAll("-", "");
const environment = {
  ...process.env,
  POSTGRES_PASSWORD: randomUUID(),
  KEYCLOAK_DB_PASSWORD: randomUUID(),
  KEYCLOAK_ADMIN: "test-admin",
  KEYCLOAK_ADMIN_PASSWORD: randomUUID(),
  KEYCLOAK_PORT: "8180",
  POSTGRES_PORT: "25432",
};
const processes = [];
const compose = (args, input) =>
  execFileSync("docker", ["compose", "-p", project, ...args], {
    env: environment,
    input,
    stdio: ["pipe", "inherit", "inherit"],
  });

async function ready(url) {
  for (let attempt = 0; attempt < 120; attempt++) {
    const stopped = processes.find((p) => p.exitCode !== null);
    if (stopped)
      throw new Error(
        "Se detuvo " +
          stopped.spawnargs.slice(0, 3).join(" ") +
          " (" +
          stopped.exitCode +
          ")",
      );
    try {
      if ((await fetch(url, { signal: AbortSignal.timeout(2000) })).ok) return;
    } catch {
      /* Servicio aún no disponible */
    }
    await delay(1000);
  }
  throw new Error("Tiempo agotado para " + url);
}

function launch(command, args, extra = {}) {
  const child = spawn(command, args, {
    cwd: command === process.execPath ? "mobile-app" : ".",
    env: { ...process.env, ...extra },
    windowsHide: true,
    stdio: ["pipe", "inherit", "inherit"],
  });
  processes.push(child);
}

function service(name, port, extra = {}) {
  const target = "backend/" + name + "/target/";
  const jars = readdirSync(target).filter((file) => file.endsWith(".jar"));
  if (jars.length !== 1) throw new Error("Ejecuta Maven verify primero");
  launch("java", ["-jar", target + jars[0]], {
    ...extra,
    SERVER_PORT: String(port),
    SERVER_ADDRESS: "127.0.0.1",
    OIDC_ISSUER_URI: "http://localhost:8180/realms/sports-platform",
  });
}

async function provisionUsers() {
  const base = "http://127.0.0.1:8180";
  const token = await fetch(
    base + "/realms/master/protocol/openid-connect/token",
    {
      method: "POST",
      redirect: "error",
      body: new URLSearchParams({
        client_id: "admin-cli",
        grant_type: "password",
        username: environment.KEYCLOAK_ADMIN,
        password: environment.KEYCLOAK_ADMIN_PASSWORD,
      }),
    },
  );
  if (!token.ok) throw new Error("No se pudo inicializar Keycloak de prueba");
  const admin = (await token.json()).access_token;
  for (const username of ["athlete-one", "athlete-two"]) {
    const response = await fetch(base + "/admin/realms/sports-platform/users", {
      method: "POST",
      redirect: "error",
      headers: {
        Authorization: "Bearer " + admin,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        username,
        enabled: true,
        firstName: "Test",
        lastName: "Athlete",
        email: username + "@example.invalid",
        emailVerified: true,
        credentials: [{ type: "password", value: password, temporary: false }],
      }),
    });
    if (!response.ok)
      throw new Error(
        "No se pudo crear el usuario de prueba " + response.status,
      );
  }
}

try {
  compose(["up", "-d", "--wait", "--wait-timeout", "180"]);
  const sql = readFileSync("scripts/provision-training-db.sql", "utf8");
  compose(
    [
      "exec",
      "-T",
      "postgres",
      "psql",
      "-v",
      "ON_ERROR_STOP=1",
      "-U",
      "postgres",
      "-d",
      "postgres",
    ],
    sql + "\nALTER ROLE training_service PASSWORD '" + dbPassword + "';\n",
  );
  await provisionUsers();
  service("training-service", 8082, {
    TRAINING_DB_USERNAME: "training_service",
    TRAINING_DB_PASSWORD: dbPassword,
    TRAINING_DB_URL: "jdbc:postgresql://127.0.0.1:25432/training",
  });
  service("api-gateway", 28080, {
    TRAINING_SERVICE_URL: "http://127.0.0.1:8082",
    WEB_APP_ORIGIN: "http://localhost:4200",
  });
  launch(
    process.execPath,
    ["node_modules/@angular/cli/bin/ng.js", "serve", "--port", "4200"],
    { NG_CLI_ANALYTICS: "false", SPORTS_GATEWAY: "http://127.0.0.1:28080" },
  );
  for (const url of [
    "http://127.0.0.1:8082/actuator/health",
    "http://127.0.0.1:28080/actuator/health",
    "http://localhost:4200",
  ]) {
    await ready(url);
    console.log("Disponible", url);
  }
  execFileSync(
    process.execPath,
    ["node_modules/@playwright/test/cli.js", "test", ...process.argv.slice(2)],
    {
      cwd: "mobile-app",
      stdio: "inherit",
      env: { ...process.env, SPORTS_TEST_PASSWORD: password },
    },
  );
} finally {
  for (const child of processes) child.kill();
  compose(["down", "--volumes"]);
}
