import html as html_lib
from typing import List, Optional
from . import (
    Button as _Button,
    Label as _Label,
    Entry as _Entry,
    Frame as _Frame,
    Checkbutton as _Checkbutton,
    Radiobutton as _Radiobutton,
    Scale as _Scale,
    Scrollbar as _Scrollbar,
    LabelFrame as _LabelFrame,
    Widget,
    Variable
)
from pocketide_gui_bridge import get_current_bridge


class Button(_Button):
    pass


class Label(_Label):
    pass


class Entry(_Entry):
    pass


class Frame(_Frame):
    pass


class Checkbutton(_Checkbutton):
    pass


class Radiobutton(_Radiobutton):
    pass


class Scale(_Scale):
    pass


class Scrollbar(_Scrollbar):
    pass


class LabelFrame(_LabelFrame):
    pass


class Combobox(Widget):
    def __init__(self, master=None, values=None, textvariable=None, **cnf):
        super().__init__(master, widget_type="combobox", **cnf)
        self.values = list(values) if values else []
        self.textvariable = textvariable
        if textvariable and isinstance(textvariable, Variable):
            self.options["textvariable"] = textvariable

    def get(self):
        if self.textvariable:
            return self.textvariable.get()
        return self.values[0] if self.values else ""

    def set(self, val):
        if self.textvariable:
            self.textvariable.set(val)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "value": val})

    def current(self, index=None):
        if index is None:
            val = self.get()
            return self.values.index(val) if val in self.values else -1
        if 0 <= index < len(self.values):
            self.set(self.values[index])

    def render_element_html(self, live_mode: bool) -> str:
        cur = self.get()
        opts = []
        for v in self.values:
            sel = "selected" if str(v) == str(cur) else ""
            opts.append(f'<option value="{html_lib.escape(str(v))}" {sel}>{html_lib.escape(str(v))}</option>')
        onchange = f"pocketSendEvent('{self.id}', 'change', this.value)" if live_mode else ""
        return f'<select id="{self.id}" data-tk-id="{self.id}" class="tk-entry" onchange="{onchange}">{"".join(opts)}</select>'


class Progressbar(Widget):
    def __init__(self, master=None, orient="horizontal", length=100, mode="determinate", maximum=100, value=0, **cnf):
        super().__init__(master, widget_type="progressbar", **cnf)
        self.maximum = maximum
        self.value = value

    def step(self, amount=1.0):
        self.value = min(self.maximum, self.value + amount)
        bridge = get_current_bridge()
        bridge.add_update({"id": self.id, "value": self.value})

    def start(self, interval=None):
        pass

    def stop(self):
        pass

    def render_element_html(self, live_mode: bool) -> str:
        return f'<progress id="{self.id}" max="{self.maximum}" value="{self.value}" style="width:100%; height:16px; border-radius:4px;"></progress>'


class Notebook(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="notebook", **cnf)
        self.tabs = []

    def add(self, child, text="Tab"):
        self.tabs.append({"widget": child, "text": text})

    def render_element_html(self, live_mode: bool) -> str:
        # Simple tab container
        tab_buttons = []
        tab_panels = []
        for i, t in enumerate(self.tabs):
            active_btn = "background:#2563eb; color:#fff;" if i == 0 else "background:#e4e4e7; color:#333;"
            active_panel = "display:block;" if i == 0 else "display:none;"
            tab_buttons.append(f'<button class="tk-button" style="padding:4px 10px; font-size:12px; {active_btn}">{html_lib.escape(t["text"])}</button>')
            content = t["widget"].render_element_html(live_mode) if hasattr(t["widget"], "render_element_html") else ""
            tab_panels.append(f'<div style="{active_panel} padding:8px;">{content}</div>')

        return f'<div id="{self.id}" class="tk-notebook"><div style="display:flex; gap:4px; border-bottom:1px solid #ccc; padding-bottom:4px;">{"".join(tab_buttons)}</div><div>{"".join(tab_panels)}</div></div>'


class Separator(Widget):
    def __init__(self, master=None, orient="horizontal", **cnf):
        super().__init__(master, widget_type="separator", **cnf)
        self.orient = orient

    def render_element_html(self, live_mode: bool) -> str:
        if self.orient == "vertical":
            return f'<div id="{self.id}" style="width:1px; background:#cbd5e1; height:100%;"></div>'
        return f'<hr id="{self.id}" style="border:none; border-top:1px solid #cbd5e1; margin:8px 0;">'


class Treeview(Widget):
    def __init__(self, master=None, **cnf):
        super().__init__(master, widget_type="treeview", **cnf)
        self.rows = []

    def insert(self, parent, index, iid=None, **kwargs):
        self.rows.append(kwargs.get("values", []))

    def render_element_html(self, live_mode: bool) -> str:
        return f'<div id="{self.id}" style="border:1px solid #cbd5e1; padding:8px; border-radius:4px; font-size:12px;">Treeview ({len(self.rows)} items)</div>'


class Style:
    def __init__(self):
        pass

    def theme_use(self, theme_name=None):
        return "default"

    def configure(self, style, **kwargs):
        pass
