#!/usr/bin/env node
// Builds and starts OpsPilot on this machine without Docker: the API on an H2 file database, the
// production build of the dashboard, and demo data on the first start. For demos and development.
//
//   node scripts/start-local.mjs              # Ctrl+C stops everything; the data is kept
//   node scripts/start-local.mjs --reset      # delete the local demo database first
//   node scripts/start-local.mjs --rebuild    # build even if nothing seems to have changed
//   node scripts/start-local.mjs --no-seed    # start without demo data
//
// Needs Java 17+ and Node.js 20.9+; works on Windows, macOS and Linux. Both servers only accept
// connections from this machine. If port 8080 or 3000 is taken, the next free one is used.
import { spawn, spawnSync } from "node:child_process";
import { copyFileSync, cpSync, existsSync, mkdirSync, openSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import net from "node:net";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { connect } from "./lib/api.mjs";

const root = path.join(path.dirname(fileURLToPath(import.meta.url)), "..");
const backend = path.join(root, "backend");
const frontend = path.join(root, "frontend");
const data = path.join(backend, "data"); // ignored by Git
const windows = process.platform === "win32";
const has = (flag) => process.argv.includes(flag);

const fail = (message) => {
  console.error(`\n✗ ${String(message).replace(/\p{Cc}+/gu, " ")}`);
  stop(1);
};

// ---------------------------------------------------------------- build

/** Runs a fixed command line in a shell, because mvnw and npm are scripts on Windows. */
function run(command, cwd) {
  console.log(`\n> ${command}   (${path.relative(root, cwd)})`);
  if (spawnSync(command, { cwd, shell: true, stdio: "inherit" }).status !== 0) {
    console.error(`\n✗ "${command}" failed. The output above says why.`);
    process.exit(1);
  }
}

function newestChange(target) {
  const info = statSync(target);
  if (!info.isDirectory()) return info.mtimeMs;
  return Math.max(0, ...readdirSync(target).map((name) => newestChange(path.join(target, name))));
}

const outdated = (artifact, sources) =>
  has("--rebuild") || !existsSync(artifact) || Math.max(...sources.map(newestChange)) > statSync(artifact).mtimeMs;

function buildBackend() {
  // Run a copy, so a later build does not replace the file under the running process. The stamp
  // records when it was built: the jar itself carries a fixed timestamp to be reproducible.
  const copy = path.join(data, "opspilot-backend.jar");
  const stamp = path.join(data, "backend-built");
  if (!existsSync(copy) || outdated(stamp, [path.join(backend, "src", "main"), path.join(backend, "pom.xml")])) {
    run(`${windows ? ".\\mvnw.cmd" : "sh ./mvnw"} -q -DskipTests clean package`, backend);
    const target = path.join(backend, "target");
    const jar = readdirSync(target).find((file) => /^opspilot-backend-.*\.jar$/.test(file));
    copyFileSync(path.join(target, jar), copy);
    writeFileSync(stamp, new Date().toISOString());
  }
  return copy;
}

function buildDashboard() {
  const lock = path.join(frontend, "package-lock.json");
  if (outdated(path.join(frontend, "node_modules", ".package-lock.json"), [lock])) run("npm ci", frontend);
  const standalone = path.join(frontend, ".next", "standalone");
  const server = path.join(standalone, "server.js");
  if (outdated(path.join(frontend, ".next", "BUILD_ID"), [path.join(frontend, "src"), lock]) || !existsSync(server)) {
    run("npm run build", frontend);
  }
  cpSync(path.join(frontend, ".next", "static"), path.join(standalone, ".next", "static"), { recursive: true });
  return server;
}

// ---------------------------------------------------------------- run

const children = [];
let stopping = false;

function start(name, command, args, options) {
  const log = path.join(data, `${name}.log`);
  const output = openSync(log, "w");
  const child = spawn(command, args, { ...options, stdio: ["ignore", output, output] });
  children.push(child);
  child.on("error", (error) => fail(`${name} could not start: ${error.message}`));
  child.on("exit", (code) => {
    if (stopping) return;
    console.error(readFileSync(log, "utf8").split(/\r?\n/).slice(-25).join("\n"));
    fail(`${name} stopped unexpectedly (exit code ${code}). Full log: ${log}`);
  });
}

function stop(code) {
  if (stopping) return;
  stopping = true;
  const running = () => children.filter((child) => child.pid && child.exitCode === null && child.signalCode === null);
  for (const child of running()) child.kill();
  const deadline = Date.now() + 10_000;
  const timer = setInterval(() => {
    if (running().length && Date.now() < deadline) return;
    for (const child of running()) child.kill("SIGKILL");
    clearInterval(timer);
    process.exit(code);
  }, 100);
}

const inUse = (port) =>
  new Promise((resolve) => {
    const socket = net.connect({ port, host: "localhost" });
    socket.once("connect", () => { socket.destroy(); resolve(true); });
    socket.once("error", () => resolve(false));
  });

async function freePort(preferred) {
  for (let port = preferred; port < preferred + 50; port++) if (!(await inUse(port))) return port;
  throw new Error(`No free port between ${preferred} and ${preferred + 49}`);
}

async function waitFor(name, url) {
  for (let attempt = 0; attempt < 120 && !stopping; attempt++) {
    if (await fetch(url).then((response) => response.ok, () => false)) return;
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
  if (!stopping) throw new Error(`${name} did not become ready within two minutes. See the logs in ${data}`);
}

function checkJava(java) {
  const result = spawnSync(java, ["-version"], { encoding: "utf8" });
  const version = Number(/version "(\d+)/.exec(result.stderr ?? "")?.[1] ?? 0);
  if (version < 17) {
    console.error(`✗ Java 17 or newer is required (found ${version || "none"}). Install it from https://adoptium.net`);
    process.exit(1);
  }
}

process.on("SIGINT", () => stop(0));
process.on("SIGTERM", () => stop(0));

const java = process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, "bin", windows ? "java.exe" : "java") : "java";
checkJava(java);
run("node scripts/setup-env.mjs", root);
// Variables of this shell win over .env, as with Docker Compose.
const settings = Object.fromEntries(readFileSync(path.join(root, ".env"), "utf8").split(/\r?\n/)
  .map((line) => line.match(/^([A-Z][A-Z0-9_]*)=(.+)$/)).filter(Boolean).map((match) => [match[1], match[2].trim()]));
const environment = { ...settings, ...process.env };

mkdirSync(data, { recursive: true });
const jar = buildBackend();
const server = buildDashboard();
if (has("--reset")) {
  for (const file of readdirSync(data).filter((name) => /^opspilot\..*db$/.test(name))) rmSync(path.join(data, file));
  console.log("\nDeleted the local demo database.");
}

try {
  const apiPort = await freePort(8080);
  const apiUrl = `http://127.0.0.1:${apiPort}`;
  console.log(`\nStarting the API on port ${apiPort} ...`);
  start("api", java, ["-jar", jar], {
    cwd: backend,
    env: { ...environment, SPRING_PROFILES_ACTIVE: "local", SERVER_PORT: String(apiPort), SERVER_ADDRESS: "127.0.0.1" },
  });
  await waitFor("The API", `${apiUrl}/actuator/health/readiness`);

  const webPort = await freePort(3000);
  const webUrl = `http://localhost:${webPort}`;
  console.log(`Starting the dashboard on port ${webPort} ...`);
  start("dashboard", process.execPath, [server], {
    cwd: path.dirname(server),
    env: { ...environment, OPSPILOT_API_URL: apiUrl, PORT: String(webPort), HOSTNAME: "localhost" },
  });
  await waitFor("The dashboard", `${webUrl}/login`);

  if (!stopping) {
    const call = await connect(apiUrl).catch((error) => {
      throw error.status === 401
        ? new Error("The administrator password in .env does not match the local database. Restore it, or start with --reset.")
        : error;
    });
    if (!has("--no-seed") && (await call("GET", "/api/v1/services")).length === 0) {
      console.log("\nAdding demo data ...");
      const seeded = spawnSync(process.execPath, [path.join(root, "scripts", "seed-demo.mjs"), apiUrl], { stdio: "inherit" });
      if (seeded.status !== 0) throw new Error("The demo data could not be added");
    }
    console.log(`
OpsPilot is running. Press Ctrl+C to stop it.

  Dashboard   ${webUrl}
  API docs    http://localhost:${apiPort}/swagger-ui.html
  Sign in     ${environment.OPSPILOT_ADMIN_USERNAME ?? "admin"}      password: OPSPILOT_ADMIN_PASSWORD in .env
              responder  password: OPSPILOT_DEMO_PASSWORD in .env
              viewer     password: OPSPILOT_DEMO_PASSWORD in .env
  Analysis    ${environment.OPSPILOT_AI_PROVIDER === "anthropic" ? "Claude (each analysis is a paid API call)" : "built-in rules (no API key needed)"}
  Send alert  node scripts/send-alert.mjs --api=${apiUrl}
  Logs        ${data}
`);
  }
} catch (error) {
  fail(error.message);
}
