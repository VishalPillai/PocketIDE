import sys
import json
import html as html_lib
from typing import Dict, Any, List, Optional, Callable, Union

from .constants import *
from . import constants
from . import messagebox
from . import colorchooser
from . import filedialog
from . import font
from . import simpledialog

from pocketide_gui_bridge import get_current_bridge


class TclError(Exception):
    pass


class Event:
    def __init__(self, widget=None, x=0, y=0, char='', keysym='', keycode=0, num=1, width=0, height=0):
        self.widget = widget
        self.x = x
        self.y = y
        self.char = char
        self.keysym = keysym
        self.keycode = keycode
        self.num = num
        self.width = width
        self.height = height


class Variable:
    _counter = 0

    def __init__(self, master=None, value=None, name=None):
        Variable._counter += 1
        self._name = name or f"pyvar_{Variable._counter}"
        self._value = value
        self._callbacks = []

    def set(self, value):
        self._value = value
        bridge = get_current_bridge()
        bridge.add_update({"var_name": self._name, "value": self._value})
        for cb in self._callbacks:
            try:
                cb(self._name, "", "w")
            except Exception:
                pass

    def get(self):
        return self._value

    def trace(self, mode, callback):
        self._callbacks.append(callback)
        return callback

    def trace_add(self, mode, callback):
        return self.trace(mode, callback)

    def __str__(self):
        return str(self.get())


class StringVar(Variable):
    def __init__(self, master=None, value="", name=None):
        super().__init__(master, str(value) if value is not None else "", name)

    def get(self):
        return str(self._value) if self._value is not None else ""


class IntVar(Variable):
    def __init__(self, master=None, value=0, name=None):
        super().__init__(master, int(value) if value is not None else 0, name)

    def get(self):
        try:
            return int(self._value)
        except (ValueError, TypeError):
            return 0


class DoubleVar(Variable):
    def __init__(self, master=None, value=0.0, name=None):
        super().__init__(master, float(value) if value is not None else 0.0, name)

    def get(self):
        try:
            return float(self._value)
        except (ValueError, TypeError):
            return 0.0


class BooleanVar(Variable):
    def __init__(self, master=None, value=False, name=None):
        super().__init__(master, bool(value) if value is not None else False, name)

    def get(self):
        return bool(self._value)


class Widget:
    _id_counter = 0

    def __init__(self, master=None, widget_type="widget", **kwargs):
        Widget._id_counter += 1
        self.id = f"w_{Widget._id_counter}"
        self.widget_type = widget_type
        self.master = master
        self.children: List['Widget'] = []
        self.options: Dict[str, Any] = dict(kwargs)
        self.geometry_manager = None
        self.geometry_options: Dict[str, Any] = {}
        self.event_bindings: Dict[str, List[Callable]] = {}

        if self.master is not None and hasattr(self.master, 'children'):
            self.master.children.append(self)

    def __getitem__(self, key):
        return self.cget(key)

    def __setitem__(self, key, value):
        self.configure(**{key: value})

    def cget(self, key):
        return self.options.get(key)

    def configure(self, **kwargs):
        self.options.update(kwargs)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "options": kwargs})

    def config(self, **kwargs):
        self.configure(**kwargs)

    def pack(self, **kwargs):
        self.geometry_manager = "pack"
        self.geometry_options = {
            "side": kwargs.get("side", TOP),
            "fill": kwargs.get("fill", NONE),
            "expand": kwargs.get("expand", False),
            "padx": kwargs.get("padx", 0),
            "pady": kwargs.get("pady", 0),
            "ipadx": kwargs.get("ipadx", 0),
            "ipady": kwargs.get("ipady", 0),
            "anchor": kwargs.get("anchor", CENTER)
        }
        return self

    def grid(self, **kwargs):
        self.geometry_manager = "grid"
        self.geometry_options = {
            "row": kwargs.get("row", 0),
            "column": kwargs.get("column", 0),
            "rowspan": kwargs.get("rowspan", 1),
            "columnspan": kwargs.get("columnspan", 1),
            "sticky": kwargs.get("sticky", ""),
            "padx": kwargs.get("padx", 0),
            "pady": kwargs.get("pady", 0),
            "ipadx": kwargs.get("ipadx", 0),
            "ipady": kwargs.get("ipady", 0)
        }
        return self

    def place(self, **kwargs):
        self.geometry_manager = "place"
        self.geometry_options = {
            "x": kwargs.get("x", 0),
            "y": kwargs.get("y", 0),
            "width": kwargs.get("width", None),
            "height": kwargs.get("height", None),
            "relx": kwargs.get("relx", 0),
            "rely": kwargs.get("rely", 0)
        }
        return self

    def pack_forget(self):
        self.geometry_manager = None

    def grid_forget(self):
        self.geometry_manager = None

    def place_forget(self):
        self.geometry_manager = None

    def destroy(self):
        if self.master and hasattr(self.master, 'children') and self in self.master.children:
            self.master.children.remove(self)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "action": "destroy"})

    def bind(self, sequence, func, add=None):
        if sequence not in self.event_bindings:
            self.event_bindings[sequence] = []
        self.event_bindings[sequence].append(func)

    def unbind(self, sequence):
        self.event_bindings.pop(sequence, None)

    def focus(self):
        pass

    def focus_set(self):
        pass

    def winfo_children(self):
        return list(self.children)

    def winfo_width(self):
        return self.options.get("width", 100)

    def winfo_height(self):
        return self.options.get("height", 30)

    def sync_value_from_client(self, value):
        # Update bound variable or text option
        if "textvariable" in self.options and isinstance(self.options["textvariable"], Variable):
            self.options["textvariable"]._value = value
        if "variable" in self.options and isinstance(self.options["variable"], Variable):
            self.options["variable"]._value = value
        if hasattr(self, "_content"):
            self._content = str(value)

    def dispatch_event(self, event_name, payload):
        if event_name == "click":
            cmd = self.options.get("command")
            if callable(cmd):
                try:
                    cmd()
                except Exception as e:
                    sys.stderr.write(f"Button callback error: {e}\n")

        for seq, handlers in self.event_bindings.items():
            ev = Event(widget=self, x=payload.get("x", 0), y=payload.get("y", 0))
            for h in handlers:
                try:
                    h(ev)
                except Exception as e:
                    sys.stderr.write(f"Event handler error ({seq}): {e}\n")

    def find_widget_by_id(self, wid: str) -> Optional['Widget']:
        if self.id == wid:
            return self
        for child in self.children:
            res = child.find_widget_by_id(wid)
            if res is not None:
                return res
        return None

    def render_element_html(self, live_mode: bool) -> str:
        return f'<div id="{self.id}" class="tk-widget"></div>'


