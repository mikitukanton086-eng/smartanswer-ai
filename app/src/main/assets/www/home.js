const bridge = window.AndroidBridge;
const toggle = document.getElementById("toggle");
const statusBox = document.getElementById("status");
const stateBox = document.getElementById("state");

function refresh() {
  const running = bridge.bubbleRunning();
  stateBox.innerHTML = running ? "<i></i> Включено" : "<i class=\"off\"></i> Выключено";
  toggle.textContent = running ? "Выключить плавающее окно" : "✦ Включить плавающее окно";
  toggle.classList.toggle("stop", running);
  if (running) statusBox.textContent = "Кнопка AI на экране — можно закрыть это приложение.";
  else if (!bridge.canDrawOverlays()) statusBox.textContent = "Понадобится разрешение «Поверх других приложений» — его попросят при включении.";
  else statusBox.textContent = "";
}
window.refresh = refresh;

toggle.addEventListener("click", () => {
  if (bridge.bubbleRunning()) { bridge.closeBubble(); setTimeout(refresh, 300); return; }
  if (!bridge.canDrawOverlays()) {
    statusBox.textContent = "Найдите SmartAnswer AI в списке, включите разрешение и вернитесь назад.";
  }
  bridge.openBubble();
});

refresh();
