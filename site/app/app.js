import { Wllama } from "./vendor/wllama/esm/index.js";

const MODEL_URL =
  "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf";

const setup = document.querySelector("#setup");
const chat = document.querySelector("#chat");
const downloadButton = document.querySelector("#download");
const progress = document.querySelector("#progress");
const progressText = document.querySelector("#progressText");
const setupError = document.querySelector("#setupError");
const messagesEl = document.querySelector("#messages");
const empty = document.querySelector("#empty");
const statusEl = document.querySelector("#status");
const input = document.querySelector("#input");
const sendButton = document.querySelector("#send");
const newChatButton = document.querySelector("#newChat");
const showThink = document.querySelector("#showThink");
const engineLine = document.querySelector("#engineLine");
const logEl = document.querySelector("#log");

const messages = [];
let wllama = null;
let busy = false;
let abort = null;
let mode = "Starting";

function log(line) {
  logEl.textContent = (logEl.textContent + line + "\n").slice(-8000);
}

function visibleReply(raw, show) {
  if (show) return raw;
  const open = "<think>";
  const close = "</think>";
  let out = "";
  let index = 0;
  while (index < raw.length) {
    const start = raw.indexOf(open, index);
    if (start < 0) {
      out += dropPartial(raw.slice(index), open);
      break;
    }
    out += raw.slice(index, start);
    const end = raw.indexOf(close, start + open.length);
    if (end < 0) break;
    index = end + close.length;
    if (raw[index] === "\n") index += 1;
  }
  return out.trimStart();
}

function dropPartial(text, tag) {
  const max = Math.min(tag.length - 1, text.length);
  for (let n = max; n >= 1; n -= 1) {
    if (tag.startsWith(text.slice(-n))) return text.slice(0, -n);
  }
  return text;
}

function render() {
  empty.classList.toggle("hidden", messages.length > 0);
  messagesEl.innerHTML = "";
  for (const message of messages) {
    const bubble = document.createElement("article");
    bubble.className = "bubble " + (message.role === "user" ? "user" : "assistant");
    const who = document.createElement("div");
    who.className = "who";
    who.textContent = message.role === "user" ? "You" : "Assistant";
    const body = document.createElement("div");
    const visible = message.role === "user" ? message.raw : visibleReply(message.raw, showThink.checked);
    body.textContent = visible || (message.pending ? "Working on an answer…" : "");
    bubble.append(who, body);
    messagesEl.append(bubble);
  }
  if (messages.length) messagesEl.lastElementChild.scrollIntoView({ block: "nearest" });
}

function setBusy(on) {
  busy = on;
  input.disabled = on;
  sendButton.textContent = on ? "Stop" : "Send";
  sendButton.classList.toggle("stop", on);
}

function engineDescription() {
  const threads = window.crossOriginIsolated ? "several threads" : "one thread";
  engineLine.textContent =
    "Browser engine: llama.cpp through wllama (" + mode + ", " + threads + "). " +
    "The Android app uses the assembly engine instead. Both run on this device.";
}

async function createEngine() {
  const wasm = new URL("./vendor/wllama/esm/wasm/wllama.wasm", import.meta.url).href;
  wllama = new Wllama(
    { default: wasm },
    {
      logger: {
        debug: () => {},
        log: (...args) => log(args.join(" ")),
        warn: (...args) => log(args.join(" ")),
        error: (...args) => log(args.join(" ")),
      },
    },
  );
}

async function loadModel(gpuLayers) {
  const threads = window.crossOriginIsolated ? Math.min(4, navigator.hardwareConcurrency || 4) : 1;
  log("Loading model. gpu layers " + gpuLayers + ", threads " + threads);
  await wllama.loadModelFromUrl(MODEL_URL, {
    n_ctx: 2048,
    n_threads: threads,
    n_gpu_layers: gpuLayers,
    useCache: true,
    progressCallback: ({ loaded, total }) => {
      const known = total > 0 ? total : 639446688;
      const pct = Math.min(1000, Math.round((loaded / known) * 1000));
      progress.classList.remove("hidden");
      progress.value = pct;
      progressText.textContent =
        "Downloaded " + formatBytes(loaded) + " of " + formatBytes(known) +
        ". The browser keeps this file for next time.";
    },
  });
}

