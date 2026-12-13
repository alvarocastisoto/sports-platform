import { execFileSync, spawn, spawnSync } from 'node:child_process';
import { randomUUID, createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { delimiter, join } from 'node:path';
import { createServer } from 'node:net';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
process.chdir(root);
const windows = process.platform === 'win32';
const project = 'sports-dev-' + createHash('sha256').update(root).digest('hex').slice(0, 10);
const credentialsPath = join(root, '.local', 'dev-credentials.json');
const appUrl = 'http://localhost:4200';
const issuer = 'http://localhost:8180/realms/sports-platform';
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const children = [];
let stopping = false;
let infrastructureStarted = false;
let composeEnv;

process.on('SIGINT', () => { stopping = true; });
process.on('SIGTERM', () => { stopping = true; });

function run(command, args, options = {}) {
  return execFileSync(command, args, { stdio: 'inherit', ...options });
}

function runBatch(command, args, options = {}) {
  if (windows) {
    // All command names and arguments here are fixed, not user input.
    return run('cmd.exe', ['/d', '/s', '/c', [command, ...args].join(' ')],
      { ...options, windowsVerbatimArguments: true });
  }
  return run(command, args, options);
}

function configureJava() {
  const executable = windows ? 'javac.exe' : 'javac';
  const candidates = [
    process.env.JAVA_HOME,
    join(homedir(), '.jdks', 'temurin-25.0.5'),
  ];
  const detected = spawnSync('java', ['-XshowSettings:properties', '-version'], { encoding: 'utf8' });
  candidates.push(detected.stderr?.match(/^\s*java\.home\s*=\s*(.+)$/m)?.[1]?.trim());
  for (const home of candidates.filter(Boolean)) {
    const bin = join(home, 'bin');
    const check = spawnSync(join(bin, executable), ['-version'], { encoding: 'utf8' });
    if (check.status === 0 && /^javac 25(?:[.\s+]|$)/.test((check.stdout + check.stderr).trim())) {
      process.env.JAVA_HOME = home;
      process.env.PATH = bin + delimiter + process.env.PATH;
      return join(bin, windows ? 'java.exe' : 'java');
    }
  }
  throw new Error('Java 25 JDK no encontrado. Instala Temurin 25 o configura JAVA_HOME.');
}

function credentials() {
  if (!existsSync(credentialsPath)) {
    mkdirSync(join(root, '.local'), { recursive: true });
    const data = {
      POSTGRES_PASSWORD: randomUUID(),
      KEYCLOAK_DB_PASSWORD: randomUUID(),
      KEYCLOAK_ADMIN: 'dev-admin',
      KEYCLOAK_ADMIN_PASSWORD: randomUUID(),
      TRAINING_DB_PASSWORD: randomUUID(),
      USER_DB_PASSWORD: randomUUID(),
      ANALYTICS_DB_PASSWORD: randomUUID(),
      username: 'athlete',
      password: randomUUID(),
    };
    writeFileSync(credentialsPath, JSON.stringify(data, null, 2) + '\n', { mode: 0o600, flag: 'wx' });
  }
  const data = JSON.parse(readFileSync(credentialsPath, 'utf8'));
  for (const key of ['POSTGRES_PASSWORD', 'KEYCLOAK_DB_PASSWORD', 'KEYCLOAK_ADMIN_PASSWORD', 'TRAINING_DB_PASSWORD', 'password']) {
    if (typeof data[key] !== 'string' || !uuidPattern.test(data[key])) {
      throw new Error('Credenciales locales invalidas: ' + credentialsPath);
    }
  }
  if (data.KEYCLOAK_ADMIN !== 'dev-admin' || data.username !== 'athlete') {
    throw new Error('Usuarios locales invalidos: ' + credentialsPath);
  }
  for (const key of ['USER_DB_PASSWORD', 'ANALYTICS_DB_PASSWORD']) {
    if (data[key] === undefined) {
      data[key] = randomUUID();
      writeFileSync(credentialsPath, JSON.stringify(data, null, 2) + '\n');
    }
    if (typeof data[key] !== 'string' || !uuidPattern.test(data[key])) {
      throw new Error('Credenciales locales invalidas: ' + credentialsPath);
    }
  }
  return data;
}

function compose(args, input) {
  return run('docker', ['compose', '-f', 'compose.yaml', '-p', project, ...args], {
    env: composeEnv,
    ...(input === undefined ? {} : { input, stdio: ['pipe', 'inherit', 'inherit'] }),
  });
}

async function checkPort(port) {
  await new Promise((resolve, reject) => {
    const server = createServer();
    server.once('error', () => reject(new Error('Puerto ' + port + ' ocupado. Deten la instancia anterior.')));
    server.listen(port, 'localhost', () => server.close(resolve));
  });
}

function assertRunning() {
  if (stopping) throw new Error('Arranque cancelado.');
  for (const { child, name, failure } of children) {
    if (failure.error) throw failure.error;
    if (child.exitCode !== null || child.signalCode !== null) {
      throw new Error(name + ' se detuvo. Revisa la salida anterior.');
    }
  }
}

function launch(name, command, args, cwd, extra = {}) {
  assertRunning();
  const child = spawn(command, args, {
    cwd, env: { ...process.env, ...extra }, stdio: ['ignore', 'inherit', 'inherit'], windowsHide: true,
  });
  const failure = {};
  child.on('error', error => { failure.error = error; });
  children.push({ child, name, failure });
}

function service(name, java, port, extra = {}) {
  const target = join(root, 'backend', name, 'target');
  const jars = readdirSync(target).filter(file => file.endsWith('.jar'));
  if (jars.length !== 1) throw new Error('JAR ejecutable no encontrado o ambiguo: ' + name);
  launch(name, java, ['-jar', join(target, jars[0])], root, {
    ...extra, SERVER_PORT: String(port), SERVER_ADDRESS: '127.0.0.1', OIDC_ISSUER_URI: issuer,
  });
}

async function ready(url) {
  for (let attempt = 0; attempt < 120; attempt++) {
    assertRunning();
    try {
      if ((await fetch(url, { signal: AbortSignal.timeout(2000) })).ok) {
        console.log('Disponible: ' + url);
        return;
      }
    } catch { /* Servicio aun no disponible. */ }
    await delay(1000);
  }
  throw new Error('Tiempo agotado: ' + url);
}

async function provisionUser(data) {
  const base = 'http://127.0.0.1:8180';
  const token = await fetch(base + '/realms/master/protocol/openid-connect/token', {
    method: 'POST', redirect: 'error', signal: AbortSignal.timeout(15000),
    body: new URLSearchParams({
      client_id: 'admin-cli', grant_type: 'password',
      username: data.KEYCLOAK_ADMIN, password: data.KEYCLOAK_ADMIN_PASSWORD,
    }),
  });
  if (!token.ok) throw new Error('Keycloak no acepta las credenciales locales de administrador.');
  const headers = { Authorization: 'Bearer ' + (await token.json()).access_token, 'Content-Type': 'application/json' };
  const users = base + '/admin/realms/sports-platform/users';
  const existing = await fetch(users + '?exact=true&username=' + encodeURIComponent(data.username), {
    headers, redirect: 'error', signal: AbortSignal.timeout(15000),
  });
  if (!existing.ok) throw new Error('No se pudo consultar el usuario local.');
  if ((await existing.json()).length > 0) return; // Conserva la identidad y los datos entre arranques.
  const created = await fetch(users, {
    method: 'POST', headers, redirect: 'error', signal: AbortSignal.timeout(15000),
    body: JSON.stringify({
      username: data.username, enabled: true, firstName: 'Local', lastName: 'Athlete',
      email: 'athlete@example.invalid', emailVerified: true,
      credentials: [{ type: 'password', value: data.password, temporary: false }],
    }),
  });
  if (!created.ok) throw new Error('No se pudo crear el usuario local: HTTP ' + created.status);
}

function openBrowser() {
  const command = windows ? 'rundll32.exe' : process.platform === 'darwin' ? 'open' : 'xdg-open';
  const args = windows ? ['url.dll,FileProtocolHandler', appUrl] : [appUrl];
  const browser = spawn(command, args, { stdio: 'ignore', detached: true, windowsHide: true });
  browser.on('error', () => console.log('Abre manualmente ' + appUrl));
  browser.unref();
}

try {
  const [major, minor] = process.versions.node.split('.').map(Number);
  if (major !== 24 || minor < 15) throw new Error('Se requiere Node 24.15 o posterior de la serie 24.');
  const java = configureJava();
  console.log('Comprobando Docker...');
  const engine = execFileSync('docker', ['info', '--format', '{{.OSType}}'], { encoding: 'utf8' }).trim();
  if (engine !== 'linux') throw new Error('Docker Desktop debe usar contenedores Linux.');
  run('docker', ['compose', 'version']);
  for (const port of [4200, 8080, 8081, 8082, 8084]) await checkPort(port);
  assertRunning();

  const data = credentials();
  composeEnv = { ...process.env, ...data, POSTGRES_PORT: '5432', KAFKA_PORT: '9092', KEYCLOAK_PORT: '8180' };

  console.log('Compilando gateway, user-service, training y analytics...');
  const mavenArgs = ['-pl', 'backend/api-gateway,backend/user-service,backend/training-service,backend/analytics-service', '-am', 'clean', 'package', '-DskipTests'];
  if (windows) runBatch('mvnw.cmd', mavenArgs);
  else run('sh', ['./mvnw', ...mavenArgs]);
  assertRunning();
  console.log('Instalando dependencias frontend...');
  runBatch(windows ? 'npm.cmd' : 'npm', ['ci'], { cwd: join(root, 'mobile-app') });
  assertRunning();

  console.log('Iniciando PostgreSQL, Kafka y Keycloak...');
  infrastructureStarted = true;
  compose(['up', '-d', '--wait', '--wait-timeout', '180']);
  assertRunning();
  const sql = readFileSync(join(root, 'scripts', 'provision-training-db.sql'), 'utf8');
  // Password from our dedicated local Compose project only; no external DB.
  compose(['exec', '-T', 'postgres', 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', 'postgres'],
    sql + "\nALTER ROLE training_service PASSWORD '" + data.TRAINING_DB_PASSWORD + "';\n");
  const userSql = readFileSync(join(root, 'scripts', 'provision-user-db.sql'), 'utf8');
  compose(['exec', '-T', 'postgres', 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', 'postgres'],
    '\\set user_password ' + data.USER_DB_PASSWORD + '\n' + userSql);
  const analyticsSql = readFileSync(join(root, 'scripts', 'provision-analytics-db.sql'), 'utf8');
  compose(['exec', '-T', 'postgres', 'psql', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', 'postgres'],
    '\\set analytics_password ' + data.ANALYTICS_DB_PASSWORD + '\n' + analyticsSql);
  await provisionUser(data);

  service('training-service', java, 8082, {
    TRAINING_DB_URL: 'jdbc:postgresql://127.0.0.1:5432/training',
    SPRING_KAFKA_BOOTSTRAP_SERVERS: '127.0.0.1:9092',
    TRAINING_DB_USERNAME: 'training_service', TRAINING_DB_PASSWORD: data.TRAINING_DB_PASSWORD,
  });
  await ready('http://127.0.0.1:8082/actuator/health');
  service('user-service', java, 8081, {
    USER_DB_URL: 'jdbc:postgresql://127.0.0.1:5432/users',
    USER_DB_USERNAME: 'user_service', USER_DB_PASSWORD: data.USER_DB_PASSWORD,
  });
  await ready('http://127.0.0.1:8081/actuator/health');
  service('analytics-service', java, 8084, {
    ANALYTICS_DB_URL: 'jdbc:postgresql://127.0.0.1:5432/analytics',
    SPRING_KAFKA_BOOTSTRAP_SERVERS: '127.0.0.1:9092',
    ANALYTICS_DB_USERNAME: 'analytics_service', ANALYTICS_DB_PASSWORD: data.ANALYTICS_DB_PASSWORD,
  });
  await ready('http://127.0.0.1:8084/actuator/health');
  service('api-gateway', java, 8080, {
    ANALYTICS_SERVICE_URL: 'http://127.0.0.1:8084',
    USER_SERVICE_URL: 'http://127.0.0.1:8081', TRAINING_SERVICE_URL: 'http://127.0.0.1:8082', WEB_APP_ORIGIN: appUrl,
    ANDROID_DEV_CORS_ENABLED: String(process.argv.includes('--android')),
  });
  await ready('http://127.0.0.1:8080/actuator/health');
  launch('frontend', process.execPath, ['node_modules/@angular/cli/bin/ng.js', 'serve', '--host', 'localhost', '--port', '4200'],
    join(root, 'mobile-app'), { NG_CLI_ANALYTICS: 'false', SPORTS_GATEWAY: 'http://127.0.0.1:8080' });
  await ready(appUrl);

  console.log('\nSports Platform: ' + appUrl);
  console.log('Usuario: ' + data.username + '\nPassword: ' + data.password);
  console.log('Credenciales locales: ' + credentialsPath);
  console.log('Ctrl+C detiene la aplicacion y la infraestructura de este arranque. Los datos se conservan.');
  if (!process.argv.includes('--no-open')) openBrowser();
  while (!stopping) {
    assertRunning();
    await delay(1000);
  }
} catch (error) {
  if (!stopping) {
    console.error('\nError: ' + error.message);
    process.exitCode = 1;
  }
} finally {
  for (const { child } of children.reverse()) {
    if (child.exitCode === null && child.signalCode === null) child.kill();
  }
  if (infrastructureStarted) {
    try { compose(['stop']); }
    catch {
      console.error('No se pudo detener Docker. Proyecto local: ' + project);
      process.exitCode = 1;
    }
  }
}