class Tk(Widget):
    def __init__(self, screenName=None, baseName=None, className='Tk', useTk=True):
        super().__init__(None, widget_type="root")
        self.title_text = "Tkinter Window"
        self.geometry_str = "400x350"
        self.bg_color = "#f4f4f5"
        self.resizable_w = True
        self.resizable_h = True
        self._after_ids = {}

        bridge = get_current_bridge()
        bridge.register_root(self)

    def title(self, text=None):
        if text is not None:
            self.title_text = str(text)
            bridge = get_current_bridge()
            bridge.add_update({"id": self.id, "title": self.title_text})
        return self.title_text

    def geometry(self, geo_str=None):
        if geo_str is not None:
            self.geometry_str = str(geo_str)
        return self.geometry_str

    def resizable(self, width=None, height=None):
        if width is not None: self.resizable_w = bool(width)
        if height is not None: self.resizable_h = bool(height)
        return (self.resizable_w, self.resizable_h)

    def configure(self, **kwargs):
        if "bg" in kwargs:
            self.bg_color = kwargs["bg"]
        if "background" in kwargs:
            self.bg_color = kwargs["background"]
        super().configure(**kwargs)

    def config(self, **kwargs):
        self.configure(**kwargs)

    def after(self, ms, func=None, *args):
        if func is None:
            time.sleep(ms / 1000.0)
            return None
        bridge = get_current_bridge()
        return bridge.add_timer(ms, func, args)

    def after_cancel(self, timer_id):
        bridge = get_current_bridge()
        bridge.cancel_timer(timer_id)

    def update(self):
        bridge = get_current_bridge()
        bridge.process_timers()

    def update_idletasks(self):
        self.update()

    def quit(self):
        bridge = get_current_bridge()
        bridge.shutdown()

    def destroy(self):
        self.quit()

    def protocol(self, name, func):
        pass

    def mainloop(self, n=0):
        bridge = get_current_bridge()
        bridge.mainloop()

    def render_html(self, live_mode: bool = False, port: Optional[int] = None) -> str:
        # Parse geometry
        geo_w, geo_h = 420, 380
        if "x" in self.geometry_str:
            try:
                parts = self.geometry_str.split("+")[0].split("x")
                geo_w = int(parts[0])
                geo_h = int(parts[1])
            except Exception:
                pass

        # Render children grouped by geometry manager
        body_html = self.render_children_html(self.children, live_mode)

        api_url = f"http://127.0.0.1:{port}" if port else ""

        return f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>{html_lib.escape(self.title_text)}</title>
