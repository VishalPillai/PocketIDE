import json
import threading
import time
import http.server
import socketserver
import os
import sys
from typing import Dict, Any, List, Optional, Callable

# Global GUI state for PocketIDE
_current_bridge: Optional['GuiBridge'] = None
_active_callback = None


def get_current_bridge() -> 'GuiBridge':
    global _current_bridge
    if _current_bridge is None:
        _current_bridge = GuiBridge()
    return _current_bridge


def reset_bridge(callback=None):
    global _current_bridge, _active_callback
    if _current_bridge is not None:
        _current_bridge.shutdown()
    _active_callback = callback
    _current_bridge = GuiBridge(callback)
    return _current_bridge


def notify_gui_ready(html_or_url: str, title: str = "GUI Preview"):
    global _active_callback
    if _active_callback is not None:
        try:
            if hasattr(_active_callback, "onGui"):
                _active_callback.onGui(html_or_url, title)
            elif hasattr(_active_callback, "onStdout"):
                _active_callback.onStdout(f"[GUI Window Ready: {title}]\n")
        except Exception:
            pass


class GuiBridge:
    def __init__(self, callback=None):
        self.callback = callback
        self.root_window = None
        self.turtle_data = None
        self.matplotlib_html = None
        self.server: Optional[http.server.ThreadingHTTPServer] = None
        self.server_thread: Optional[threading.Thread] = None
        self.port: Optional[int] = None
        self.is_running = False
        self.stop_event = threading.Event()
        self.pending_updates: List[Dict[str, Any]] = []
        self.pending_dialogs: List[Dict[str, Any]] = []
        self.lock = threading.RLock()
        self.timers: List[Dict[str, Any]] = []
        self._timer_counter = 0

    def register_root(self, root):
        self.root_window = root

    def register_turtle(self, turtle_state):
        self.turtle_data = turtle_state

    def register_matplotlib(self, html: str):
        self.matplotlib_html = html

    def add_update(self, update: Dict[str, Any]):
        with self.lock:
            self.pending_updates.append(update)

    def add_dialog(self, dialog: Dict[str, Any]):
        with self.lock:
            self.pending_dialogs.append(dialog)

    def add_timer(self, delay_ms: int, func: Callable, args=None, kwargs=None) -> int:
        with self.lock:
            self._timer_counter += 1
            t_id = self._timer_counter
            fire_time = time.time() + (delay_ms / 1000.0)
            self.timers.append({
                "id": t_id,
                "fire_time": fire_time,
                "func": func,
                "args": args or (),
                "kwargs": kwargs or {}
            })
            return t_id

    def cancel_timer(self, timer_id: int):
        with self.lock:
            self.timers = [t for t in self.timers if t["id"] != timer_id]

    def process_timers(self):
        now = time.time()
        to_run = []
        with self.lock:
            remaining = []
            for t in self.timers:
                if t["fire_time"] <= now:
                    to_run.append(t)
                else:
                    remaining.append(t)
            self.timers = remaining

        for t in to_run:
            try:
                t["func"](*t["args"], **t["kwargs"])
            except Exception as e:
                sys.stderr.write(f"Timer error: {e}\n")

    def start_server(self) -> Optional[int]:
        if self.server is not None:
            return self.port

        bridge_self = self

        class Handler(http.server.BaseHTTPRequestHandler):
            def log_message(self, format, *args):
                pass  # Suppress console logging

            def do_GET(self):
                if self.path == "/" or self.path.startswith("/?"):
                    html = bridge_self.generate_html(live_mode=True)
                    data = html.encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "text/html; charset=utf-8")
                    self.send_header("Content-Length", str(len(data)))
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.end_headers()
                    self.wfile.write(data)
                elif self.path == "/api/poll":
                    bridge_self.process_timers()
                    with bridge_self.lock:
                        updates = list(bridge_self.pending_updates)
                        dialogs = list(bridge_self.pending_dialogs)
                        bridge_self.pending_updates.clear()
                        bridge_self.pending_dialogs.clear()

                    resp = json.dumps({"updates": updates, "dialogs": dialogs, "alive": not bridge_self.stop_event.is_set()})
                    data = resp.encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.end_headers()
                    self.wfile.write(data)
                else:
                    self.send_response(404)
                    self.end_headers()

            def do_POST(self):
                content_len = int(self.headers.get("Content-Length", 0))
                body = self.rfile.read(content_len) if content_len > 0 else b"{}"
                try:
                    payload = json.loads(body.decode("utf-8"))
                except Exception:
                    payload = {}

                if self.path == "/api/event":
                    bridge_self.handle_event(payload)
                    bridge_self.process_timers()

                    with bridge_self.lock:
                        updates = list(bridge_self.pending_updates)
                        dialogs = list(bridge_self.pending_dialogs)
                        bridge_self.pending_updates.clear()
                        bridge_self.pending_dialogs.clear()

                    resp = json.dumps({"status": "ok", "updates": updates, "dialogs": dialogs})
                    data = resp.encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.end_headers()
                    self.wfile.write(data)

                elif self.path == "/api/close":
                    bridge_self.stop_event.set()
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.end_headers()
                    self.wfile.write(b'{"status":"closed"}')

                else:
                    self.send_response(404)
                    self.end_headers()

            def do_OPTIONS(self):
                self.send_response(200)
                self.send_header("Access-Control-Allow-Origin", "*")
                self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
                self.send_header("Access-Control-Allow-Headers", "Content-Type")
                self.end_headers()

        try:
            self.server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            self.port = self.server.server_address[1]
            self.server_thread = threading.Thread(target=self.server.serve_forever, daemon=True)
            self.server_thread.start()
            self.is_running = True
            return self.port
        except Exception as e:
            sys.stderr.write(f"Warning: Could not start GUI server: {e}\n")
            return None

    def handle_event(self, payload: Dict[str, Any]):
        widget_id = payload.get("id")
        event_name = payload.get("event")
        values = payload.get("values", {})

        # 1. Update any widget values submitted from the client
        if self.root_window is not None:
            for wid, val in values.items():
                widget = self.root_window.find_widget_by_id(wid)
                if widget is not None:
                    widget.sync_value_from_client(val)

        # 2. Dispatch event to the target widget
        if self.root_window is not None and widget_id:
            target = self.root_window.find_widget_by_id(widget_id)
            if target is not None:
                target.dispatch_event(event_name, payload)

    def mainloop(self):
        title = self.root_window.title_text if self.root_window else "PocketIDE GUI"
        port = self.start_server()
        if port:
            url = f"http://127.0.0.1:{port}"
            notify_gui_ready(url, title)
            # Wait until user closes window or root.destroy() is called
            while not self.stop_event.is_set():
                self.process_timers()
                time.sleep(0.05)
        else:
            # Fallback to pure HTML preview
            html = self.generate_html(live_mode=False)
            notify_gui_ready(html, title)

        self.shutdown()

    def shutdown(self):
        self.stop_event.set()
        if self.server:
            try:
                self.server.shutdown()
                self.server.server_close()
            except Exception:
                pass
            self.server = None
            self.server_thread = None

    def generate_html(self, live_mode: bool = False) -> str:
        if self.turtle_data is not None:
            return self.generate_turtle_html()
        if self.matplotlib_html is not None:
            return self.matplotlib_html
        if self.root_window is not None:
            return self.root_window.render_html(live_mode=live_mode, port=self.port)

        return """<!DOCTYPE html><html><body style="background:#1e1e1e;color:#fff;font-family:sans-serif;padding:20px;"><h3>No GUI created</h3></body></html>"""

    def generate_turtle_html(self) -> str:
        data_json = json.dumps(self.turtle_data)
        return f"""<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>PocketIDE Turtle Graphics</title>
<style>
* {{ box-sizing: border-box; margin: 0; padding: 0; }}
html, body {{
    width: 100%;
    height: 100%;
}}
body {{
    background: #181818;
    color: #e0e0e0;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 100%;
    overflow: hidden;
}}
#toolbar {{
    background: #252526;
    padding: 8px 12px;
    display: flex;
    align-items: center;
    gap: 10px;
    border-bottom: 1px solid #333;
    font-size: 13px;
}}
.btn {{
    background: #333;
    color: #fff;
    border: 1px solid #444;
    padding: 5px 12px;
    border-radius: 4px;
    cursor: pointer;
    font-size: 12px;
}}
.btn:hover {{ background: #444; }}
.btn-primary {{ background: #2e7d32; border-color: #388e3c; }}
#canvas-container {{
    flex: 1;
    display: flex;
    justify-content: center;
    align-items: center;
    overflow: hidden;
    background: #121212;
    position: relative;
    padding: 8px;
}}
canvas {{
    display: block;
    flex: 0 0 auto;
    width: 90vw;
    height: 90vw;
    background: #ffffff;
    box-shadow: 0 4px 20px rgba(0,0,0,0.5);
    border-radius: 8px;
    max-width: 600px;
    max-height: 600px;
    object-fit: contain;
}}
#status {{
    color: #888;
    margin-left: auto;
    font-size: 11px;
}}
</style>
</head>
<body>
<div id="toolbar">
    <span style="font-weight: bold; color: #4CAF50;">🐢 Turtle Graphics</span>
    <button class="btn btn-primary" onclick="restartAnimation()">▶ Replay</button>
    <button class="btn" onclick="toggleInstant()">⚡ Instant</button>
    <button class="btn" onclick="downloadImage()">💾 Save Image</button>
    <span id="status">Ready</span>
</div>
<div id="canvas-container">
    <canvas id="turtleCanvas" width="600" height="600"></canvas>
</div>
<script>
const data = {data_json};
const canvas = document.getElementById('turtleCanvas');
const ctx = canvas.getContext('2d');
const status = document.getElementById('status');
const canvasContainer = document.getElementById('canvas-container');

function layoutCanvas() {{
    const viewportWidth = window.innerWidth || document.documentElement.clientWidth || 600;
    const viewportHeight = window.innerHeight || document.documentElement.clientHeight || 600;
    const toolbarHeight = document.getElementById('toolbar').getBoundingClientRect().height;
    const containerHeight = Math.max(120, viewportHeight - toolbarHeight);
    const canvasSize = Math.max(100, Math.min(600, viewportWidth * 0.9, containerHeight - 16));
    document.documentElement.style.height = viewportHeight + 'px';
    document.body.style.height = viewportHeight + 'px';
    canvasContainer.style.height = containerHeight + 'px';
    canvasContainer.style.flex = 'none';
    canvas.style.width = canvasSize + 'px';
    canvas.style.height = canvasSize + 'px';
}}

layoutCanvas();
window.addEventListener('resize', layoutCanvas);

let animIndex = 0;
let animTimer = null;
let instant = false;

// Compute scale so drawing fits on screen
const commands = data.commands || [];
let minX = 0, maxX = 0, minY = 0, maxY = 0;
for (const cmd of commands) {{
    if (cmd.x !== undefined) {{ minX = Math.min(minX, cmd.x); maxX = Math.max(maxX, cmd.x); }}
    if (cmd.x1 !== undefined) {{ minX = Math.min(minX, cmd.x1, cmd.x2); maxX = Math.max(maxX, cmd.x1, cmd.x2); }}
    if (cmd.y !== undefined) {{ minY = Math.min(minY, cmd.y); maxY = Math.max(maxY, cmd.y); }}
    if (cmd.y1 !== undefined) {{ minY = Math.min(minY, cmd.y1, cmd.y2); maxY = Math.max(maxY, cmd.y1, cmd.y2); }}
}}
const maxBound = Math.max(Math.abs(minX), Math.abs(maxX), Math.abs(minY), Math.abs(maxY), 50);
const scale = Math.min(1.0, (canvas.width * 0.42) / maxBound);

function restartAnimation() {{
    if (animTimer) clearTimeout(animTimer);
    animIndex = 0;
    render(true);
}}

function toggleInstant() {{
    instant = !instant;
    restartAnimation();
}}

function downloadImage() {{
    const a = document.createElement('a');
    a.download = 'turtle_drawing.png';
    a.href = canvas.toDataURL();
    a.click();
}}

function render(animate = true) {{
    ctx.fillStyle = data.bgcolor || '#ffffff';
    ctx.fillRect(0, 0, canvas.width, canvas.height);

    const cx = canvas.width / 2;
    const cy = canvas.height / 2;

    if (instant || !animate) {{
        for (let i = 0; i < commands.length; i++) {{
            executeCommand(commands[i], cx, cy, scale);
        }}
        status.textContent = 'Completed (' + commands.length + ' steps)';
        return;
    }}

    status.textContent = 'Drawing...';
    function step() {{
        const batch = Math.max(1, Math.floor(commands.length / 80));
        for (let b = 0; b < batch && animIndex < commands.length; b++) {{
            executeCommand(commands[animIndex], cx, cy, scale);
            animIndex++;
        }}
        if (animIndex < commands.length) {{
            animTimer = setTimeout(step, 8);
        }} else {{
            status.textContent = 'Completed (' + commands.length + ' steps)';
        }}
    }}
    step();
}}

function executeCommand(cmd, cx, cy, s) {{
    switch (cmd.op) {{
        case 'line':
            ctx.beginPath();
            ctx.moveTo(cx + cmd.x1 * s, cy - cmd.y1 * s);
            ctx.lineTo(cx + cmd.x2 * s, cy - cmd.y2 * s);
            ctx.strokeStyle = cmd.color || '#000';
            ctx.lineWidth = Math.max(1, (cmd.width || 1) * s);
            ctx.lineCap = 'round';
            ctx.stroke();
            break;
        case 'polygon':
            ctx.beginPath();
            if (cmd.points && cmd.points.length > 0) {{
                ctx.moveTo(cx + cmd.points[0][0] * s, cy - cmd.points[0][1] * s);
                for (let i = 1; i < cmd.points.length; i++) {{
                    ctx.lineTo(cx + cmd.points[i][0] * s, cy - cmd.points[i][1] * s);
                }}
            }}
            ctx.closePath();
            if (cmd.fill) {{
                ctx.fillStyle = cmd.fill;
                ctx.fill();
            }}
            if (cmd.outline) {{
                ctx.strokeStyle = cmd.outline;
                ctx.lineWidth = Math.max(1, (cmd.width || 1) * s);
                ctx.stroke();
            }}
            break;
        case 'circle':
            ctx.beginPath();
            ctx.arc(cx + cmd.x * s, cy - cmd.y * s, cmd.radius * s, 0, Math.PI * 2);
            if (cmd.fill) {{
                ctx.fillStyle = cmd.fill;
                ctx.fill();
            }}
            ctx.strokeStyle = cmd.color || '#000';
            ctx.lineWidth = Math.max(1, (cmd.width || 1) * s);
            ctx.stroke();
            break;
        case 'dot':
            ctx.beginPath();
            ctx.arc(cx + cmd.x * s, cy - cmd.y * s, Math.max(2, ((cmd.size || 4) / 2) * s), 0, Math.PI * 2);
            ctx.fillStyle = cmd.color || '#000';
            ctx.fill();
            break;
        case 'text':
            ctx.font = Math.max(10, (cmd.fontSize || 12) * s) + 'px ' + (cmd.fontFace || 'sans-serif');
            ctx.fillStyle = cmd.color || '#000';
            ctx.fillText(cmd.text, cx + cmd.x * s, cy - cmd.y * s);
            break;
    }}
}}

render(true);
</script>
</body>
</html>
"""
