import fs from "node:fs";

const kind = process.argv[2] ?? "customer";
const output = process.argv[3];
const focusSelector = process.argv[4];
const cdpPort = process.env.CDP_PORT ?? "9223";
const password = process.env.DEMO_PASSWORD;

if (!output || !password) {
  throw new Error("Usage: DEMO_PASSWORD=... node capture-session-screenshot.mjs <customer|staff> <output.png>");
}

const targets = await fetch(`http://127.0.0.1:${cdpPort}/json/list`).then((response) => response.json());
const target = targets.find((item) => item.type === "page");
if (!target) {
  throw new Error("No Chrome page target found");
}

const socket = new WebSocket(target.webSocketDebuggerUrl);
const pending = new Map();
const events = new Map();
let nextId = 1;

socket.addEventListener("message", (event) => {
  const message = JSON.parse(event.data);
  if (message.id && pending.has(message.id)) {
    const { resolve, reject } = pending.get(message.id);
    pending.delete(message.id);
    if (message.error) reject(new Error(message.error.message));
    else resolve(message.result);
  }
  if (message.method && events.has(message.method)) {
    for (const resolve of events.get(message.method)) resolve(message.params);
    events.delete(message.method);
  }
});

await new Promise((resolve, reject) => {
  socket.addEventListener("open", resolve, { once: true });
  socket.addEventListener("error", reject, { once: true });
});

function send(method, params = {}) {
  const id = nextId++;
  return new Promise((resolve, reject) => {
    pending.set(id, { resolve, reject });
    socket.send(JSON.stringify({ id, method, params }));
  });
}

function waitEvent(method, timeoutMs = 8000) {
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error(`Timeout waiting for ${method}`)), timeoutMs);
    const wrapped = (value) => {
      clearTimeout(timeout);
      resolve(value);
    };
    const listeners = events.get(method) ?? [];
    listeners.push(wrapped);
    events.set(method, listeners);
  });
}

await send("Page.enable");
await send("Runtime.enable");

const loaded = waitEvent("Page.loadEventFired");
await send("Page.navigate", { url: "http://127.0.0.1:8080/?static=1" });
await loaded;

const loginPath = kind === "staff" ? "staff" : "customer";
const loginName = kind === "staff" ? "demo_admin" : "demo_customer_3";
const expression = `
  (async () => {
    const response = await fetch('/api/auth/${loginPath}/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(${JSON.stringify({ loginName, password })})
    });
    if (!response.ok) throw new Error(await response.text());
    return await response.json();
  })()
`;
const loginResult = await send("Runtime.evaluate", {
  expression,
  awaitPromise: true,
  returnByValue: true,
});
if (loginResult.exceptionDetails) {
  throw new Error(loginResult.exceptionDetails.text);
}

const targetUrl = kind === "staff"
  ? "http://127.0.0.1:8080/?view=admin&static=1"
  : "http://127.0.0.1:8080/?static=1";
const reloaded = waitEvent("Page.loadEventFired");
await send("Page.navigate", { url: targetUrl });
await reloaded;
await new Promise((resolve) => setTimeout(resolve, 1800));
if (focusSelector) {
  await send("Runtime.evaluate", {
    expression: `document.querySelector(${JSON.stringify(focusSelector)})?.scrollIntoView({ block: "center" })`,
    returnByValue: true,
  });
  await new Promise((resolve) => setTimeout(resolve, 500));
}

const screenshot = await send("Page.captureScreenshot", {
  format: "png",
  fromSurface: true,
  captureBeyondViewport: false,
});
fs.writeFileSync(output, Buffer.from(screenshot.data, "base64"));
console.log(`Screenshot written to ${output}`);
socket.close();