<style>
* {{ box-sizing: border-box; margin: 0; padding: 0; }}
body {{
    background: #181818;
    color: #222;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
    display: flex;
    justify-content: center;
    align-items: center;
    min-height: 100vh;
    padding: 12px;
}}
.tk-window {{
    width: 100%;
    max-width: {geo_w}px;
    min-height: {geo_h}px;
    background: {self.bg_color};
    border-radius: 10px;
    box-shadow: 0 10px 30px rgba(0,0,0,0.5);
    overflow: hidden;
    display: flex;
    flex-direction: column;
}}
.tk-titlebar {{
    background: #2b2b2b;
    color: #e0e0e0;
    padding: 8px 14px;
    font-size: 13px;
    font-weight: 600;
    display: flex;
    align-items: center;
    justify-content: space-between;
    border-bottom: 1px solid #3c3c3c;
    user-select: none;
}}
.tk-title-controls {{
    display: flex;
    gap: 6px;
}}
.tk-ctrl-btn {{
    width: 12px;
    height: 12px;
    border-radius: 50%;
    display: inline-block;
}}
.ctrl-close {{ background: #ff5f56; cursor: pointer; }}
.ctrl-min {{ background: #ffbd2e; }}
.ctrl-max {{ background: #27c93f; }}

.tk-body {{
    flex: 1;
    padding: 14px;
    position: relative;
    overflow: auto;
    background: {self.bg_color};
}}

/* Widgets */
.tk-label {{
    font-size: 14px;
    color: #111;
    display: inline-block;
}}
.tk-button {{
    background: #e4e4e7;
    color: #18181b;
    border: 1px solid #d4d4d8;
    padding: 7px 16px;
    border-radius: 6px;
    font-size: 13px;
    font-weight: 500;
    cursor: pointer;
    transition: all 0.15s ease;
    box-shadow: 0 1px 2px rgba(0,0,0,0.05);
}}
.tk-button:active {{
    transform: scale(0.97);
    background: #d4d4d8;
}}
.tk-entry {{
    background: #ffffff;
    color: #111;
    border: 1px solid #cbd5e1;
    padding: 6px 10px;
    border-radius: 6px;
    font-size: 14px;
    outline: none;
}}
.tk-entry:focus {{
    border-color: #3b82f6;
    box-shadow: 0 0 0 2px rgba(59,130,246,0.2);
}}
.tk-text {{
    background: #ffffff;
    color: #111;
    border: 1px solid #cbd5e1;
    padding: 8px;
    border-radius: 6px;
    font-size: 13px;
    font-family: monospace;
    width: 100%;
    resize: vertical;
    outline: none;
}}
.tk-frame {{
    border-radius: 4px;
    box-sizing: border-box;
}}
.tk-canvas {{
    background: #ffffff;
    border: 1px solid #e2e8f0;
    border-radius: 6px;
    display: block;
}}
.tk-check {{
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 13px;
    cursor: pointer;
}}
.tk-radio {{
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 13px;
    cursor: pointer;
}}
.tk-scale {{
    width: 100%;
}}

/* Layout */
.layout-pack-col {{
    display: flex;
    flex-direction: column;
    gap: 6px;
}}
.layout-pack-row {{
    display: flex;
    flex-direction: row;
    gap: 6px;
    align-items: center;
}}
.layout-grid {{
    display: grid;
    gap: 8px;
}}

/* Modal Dialog */
#tk-modal-overlay {{
    position: fixed;
    top: 0; left: 0; right: 0; bottom: 0;
    background: rgba(0,0,0,0.6);
    display: none;
    justify-content: center;
    align-items: center;
    z-index: 10000;
}}
.tk-dialog-box {{
    background: #ffffff;
    border-radius: 12px;
    width: 85%;
    max-width: 320px;
    box-shadow: 0 20px 40px rgba(0,0,0,0.4);
    padding: 18px;
    text-align: center;
}}
.tk-dialog-title {{
    font-weight: 700;
    font-size: 16px;
    margin-bottom: 8px;
    color: #1e293b;
}}
.tk-dialog-msg {{
    font-size: 14px;
    color: #475569;
    margin-bottom: 16px;
    line-height: 1.4;
}}
.tk-dialog-btn {{
    background: #2563eb;
    color: #fff;
    border: none;
    padding: 8px 24px;
    border-radius: 6px;
    font-size: 14px;
    font-weight: 600;
    cursor: pointer;
}}
</style>
</head>
<body>

<div class="tk-window">
    <div class="tk-titlebar">
        <span id="tk-title">{html_lib.escape(self.title_text)}</span>
        <div class="tk-title-controls">
            <span class="tk-ctrl-btn ctrl-min"></span>
            <span class="tk-ctrl-btn ctrl-max"></span>
            <span class="tk-ctrl-btn ctrl-close" onclick="closeWindow()"></span>
        </div>
    </div>
    <div class="tk-body" id="{self.id}">
        {body_html}
    </div>
</div>

<div id="tk-modal-overlay">
    <div class="tk-dialog-box">
        <div class="tk-dialog-title" id="dlg-title">Notice</div>
        <div class="tk-dialog-msg" id="dlg-msg">Message here</div>
        <button class="tk-dialog-btn" onclick="closeDialog()">OK</button>
    </div>
</div>

<script>
const LIVE_URL = '{api_url}';

function collectFormValues() {{
    const vals = {{}};
    document.querySelectorAll('[data-tk-id]').forEach(el => {{
        const id = el.getAttribute('data-tk-id');
        if (el.type === 'checkbox') {{
            vals[id] = el.checked;
        }} else if (el.type === 'radio') {{
            if (el.checked) vals[id] = el.value;
        }} else {{
            vals[id] = el.value;
        }}
    }});
    return vals;
}}

function pocketSendEvent(widgetId, eventName, val) {{
    if (!LIVE_URL) return;
    const values = collectFormValues();
    if (val !== undefined) values[widgetId] = val;

    fetch(LIVE_URL + '/api/event', {{
        method: 'POST',
        headers: {{ 'Content-Type': 'application/json' }},
        body: JSON.stringify({{ id: widgetId, event: eventName, values: values }})
    }})
    .then(r => r.json())
    .then(data => {{
        if (data.updates) applyUpdates(data.updates);
        if (data.dialogs && data.dialogs.length > 0) showDialog(data.dialogs[0]);
    }})
    .catch(err => console.error('PocketIDE event error:', err));
}}

function applyUpdates(updates) {{
    for (const u of updates) {{
        if (u.title) {{
            document.getElementById('tk-title').textContent = u.title;
        }}
        if (u.id) {{
            const el = document.getElementById(u.id);
            if (el) {{
                if (u.options) {{
                    if (u.options.text !== undefined) {{
                        if (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') {{
                            el.value = u.options.text;
                        }} else {{
                            el.textContent = u.options.text;
                        }}
                    }}
                    if (u.options.bg || u.options.background) {{
                        el.style.backgroundColor = u.options.bg || u.options.background;
                    }}
                    if (u.options.fg || u.options.foreground) {{
                        el.style.color = u.options.fg || u.options.foreground;
                    }}
                }}
            }}
        }}
    }}
}}

function showDialog(dlg) {{
    document.getElementById('dlg-title').textContent = dlg.title || 'Notice';
    document.getElementById('dlg-msg').textContent = dlg.message || '';
    document.getElementById('tk-modal-overlay').style.display = 'flex';
}}

function closeDialog() {{
    document.getElementById('tk-modal-overlay').style.display = 'none';
}}

function closeWindow() {{
    if (LIVE_URL) {{
        fetch(LIVE_URL + '/api/close', {{ method: 'POST' }});
    }}
}}

// Polling for live updates and background timers
if (LIVE_URL) {{
    setInterval(() => {{
        fetch(LIVE_URL + '/api/poll')
        .then(r => r.json())
        .then(data => {{
            if (data.updates && data.updates.length > 0) applyUpdates(data.updates);
            if (data.dialogs && data.dialogs.length > 0) showDialog(data.dialogs[0]);
        }})
        .catch(() => {{}});
    }}, 200);
}}

// Render all canvas widgets
document.querySelectorAll('canvas[data-canvas-id]').forEach(cv => {{
    const id = cv.getAttribute('data-canvas-id');
    const drawFn = window['drawCanvas_' + id];
    if (typeof drawFn === 'function') drawFn(cv);
}});
</script>
</body>
</html>
"""

    def render_children_html(self, children: List[Widget], live_mode: bool) -> str:
        # Group children by geometry manager
        grids = [c for c in children if c.geometry_manager == "grid"]
        packs = [c for c in children if c.geometry_manager == "pack"]
        places = [c for c in children if c.geometry_manager == "place"]
        others = [c for c in children if c.geometry_manager is None]

        html_parts = []

        if grids:
            html_parts.append('<div class="layout-grid">')
            for c in grids:
                opt = c.geometry_options
                row = opt.get("row", 0) + 1
                col = opt.get("column", 0) + 1
                rspan = opt.get("rowspan", 1)
                cspan = opt.get("columnspan", 1)
                px = opt.get("padx", 0)
                py = opt.get("pady", 0)
                style = f"grid-row: {row} / span {rspan}; grid-column: {col} / span {cspan}; margin: {py}px {px}px;"
                html_parts.append(f'<div style="{style}">{c.render_element_html(live_mode)}</div>')
            html_parts.append('</div>')

        if packs:
            # Check predominant side
            has_horizontal = any(c.geometry_options.get("side") in (LEFT, RIGHT) for c in packs)
            cls = "layout-pack-row" if has_horizontal else "layout-pack-col"
            html_parts.append(f'<div class="{cls}">')
            for c in packs:
                opt = c.geometry_options
                px = opt.get("padx", 0)
                py = opt.get("pady", 0)
                expand = "flex: 1;" if opt.get("expand") else ""
                style = f"margin: {py}px {px}px; {expand}"
                html_parts.append(f'<div style="{style}">{c.render_element_html(live_mode)}</div>')
            html_parts.append('</div>')

        if places:
            html_parts.append('<div style="position:relative; width:100%; height:100%;">')
            for c in places:
                opt = c.geometry_options
                x = opt.get("x", 0)
                y = opt.get("y", 0)
                w = opt.get("width")
                h = opt.get("height")
                w_css = f"width:{w}px;" if w else ""
                h_css = f"height:{h}px;" if h else ""
                style = f"position:absolute; left:{x}px; top:{y}px; {w_css} {h_css}"
                html_parts.append(f'<div style="{style}">{c.render_element_html(live_mode)}</div>')
            html_parts.append('</div>')

        for c in others:
            html_parts.append(c.render_element_html(live_mode))

        return "\n".join(html_parts)


class Toplevel(Tk):
    def __init__(self, master=None, **cnf):
        super().__init__()
        self.master = master


class Frame(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="frame", **cnf)

    def render_element_html(self, live_mode: bool) -> str:
        bg = self.options.get("bg", self.options.get("background", "transparent"))
        bd = self.options.get("bd", self.options.get("borderwidth", 0))
        relief = self.options.get("relief", "flat")
        w = self.options.get("width")
        h = self.options.get("height")

        w_css = f"width:{w}px;" if w else ""
        h_css = f"height:{h}px;" if h else ""
        border_css = f"border: {bd}px solid #ccc;" if bd else ""

        inner = self.master.render_children_html(self.children, live_mode) if hasattr(self.master, "render_children_html") else ""

        return f'<div id="{self.id}" class="tk-frame" style="background:{bg}; {border_css} {w_css} {h_css}">{inner}</div>'


class Label(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="label", **cnf)

    def render_element_html(self, live_mode: bool) -> str:
        text = self.options.get("text", "")
        if "textvariable" in self.options and isinstance(self.options["textvariable"], Variable):
            text = self.options["textvariable"].get()
        bg = self.options.get("bg", self.options.get("background", "transparent"))
        fg = self.options.get("fg", self.options.get("foreground", "inherit"))
        font_opt = self.options.get("font")
        font_css = _format_font_css(font_opt)

        return f'<span id="{self.id}" class="tk-label" style="background:{bg}; color:{fg}; {font_css}">{html_lib.escape(str(text))}</span>'


class Button(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="button", **cnf)

    def render_element_html(self, live_mode: bool) -> str:
        text = self.options.get("text", "Button")
        bg = self.options.get("bg", self.options.get("background", ""))
        fg = self.options.get("fg", self.options.get("foreground", ""))
        font_opt = self.options.get("font")
        state = self.options.get("state", "normal")

        bg_css = f"background:{bg};" if bg else ""
        fg_css = f"color:{fg};" if fg else ""
        font_css = _format_font_css(font_opt)
        disabled = "disabled" if state == "disabled" else ""

        onclick = f"pocketSendEvent('{self.id}', 'click')" if live_mode else ""

        return f'<button id="{self.id}" class="tk-button" {disabled} onclick="{onclick}" style="{bg_css} {fg_css} {font_css}">{html_lib.escape(str(text))}</button>'


class Entry(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="entry", **cnf)
        self._content = str(cnf.get("text", ""))
        if "textvariable" in self.options and isinstance(self.options["textvariable"], Variable):
            self._content = str(self.options["textvariable"].get())

    def get(self):
        if "textvariable" in self.options and isinstance(self.options["textvariable"], Variable):
            return str(self.options["textvariable"].get())
        return self._content

    def insert(self, index, text):
        if index == END or index == "end":
            self._content += str(text)
        elif index == 0 or index == "0":
            self._content = str(text) + self._content
        else:
            self._content += str(text)
        if "textvariable" in self.options and isinstance(self.options["textvariable"], Variable):
            self.options["textvariable"].set(self._content)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "options": {"text": self._content}})

    def delete(self, first, last=None):
        if first == 0 and (last == END or last is None or last == "end"):
            self._content = ""
        else:
            self._content = ""
        if "textvariable" in self.options and isinstance(self.options["textvariable"], Variable):
            self.options["textvariable"].set(self._content)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "options": {"text": self._content}})

    def render_element_html(self, live_mode: bool) -> str:
        val = self.get()
        show = self.options.get("show")
        input_type = "password" if show else "text"
        w = self.options.get("width")
        w_css = f"width:{w}ch;" if w else ""

        oninput = f"pocketSendEvent('{self.id}', 'input', this.value)" if live_mode else ""

        return f'<input id="{self.id}" data-tk-id="{self.id}" type="{input_type}" class="tk-entry" value="{html_lib.escape(val)}" oninput="{oninput}" style="{w_css}">'


class Text(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="text", **cnf)
        self._content = ""

    def insert(self, index, text):
        self._content += str(text)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "options": {"text": self._content}})

    def get(self, first='1.0', last='end'):
        return self._content

    def delete(self, first, last=None):
        self._content = ""
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "options": {"text": ""}})

    def render_element_html(self, live_mode: bool) -> str:
        w = self.options.get("width", 40)
        h = self.options.get("height", 6)
        oninput = f"pocketSendEvent('{self.id}', 'input', this.value)" if live_mode else ""
        return f'<textarea id="{self.id}" data-tk-id="{self.id}" class="tk-text" rows="{h}" cols="{w}" oninput="{oninput}">{html_lib.escape(self._content)}</textarea>'


class Canvas(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="canvas", **cnf)
        self.width = cnf.get("width", 300)
        self.height = cnf.get("height", 200)
        self.bg = cnf.get("bg", cnf.get("background", "#ffffff"))
        self.items: List[Dict[str, Any]] = []
        self._item_counter = 0

    def _next_id(self):
        self._item_counter += 1
        return self._item_counter

    def create_line(self, *coords, **kwargs):
        item_id = self._next_id()
        self.items.append({
            "id": item_id,
            "type": "line",
            "coords": list(coords),
            "fill": kwargs.get("fill", "#000000"),
            "width": kwargs.get("width", 1)
        })
        return item_id

    def create_rectangle(self, x1, y1, x2, y2, **kwargs):
        item_id = self._next_id()
        self.items.append({
            "id": item_id,
            "type": "rectangle",
            "x1": x1, "y1": y1, "x2": x2, "y2": y2,
            "fill": kwargs.get("fill", ""),
            "outline": kwargs.get("outline", "#000000"),
            "width": kwargs.get("width", 1)
        })
        return item_id

    def create_oval(self, x1, y1, x2, y2, **kwargs):
        item_id = self._next_id()
        self.items.append({
            "id": item_id,
            "type": "oval",
            "x1": x1, "y1": y1, "x2": x2, "y2": y2,
            "fill": kwargs.get("fill", ""),
            "outline": kwargs.get("outline", "#000000"),
            "width": kwargs.get("width", 1)
        })
        return item_id

    def create_polygon(self, *coords, **kwargs):
        item_id = self._next_id()
        self.items.append({
            "id": item_id,
            "type": "polygon",
            "coords": list(coords),
            "fill": kwargs.get("fill", ""),
            "outline": kwargs.get("outline", "#000000"),
            "width": kwargs.get("width", 1)
        })
        return item_id

    def create_arc(self, x1, y1, x2, y2, **kwargs):
        item_id = self._next_id()
        self.items.append({
            "id": item_id,
            "type": "arc",
            "x1": x1, "y1": y1, "x2": x2, "y2": y2,
            "start": kwargs.get("start", 0),
            "extent": kwargs.get("extent", 90),
            "fill": kwargs.get("fill", ""),
            "outline": kwargs.get("outline", "#000000"),
            "width": kwargs.get("width", 1)
        })
        return item_id

    def create_text(self, x, y, **kwargs):
        item_id = self._next_id()
        self.items.append({
            "id": item_id,
            "type": "text",
            "x": x, "y": y,
            "text": kwargs.get("text", ""),
            "fill": kwargs.get("fill", "#000000"),
            "font": kwargs.get("font")
        })
        return item_id

    def coords(self, item_id, *new_coords):
        for item in self.items:
            if item["id"] == item_id:
                if item["type"] in ("line", "polygon"):
                    item["coords"] = list(new_coords)
                else:
                    if len(new_coords) >= 4:
                        item["x1"], item["y1"], item["x2"], item["y2"] = new_coords[:4]
                    elif len(new_coords) >= 2:
                        item["x"], item["y"] = new_coords[:2]

    def itemconfig(self, item_id, **kwargs):
        for item in self.items:
            if item["id"] == item_id:
                item.update(kwargs)

    def delete(self, item_id_or_all):
        if item_id_or_all == ALL or item_id_or_all == "all":
            self.items.clear()
        else:
            self.items = [i for i in self.items if i["id"] != item_id_or_all]

    def render_element_html(self, live_mode: bool) -> str:
        items_json = json.dumps(self.items)
        onclick = f"onclick=\"pocketSendEvent('{self.id}', 'click', {{x: event.offsetX, y: event.offsetY}})\"" if live_mode else ""

        script = f"""
<script>
window['drawCanvas_{self.id}'] = function(cv) {{
    const ctx = cv.getContext('2d');
    const items = {items_json};
    ctx.clearRect(0, 0, cv.width, cv.height);

    for (const item of items) {{
        ctx.beginPath();
        if (item.type === 'line') {{
            const pts = item.coords;
            if (pts.length >= 4) {{
                ctx.moveTo(pts[0], pts[1]);
                for (let i = 2; i < pts.length; i += 2) {{
                    ctx.lineTo(pts[i], pts[i+1]);
                }}
                ctx.strokeStyle = item.fill || '#000';
                ctx.lineWidth = item.width || 1;
                ctx.stroke();
            }}
        }} else if (item.type === 'rectangle') {{
            const x = Math.min(item.x1, item.x2);
            const y = Math.min(item.y1, item.y2);
            const w = Math.abs(item.x2 - item.x1);
            const h = Math.abs(item.y2 - item.y1);
            if (item.fill) {{
                ctx.fillStyle = item.fill;
                ctx.fillRect(x, y, w, h);
            }}
            if (item.outline) {{
                ctx.strokeStyle = item.outline;
                ctx.lineWidth = item.width || 1;
                ctx.strokeRect(x, y, w, h);
            }}
        }} else if (item.type === 'oval') {{
            const cx = (item.x1 + item.x2) / 2;
            const cy = (item.y1 + item.y2) / 2;
            const rx = Math.abs(item.x2 - item.x1) / 2;
            const ry = Math.abs(item.y2 - item.y1) / 2;
            ctx.ellipse(cx, cy, rx, ry, 0, 0, 2 * Math.PI);
            if (item.fill) {{
                ctx.fillStyle = item.fill;
                ctx.fill();
            }}
            if (item.outline) {{
                ctx.strokeStyle = item.outline;
                ctx.lineWidth = item.width || 1;
                ctx.stroke();
            }}
        }} else if (item.type === 'polygon') {{
            const pts = item.coords;
            if (pts.length >= 2) {{
                ctx.moveTo(pts[0], pts[1]);
                for (let i = 2; i < pts.length; i += 2) {{
                    ctx.lineTo(pts[i], pts[i+1]);
                }}
                ctx.closePath();
                if (item.fill) {{
                    ctx.fillStyle = item.fill;
                    ctx.fill();
                }}
                if (item.outline) {{
                    ctx.strokeStyle = item.outline;
                    ctx.lineWidth = item.width || 1;
                    ctx.stroke();
                }}
            }}
        }} else if (item.type === 'text') {{
            ctx.font = '14px sans-serif';
            ctx.fillStyle = item.fill || '#000';
            ctx.fillText(item.text, item.x, item.y);
        }}
    }}
}};
</script>
"""
        return f'<canvas id="{self.id}" data-canvas-id="{self.id}" class="tk-canvas" width="{self.width}" height="{self.height}" style="background:{self.bg};" {onclick}></canvas>{script}'


class Checkbutton(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="checkbutton", **cnf)
        self.onvalue = cnf.get("onvalue", 1)
        self.offvalue = cnf.get("offvalue", 0)

    def render_element_html(self, live_mode: bool) -> str:
        text = self.options.get("text", "")
        checked = ""
        if "variable" in self.options and isinstance(self.options["variable"], Variable):
            if bool(self.options["variable"].get()):
                checked = "checked"

        onchange = f"pocketSendEvent('{self.id}', 'change', this.checked ? {json.dumps(self.onvalue)} : {json.dumps(self.offvalue)})" if live_mode else ""

        return f'<label class="tk-check"><input id="{self.id}" data-tk-id="{self.id}" type="checkbox" {checked} onchange="{onchange}"><span>{html_lib.escape(text)}</span></label>'


class Radiobutton(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="radiobutton", **cnf)
        self.value = cnf.get("value", "")

    def render_element_html(self, live_mode: bool) -> str:
        text = self.options.get("text", "")
        group_name = "radio_group"
        checked = ""
        if "variable" in self.options and isinstance(self.options["variable"], Variable):
            group_name = self.options["variable"]._name
            if self.options["variable"].get() == self.value:
                checked = "checked"

        onchange = f"pocketSendEvent('{self.id}', 'change', '{self.value}')" if live_mode else ""

        return f'<label class="tk-radio"><input id="{self.id}" data-tk-id="{self.id}" name="{group_name}" type="radio" value="{html_lib.escape(str(self.value))}" {checked} onchange="{onchange}"><span>{html_lib.escape(text)}</span></label>'


class Scale(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="scale", **cnf)
        self.from_ = cnf.get("from_", 0)
        self.to = cnf.get("to", 100)
        self.orient = cnf.get("orient", HORIZONTAL)
        self._val = self.from_

    def get(self):
        return self._val

    def set(self, val):
        self._val = float(val)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "value": self._val})

    def render_element_html(self, live_mode: bool) -> str:
        oninput = f"pocketSendEvent('{self.id}', 'input', this.value)" if live_mode else ""
        return f'<input id="{self.id}" data-tk-id="{self.id}" class="tk-scale" type="range" min="{self.from_}" max="{self.to}" value="{self._val}" oninput="{oninput}">'


class Listbox(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="listbox", **cnf)
        self.items: List[str] = []
        self._cur_sel: List[int] = []

    def insert(self, index, *elements):
        for el in elements:
            self.items.append(str(el))

    def delete(self, first, last=None):
        if first == 0 and (last == END or last is None):
            self.items.clear()
        else:
            self.items.clear()

    def curselection(self):
        return tuple(self._cur_sel)

    def get(self, first, last=None):
        if last is None:
            return self.items[first] if 0 <= first < len(self.items) else ""
        return self.items[first:last]

    def render_element_html(self, live_mode: bool) -> str:
        opts = "".join(f'<option value="{i}">{html_lib.escape(item)}</option>' for i, item in enumerate(self.items))
        onchange = f"pocketSendEvent('{self.id}', 'change', Array.from(this.selectedOptions).map(o=>o.value))" if live_mode else ""
        return f'<select id="{self.id}" data-tk-id="{self.id}" size="5" class="tk-entry" style="width:100%;" onchange="{onchange}">{opts}</select>'


class Scrollbar(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="scrollbar", **cnf)

    def set(self, first, last):
        pass


class Message(Label):
    pass


class LabelFrame(Frame):
    def __init__(self, master=None, **cnf):
        super().__init__(master, **cnf)
        self.title_text = cnf.get("text", "")


class Spinbox(Entry):
    pass


class OptionMenu(Widget):
    def __init__(self, master, variable, value, *values, **kwargs):
        super().__init__(master, widget_type="optionmenu", **kwargs)
        self.variable = variable
        self.values = [value] + list(values)

    def render_element_html(self, live_mode: bool) -> str:
        cur = self.variable.get() if self.variable else ""
        opts = []
        for v in self.values:
            sel = "selected" if str(v) == str(cur) else ""
            opts.append(f'<option value="{html_lib.escape(str(v))}" {sel}>{html_lib.escape(str(v))}</option>')
        onchange = f"pocketSendEvent('{self.id}', 'change', this.value)" if live_mode else ""
        return f'<select id="{self.id}" data-tk-id="{self.id}" class="tk-entry" onchange="{onchange}">{"".join(opts)}</select>'


class Menu(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="menu", **cnf)
        self.items = []

    def add_command(self, **cnf):
        self.items.append(cnf)

    def add_cascade(self, **cnf):
        self.items.append(cnf)

    def add_separator(self):
        self.items.append({"type": "separator"})


class Menubutton(Button):
    pass


def _format_font_css(font_opt) -> str:
    if not font_opt:
        return ""
    if isinstance(font_opt, (list, tuple)):
        family = font_opt[0] if len(font_opt) > 0 else "sans-serif"
        size = font_opt[1] if len(font_opt) > 1 else 13
        weight = "bold" if len(font_opt) > 2 and "bold" in str(font_opt[2]).lower() else "normal"
        return f"font-family: {family}; font-size: {size}px; font-weight: {weight};"
    elif isinstance(font_opt, str):
        return f"font-family: {font_opt};"
    return ""


# Export everything from constants
from .constants import *
from . import ttk
