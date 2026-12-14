import { Wllama } from "./vendor/wllama/esm/index.js";

const MODEL_URL =
  "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf";
const MODEL_BYTES = 639446688;

const setup = document.querySelector("#setup");
const chat = document.querySelector("#chat");
const composer = document.querySelector("#composer");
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
const settings = document.querySelector("#settings");
const openSettings = document.querySelector("#openSettings");
const closeSettings = document.querySelector("#closeSettings");

const messages = [];
let wllama = null;
let busy = false;
let abort = null;
let mode = "Starting";
let retriedSafe = false;
let activeThreads = 1;

const THREAD_KEY = "asmchat.threads";
const FALLBACK_KEY = "asmchat.threadFallback";
const GPU_KEY = "asmchat.gpu";
const CTX = 2048;
const RESERVE_FOR_REPLY = 512;
// Past replies are written back exactly as they were generated.
// The stock Qwen template drops the empty thinking note on later turns,
// so the reply no longer matches and the whole conversation is read again.
const CHAT_TEMPLATE = `{%- for message in messages %}
{{- '<|im_start|>' + message.role + '\n' + message.content + '<|im_end|>\n' }}
{%- endfor %}
{%- if add_generation_prompt %}
{{- '<|im_start|>assistant\n' }}
{%- if enable_thinking is defined and enable_thinking is false %}
{{- '<think>\n\n</think>\n\n' }}
{%- endif %}
{%- endif %}`;

const THINKING_PREFIX = "<think>\n\n</think>\n\n";

function log(line) {
  logEl.textContent = (logEl.textContent + line + "\n").slice(-8000);
}

function isMobile() {
  return /Android|iPhone|iPad|iPod/i.test(navigator.userAgent);
}

function hardwareThreads() {
  const cores = navigator.hardwareConcurrency || 4;
  const leaveOneFree = cores > 2 ? cores - 1 : cores;
  return Math.max(1, Math.min(4, leaveOneFree));
}

function savedThreadCount() {
  if (localStorage.getItem(FALLBACK_KEY) === "1") return 1;
  const n = Number(localStorage.getItem(THREAD_KEY));
  if (n >= 1 && n <= 4) return n;
  return hardwareThreads();
}

function gpuWanted() {
  const saved = localStorage.getItem(GPU_KEY);
  if (saved === "1") return true;
  if (saved === "0") return false;
  return !isMobile() && typeof navigator.gpu === "object" && !!navigator.gpu;
}

