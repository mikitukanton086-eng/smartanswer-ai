const bridge = window.AndroidBridge;
const list = document.getElementById("messages");
const empty = document.getElementById("empty");
const input = document.getElementById("input");
const send = document.getElementById("send");
const form = document.getElementById("composer");
let history = [];
let busy = false;
const MIN_GAP = 31000;
let lastRequest = 0;

// ---- мост к Android ----
const pending = {};
let seq = 0;
window.__androidResult = (id, json) => {
  const cb = pending[id]; delete pending[id];
  if (!cb) return;
  try { cb(JSON.parse(json)); } catch { cb({ error: "Не удалось прочитать ответ." }); }
};
function askAI(messages) {
  return new Promise(resolve => {
    const id = "c" + (++seq);
    pending[id] = resolve;
    bridge.chat(JSON.stringify(messages), id);
  });
}

// ---- мини-markdown: **жирный**, `код`, ```блоки```, списки ----
function esc(s) { return s.replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c])); }
function inline(s) {
  return esc(s)
    .replace(/`([^`]+)`/g, "<code>$1</code>")
    .replace(/\*\*([^*]+)\*\*/g, "<b>$1</b>")
    .replace(/(^|[^*])\*([^*\n]+)\*/g, "$1<i>$2</i>");
}
function render(md) {
  const out = [];
  const parts = md.split(/```[a-zA-Z0-9]*\n?/);
  parts.forEach((part, i) => {
    if (i % 2 === 1) { out.push("<pre><code>" + esc(part.replace(/\n$/, "")) + "</code></pre>"); return; }
    let listType = null, buf = [];
    const flush = () => { if (listType) { out.push(`<${listType}>${buf.join("")}</${listType}>`); listType = null; buf = []; } };
    part.split(/\n{2,}/).forEach(block => {
      const lines = block.split("\n").filter(l => l.trim() !== "");
      if (!lines.length) return;
      const para = [];
      lines.forEach(line => {
        const ul = line.match(/^\s*[-•*]\s+(.*)/), ol = line.match(/^\s*\d+[.)]\s+(.*)/);
        if (ul || ol) {
          if (para.length) { flush(); out.push("<p>" + para.splice(0).map(inline).join("<br>") + "</p>"); }
          const t = ul ? "ul" : "ol";
          if (listType !== t) { flush(); listType = t; }
          buf.push("<li>" + inline((ul || ol)[1]) + "</li>");
        } else {
          flush();
          const h = line.match(/^#{1,6}\s+(.*)/);
          para.push(h ? "**" + h[1] + "**" : line);
        }
      });
      flush();
      if (para.length) out.push("<p>" + para.map(inline).join("<br>") + "</p>");
    });
  });
  return out.join("");
}

// ---- интерфейс ----
function toast(text) {
  let t = document.querySelector(".toast");
  if (!t) { t = document.createElement("div"); t.className = "toast"; document.body.append(t); }
  t.textContent = text; t.classList.add("show");
  clearTimeout(t._h); t._h = setTimeout(() => t.classList.remove("show"), 1400);
}
function scrollDown() { list.scrollTop = list.scrollHeight; }
function addMessage(role, text) {
  empty.hidden = true;
  const el = document.createElement("div");
  el.className = "msg " + role;
  if (role === "assistant") {
    el.innerHTML = render(text);
    const copy = document.createElement("button");
    copy.className = "copy"; copy.type = "button"; copy.textContent = "Копировать";
    copy.addEventListener("click", () => { bridge.copy(text); toast("Скопировано"); });
    el.append(copy);
  } else {
    el.textContent = text;
  }
  list.append(el); scrollDown();
  return el;
}
function autosize() { input.style.height = "auto"; input.style.height = Math.min(input.scrollHeight, 110) + "px"; }
function updateSend() { send.disabled = busy || !input.value.trim(); }

input.addEventListener("input", () => { autosize(); updateSend(); });
input.addEventListener("keydown", e => {
  if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); form.requestSubmit(); }
});

form.addEventListener("submit", async e => {
  e.preventDefault();
  const text = input.value.trim();
  if (!text || busy) return;
  busy = true; input.value = ""; autosize(); updateSend();
  addMessage("user", text);
  history.push({ role: "user", text });

  const typing = document.createElement("div");
  typing.className = "msg assistant typing"; typing.innerHTML = "<i></i><i></i><i></i>";
  list.append(typing); scrollDown();

  // Бесплатный режим: не чаще одного запроса в 30 секунд.
  let wait = lastRequest + MIN_GAP - Date.now();
  if (wait > 0) {
    const note = document.createElement("div");
    note.className = "wait";
    typing.after(note);
    while (wait > 0) {
      note.textContent = `Бесплатный режим: отправлю через ${Math.ceil(wait / 1000)} с`;
      scrollDown();
      await new Promise(r => setTimeout(r, Math.min(1000, wait)));
      wait = lastRequest + MIN_GAP - Date.now();
    }
    note.remove();
  }
  lastRequest = Date.now();
  const res = await askAI(history);
  lastRequest = Date.now();
  typing.remove();
  if (res.error) {
    history.pop();
    const el = addMessage("error", res.error);
    el.className = "msg error";
    input.value = text; autosize();
  } else {
    history.push({ role: "assistant", text: res.text });
    addMessage("assistant", res.text);
  }
  busy = false; updateSend();
});

document.getElementById("paste").addEventListener("click", () => {
  const t = bridge.paste();
  if (!t) { toast("Буфер обмена пуст"); return; }
  const s = input.selectionStart ?? input.value.length, en = input.selectionEnd ?? input.value.length;
  input.value = input.value.slice(0, s) + t + input.value.slice(en);
  autosize(); updateSend(); input.focus();
});
document.getElementById("newChat").addEventListener("click", () => {
  if (busy) return;
  history = [];
  list.querySelectorAll(".msg").forEach(m => m.remove());
  empty.hidden = false;
});
document.getElementById("minimize").addEventListener("click", () => bridge.minimize());
document.getElementById("close").addEventListener("click", () => bridge.closeBubble());

window.onPanelShown = () => {};
updateSend();