async function start() {
  setupError.textContent = "";
  downloadButton.disabled = true;
  statusEl.textContent = "Loading the model. The first time can take a while.";
  progress.classList.remove("hidden");
  try {
    await createEngine();
    const wantGpu = typeof navigator.gpu === "object" && navigator.gpu;
    try {
      await loadModel(wantGpu ? 999 : 0);
      mode = wantGpu ? "graphics chip" : "processor";
    } catch (gpuError) {
      if (!wantGpu) throw gpuError;
      log("Graphics chip failed: " + (gpuError && gpuError.message ? gpuError.message : gpuError));
      log("Trying the processor instead.");
      await wllama.exit().catch(() => {});
      await createEngine();
      await loadModel(0);
      mode = "processor (graphics chip was not usable)";
    }
    setup.classList.add("hidden");
    chat.classList.remove("hidden");
    statusEl.textContent = "Ready";
    engineDescription();
    log("Model is ready.");
  } catch (error) {
    const message = error && error.message ? error.message : String(error);
    log(message);
    setupError.textContent = plainError(message);
    downloadButton.disabled = false;
    statusEl.textContent = "";
  }
}

function plainError(message) {
  const lower = message.toLowerCase();
  if (lower.includes("failed to fetch") || lower.includes("network")) {
    return "The download did not finish. Check the connection and tap Download the model to continue.";
  }
  return "The model did not start. " + message;
}

function formatBytes(n) {
  const mb = n / (1024 * 1024);
  if (mb >= 1024) return (mb / 1024).toFixed(1) + " GB";
  return Math.round(mb) + " MB";
}

async function send() {
  const text = input.value.trim();
  if (!text || busy || !wllama) return;
  input.value = "";
  messages.push({ role: "user", content: text, raw: text });
  messages.push({ role: "assistant", content: "", raw: "", pending: true });
  render();
  setBusy(true);
  statusEl.textContent = "Writing…";
  abort = new AbortController();
  const clean = messages.slice(0, -2).map((message) => ({
    role: message.role,
    content: message.role === "assistant" ? visibleReply(message.raw, showThink.checked) : message.raw,
  })).filter((message) => message.content.trim());
  clean.push({ role: "user", content: text });
  try {
    await wllama.createChatCompletion({
      messages: clean,
      stream: true,
      max_tokens: 512,
      temperature: 0.7,
      top_p: 0.9,
      abortSignal: abort.signal,
      chat_template_kwargs: { enable_thinking: showThink.checked },
      onData: (chunk) => {
        const piece = chunk && chunk.choices && chunk.choices[0] && chunk.choices[0].delta
          ? chunk.choices[0].delta.content || ""
          : "";
        if (!piece) return;
        const last = messages[messages.length - 1];
        last.raw += piece;
        last.content = last.raw;
        render();
      },
    });
    statusEl.textContent = "Ready";
  } catch (error) {
    const name = error && error.name;
    const aborted = name === "AbortError" || name === "WllamaAbortError" ||
      (error && /abort/i.test(String(error.message || "")));
    if (aborted) {
      statusEl.textContent = "Stopped.";
    } else {
      const message = error && error.message ? error.message : String(error);
      log(message);
      statusEl.textContent = message;
    }
  } finally {
    const last = messages[messages.length - 1];
    if (last) last.pending = false;
    setBusy(false);
    abort = null;
    render();
  }
}

downloadButton.addEventListener("click", () => {
  start();
});
sendButton.addEventListener("click", () => {
  if (busy) {
    if (abort) abort.abort();
    return;
  }
  send();
});
newChatButton.addEventListener("click", () => {
  if (abort) abort.abort();
  messages.splice(0, messages.length);
  statusEl.textContent = "Ready";
  render();
});
showThink.addEventListener("change", render);
input.addEventListener("keydown", (event) => {
  if (event.key === "Enter" && !event.shiftKey) {
    event.preventDefault();
    if (!busy) send();
  }
});

engineDescription();
log(window.crossOriginIsolated
  ? "This tab can use several threads."
  : "This tab is using one thread. Chat still works.");