// The graphics chip stays off unless the experimental switch is on.
// Several threads are used when this tab is cross-origin isolated.
function loadPlan() {
  const isolated = window.crossOriginIsolated === true;
  const threads = isolated ? savedThreadCount() : 1;
  const gpu = gpuWanted() && typeof navigator.gpu === "object" && navigator.gpu;
  const threadLabel = threads === 1 ? "1 thread" : threads + " threads";
  return {
    n_gpu_layers: gpu ? 999 : 0,
    n_threads: threads,
    flash_attn: false,
    label: (gpu ? "graphics chip, " : "processor, ") + threadLabel,
  };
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

function looksBroken(text) {
  const words = text.trim().split(/\s+/).filter((word) => word.length > 1);
  if (words.length < 12) return false;
  let good = 0;
  for (const word of words) {
    const core = word.replace(/^[^A-Za-z]+|[^A-Za-z]+$/g, "");
    if (/^[A-Za-z]{2,}$/.test(core)) good += 1;
  }
  return good / words.length < 0.4;
}

function appendMarkdown(parent, source) {
  const parts = source.split(/(\*\*[^*]+\*\*|`[^`]+`|\*[^*]+\*)/g);
  for (const part of parts) {
    if (!part) continue;
    if (part.startsWith("**") && part.endsWith("**")) {
      const strong = document.createElement("strong");
      strong.textContent = part.slice(2, -2);
      parent.append(strong);
    } else if (part.startsWith("`") && part.endsWith("`")) {
      const code = document.createElement("code");
      code.textContent = part.slice(1, -1);
      parent.append(code);
    } else if (part.startsWith("*") && part.endsWith("*") && part.length > 2) {
      const em = document.createElement("em");
      em.textContent = part.slice(1, -1);
      parent.append(em);
    } else {
      parent.append(document.createTextNode(part));
    }
  }
}

function formatStats(message) {
  if (!message.stats || !message.stats.tokens) return "";
  const bits = [`${message.stats.tokens} token${message.stats.tokens === 1 ? "" : "s"}`];
  if (message.stats.perSec) bits.push(`${message.stats.perSec.toFixed(1)} tokens/sec`);
  if (message.stats.firstMs != null) bits.push(`first word in ${(message.stats.firstMs / 1000).toFixed(1)} s`);
  const threads = message.stats.threads || activeThreads;
  bits.push(threads === 1 ? "1 thread" : threads + " threads");
  return bits.join(" · ");
}

function render() {
  empty.classList.toggle("hidden", messages.length > 0);
  messagesEl.replaceChildren();
  for (const message of messages) {
    if (message.role === "user") {
      const row = document.createElement("div");
      row.className = "user-row";
      const bubble = document.createElement("div");
      bubble.className = "user-bubble";
      bubble.textContent = message.raw;
      row.append(bubble);
      messagesEl.append(row);
      continue;
    }
    const block = document.createElement("div");
    const body = document.createElement("div");
    body.className = "assistant";
    const visible = visibleReply(message.raw, showThink.checked);
    if (visible) appendMarkdown(body, visible);
    else body.textContent = message.pending ? "Writing…" : "";
    block.append(body);
    if (message.complete && message.stats) {
      const stats = document.createElement("p");
      stats.className = "stats";
      stats.textContent = formatStats(message);
      block.append(stats);
    }
    messagesEl.append(block);
  }
  chat.scrollTop = chat.scrollHeight;
}

function setBusy(on) {
  busy = on;
  sendButton.textContent = on ? "■" : "↑";
  sendButton.setAttribute("aria-label", on ? "Stop" : "Send");
}

function engineDescription() {
  engineLine.textContent =
    "This browser chat uses llama.cpp (" + mode + "). The Android app uses the assembly engine. Both stay on this device.";
}

async function createEngine() {
  const wasm = new URL("./vendor/wllama/esm/wasm/wllama.wasm", import.meta.url).href;
  wllama = new Wllama(
    { default: wasm },
    {
      logger: {
        debug: () => {},
        log: (...args) => log(args.join(" ")),
        warn: (...args) => {
          const line = args.join(" ");
          if (line.includes("Failed to get an adapter") && !gpuWanted()) return;
          log(line);
        },
        error: (...args) => log(args.join(" ")),
      },
    },
  );
}

async function discardBadCache() {
  try {
    const blob = await wllama.cacheManager.open(MODEL_URL);
    if (blob && blob.size > 0 && blob.size !== MODEL_BYTES) {
      log("Saved model is " + blob.size + " bytes, expected " + MODEL_BYTES + ". Downloading it again.");
      await wllama.cacheManager.delete(MODEL_URL);
    }
  } catch (error) {
    log("Could not check the saved model: " + (error && error.message ? error.message : error));
  }
}

async function loadModel(plan) {
  log("Loading model. gpu layers " + plan.n_gpu_layers + ", threads " + plan.n_threads);
  await discardBadCache();
  await wllama.loadModelFromUrl(MODEL_URL, {
    n_ctx: CTX,
    n_threads: plan.n_threads,
    n_parallel: 1,
    n_gpu_layers: plan.n_gpu_layers,
    flash_attn: plan.flash_attn,
    chat_template: CHAT_TEMPLATE,
    useCache: true,
    progressCallback: ({ loaded, total }) => {
      const known = total > 0 ? total : MODEL_BYTES;
      progress.classList.remove("hidden");
      progress.value = Math.min(1000, Math.round((loaded / known) * 1000));
      progressText.textContent = "Downloaded " + formatBytes(loaded) + " of " + formatBytes(known) + ".";
    },
  });
  mode = plan.label;
  activeThreads = plan.n_threads;
}

async function start() {
  setupError.textContent = "";
  downloadButton.disabled = true;
  statusEl.textContent = "Loading the model. The first time can take a while.";
  progress.classList.remove("hidden");
  try {
    await createEngine();
    const plan = loadPlan();
    try {
      await loadModel(plan);
    } catch (error) {
      if (plan.n_gpu_layers === 0) throw error;
      log("Graphics chip failed. Using the processor instead.");
      await wllama.exit().catch(() => {});
      await createEngine();
      const threads = plan.n_threads;
      await loadModel({
        n_gpu_layers: 0,
        n_threads: threads,
        flash_attn: false,
        label: "processor, " + (threads === 1 ? "1 thread" : threads + " threads"),
      });
    }
    setup.classList.add("hidden");
    chat.classList.remove("hidden");
    composer.classList.remove("hidden");
    newChatButton.hidden = false;
    statusEl.textContent = "Ready";
    engineDescription();
    log("Model is ready (" + mode + ").");
  } catch (error) {
    const message = error && error.message ? error.message : String(error);
    log(message);
    setupError.textContent = plainError(message);
    downloadButton.disabled = false;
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

async function complete(history, target) {
  const started = performance.now();
  let firstMs = null;
  let tokens = 0;
  let perSec = null;
  let loggedPrompt = false;
  abort = new AbortController();
  await wllama.createChatCompletion({
    messages: history,
    stream: true,
    max_tokens: 512,
    temperature: 0.7,
    top_p: 0.9,
    abortSignal: abort.signal,
    cache_prompt: true,
    chat_template_kwargs: { enable_thinking: showThink.checked },
    onData: (chunk) => {
      const piece = chunk && chunk.choices && chunk.choices[0] && chunk.choices[0].delta
        ? chunk.choices[0].delta.content || ""
        : "";
      if (chunk && chunk.timings && chunk.timings.predicted_n) {
        tokens = chunk.timings.predicted_n;
        perSec = chunk.timings.predicted_per_second || null;
      }
      if (!loggedPrompt && chunk && chunk.timings && chunk.timings.prompt_ms != null) {
        loggedPrompt = true;
        const cached = chunk.usage && chunk.usage.prompt_tokens_details
          ? chunk.usage.prompt_tokens_details.cached_tokens
          : chunk.timings.cache_n;
        log(
          "Prompt " + (chunk.timings.prompt_n || "?") + " tokens in " +
          Math.round(chunk.timings.prompt_ms) + " ms" +
          (cached != null ? " (" + cached + " already in memory)" : "") + ".",
        );
      }
      if (!piece) return;
      if (firstMs == null) firstMs = performance.now() - started;
      if (!tokens) tokens += 1;
      target.raw += piece;
      target.stats = { tokens, perSec, firstMs, threads: activeThreads };
      render();
    },
  });
  const elapsed = (performance.now() - started) / 1000;
  if (!perSec && tokens > 0 && elapsed > 0) perSec = tokens / elapsed;
  target.stats = { tokens, perSec, firstMs, threads: activeThreads };
  target.complete = true;
  target.pending = false;
}

async function trimForContext(list) {
  const overhead = 12;
  async function count(items) {
    let n = 0;
    for (const item of items) {
      const text = item.content || "";
      try {
        n += (await wllama.tokenize(text)).length + overhead;
      } catch {
        n += Math.ceil(text.length / 4) + overhead;
      }
    }
    return n;
  }
  while (list.length > 1 && (await count(list)) + RESERVE_FOR_REPLY > CTX) {
    list.shift();
    if (list.length > 1 && list[0].role === "assistant") list.shift();
  }
}

async function send() {
  const text = input.value.trim();
  if (!text || busy || !wllama) return;
  input.value = "";
  messages.push({ role: "user", raw: text });
  const reply = {
    role: "assistant",
    raw: "",
    pending: true,
    complete: false,
    stats: null,
    thinkingOff: !showThink.checked,
  };
  messages.push(reply);
  render();
  setBusy(true);
  statusEl.textContent = "Writing…";
  // The empty thinking note is part of the prompt when reasoning is hidden.
  // Putting it back keeps the saved reply a prefix of the next turn.
  const history = messages.slice(0, -2).map((message) => ({
    role: message.role,
    content: message.role === "assistant" && message.thinkingOff
      ? THINKING_PREFIX + message.raw
      : message.raw,
  })).filter((message) => message.content.trim());
  history.push({ role: "user", content: text });
  const before = history.length;
  await trimForContext(history);
  if (history.length < before) {
    log("Older messages were left out so the chat stays inside the memory limit.");
  }
  try {
    await complete(history, reply);
    if (looksBroken(reply.raw) && activeThreads > 1 && !retriedSafe) {
      retriedSafe = true;
      localStorage.setItem(THREAD_KEY, "1");
      localStorage.setItem(FALLBACK_KEY, "1");
      syncSettings();
      log("That reply was not readable. Staying on 1 thread for this browser.");
      statusEl.textContent = "That reply did not look right. Trying again on 1 thread.";
      reply.raw = "";
      reply.pending = true;
      reply.complete = false;
      reply.stats = null;
      render();
      await wllama.exit().catch(() => {});
      await createEngine();
      await loadModel(loadPlan());
      engineDescription();
      await complete(history, reply);
    }
    statusEl.textContent = "Ready";
  } catch (error) {
    const name = error && error.name;
    const aborted = name === "AbortError" || name === "WllamaAbortError" ||
      (error && /abort/i.test(String(error.message || "")));
    reply.pending = false;
    reply.complete = true;
    statusEl.textContent = aborted ? "Stopped." : (error && error.message ? error.message : String(error));
    if (!aborted) log(statusEl.textContent);
  } finally {
    setBusy(false);
    abort = null;
    render();
  }
}

downloadButton.addEventListener("click", () => { start(); });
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
const threadCount = document.querySelector("#threadCount");
const gpuToggle = document.querySelector("#gpuToggle");
const threadNote = document.querySelector("#threadNote");

function syncSettings() {
  const isolated = window.crossOriginIsolated === true;
  threadCount.min = "1";
  threadCount.max = "4";
  threadCount.value = String(isolated ? savedThreadCount() : 1);
  threadCount.disabled = !isolated;
  gpuToggle.checked = gpuWanted();
  gpuToggle.disabled = !(navigator.gpu);
  threadNote.textContent = isolated
    ? "Uses up to 4 threads, leaving one core free. If a reply turns into nonsense, this stays on 1 thread until you change it."
    : "This tab cannot use several threads.";
}

async function applyRuntimeChange() {
  syncSettings();
  if (!wllama) return;
  statusEl.textContent = "Reloading the model…";
  try {
    await wllama.exit().catch(() => {});
    await createEngine();
    await loadModel(loadPlan());
    engineDescription();
    statusEl.textContent = "Ready";
  } catch (error) {
    const message = error && error.message ? error.message : String(error);
    log(message);
    statusEl.textContent = message;
  }
}

threadCount.addEventListener("change", () => {
  const n = Math.max(1, Math.min(4, Number(threadCount.value) || 1));
  localStorage.setItem(THREAD_KEY, String(n));
  localStorage.removeItem(FALLBACK_KEY);
  retriedSafe = false;
  applyRuntimeChange();
});
gpuToggle.addEventListener("change", () => {
  localStorage.setItem(GPU_KEY, gpuToggle.checked ? "1" : "0");
  applyRuntimeChange();
});

openSettings.addEventListener("click", () => {
  syncSettings();
  settings.classList.remove("hidden");
});
closeSettings.addEventListener("click", () => settings.classList.add("hidden"));
showThink.addEventListener("change", render);
input.addEventListener("keydown", (event) => {
  if (event.key === "Enter" && !event.shiftKey) {
    event.preventDefault();
    if (!busy) send();
  }
});

syncSettings();
engineDescription();
{
  const plan = loadPlan();
  log(window.crossOriginIsolated
    ? "This tab can use " + plan.n_threads + " threads." +
      (plan.n_gpu_layers
        ? " The graphics chip is on."
        : " The graphics chip stays off unless you turn it on in Settings.")
    : "This tab is using one thread.");
}
