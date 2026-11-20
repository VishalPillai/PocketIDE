import math
import sys
from typing import List, Dict, Any, Optional, Tuple, Union

PALETTE = [
    "#2196F3", "#4CAF50", "#FF9800", "#E91E63", "#9C27B0",
    "#00BCD4", "#FF5722", "#3F51B5", "#8BC34A", "#FFC107"
]


class PlotElement:
    def __init__(self, kind: str, **kwargs):
        self.kind = kind
        self.kwargs = kwargs


class Axes:
    def __init__(self):
        self.elements: List[PlotElement] = []
        self._title = ""
        self._xlabel = ""
        self._ylabel = ""
        self._grid = False
        self._legend = False
        self._xlim: Optional[Tuple[float, float]] = None
        self._ylim: Optional[Tuple[float, float]] = None

    def plot(self, *args, **kwargs):
        x, y, fmt = _parse_plot_args(*args)
        color = kwargs.get("color") or kwargs.get("c") or _extract_fmt_color(fmt)
        marker = kwargs.get("marker") or _extract_fmt_marker(fmt)
        label = kwargs.get("label", "")
        lw = kwargs.get("linewidth") or kwargs.get("lw") or 2
        linestyle = kwargs.get("linestyle") or kwargs.get("ls") or "-"

        elem = PlotElement(
            "line",
            x=x, y=y,
            color=color,
            marker=marker,
            label=label,
            linewidth=lw,
            linestyle=linestyle
        )
        self.elements.append(elem)
        return [elem]

    def scatter(self, x, y, s=None, c=None, marker=None, label="", **kwargs):
        x_list = [float(v) for v in x]
        y_list = [float(v) for v in y]
        color = c or kwargs.get("color") or PALETTE[len(self.elements) % len(PALETTE)]
        elem = PlotElement(
            "scatter",
            x=x_list, y=y_list,
            size=s or 40,
            color=color,
            marker=marker or "o",
            label=label
        )
        self.elements.append(elem)
        return [elem]

    def bar(self, x, height, width=0.8, bottom=0, color=None, label="", **kwargs):
        x_list = list(x)
        h_list = [float(v) for v in height]
        c = color or kwargs.get("color") or kwargs.get("c") or PALETTE[len(self.elements) % len(PALETTE)]
        elem = PlotElement(
            "bar",
            x=x_list,
            height=h_list,
            width=width,
            bottom=bottom,
            color=c,
            label=label
        )
        self.elements.append(elem)
        return [elem]

    def barh(self, y, width, height=0.8, left=0, color=None, label="", **kwargs):
        y_list = list(y)
        w_list = [float(v) for v in width]
        c = color or kwargs.get("color") or kwargs.get("c") or PALETTE[len(self.elements) % len(PALETTE)]
        elem = PlotElement(
            "barh",
            y=y_list,
            width=w_list,
            height=height,
            left=left,
            color=c,
            label=label
        )
        self.elements.append(elem)
        return [elem]

    def pie(self, x, labels=None, autopct=None, colors=None, startangle=0, **kwargs):
        vals = [float(v) for v in x]
        c_list = colors or PALETTE
        elem = PlotElement(
            "pie",
            values=vals,
            labels=labels or [],
            autopct=autopct,
            colors=c_list,
            startangle=startangle
        )
        self.elements.append(elem)
        return [elem]

    def hist(self, x, bins=10, color=None, label="", **kwargs):
        vals = sorted([float(v) for v in x])
        if not vals:
            return ([], [], [])
        min_v = vals[0]
        max_v = vals[-1]
        if min_v == max_v:
            max_v += 1.0
        n_bins = int(bins) if isinstance(bins, (int, float)) else 10
        bin_width = (max_v - min_v) / n_bins
        bin_edges = [min_v + i * bin_width for i in range(n_bins + 1)]
        counts = [0] * n_bins
        for v in vals:
            idx = min(int((v - min_v) / bin_width), n_bins - 1)
            counts[idx] += 1
        bin_centers = [(bin_edges[i] + bin_edges[i+1]) / 2 for i in range(n_bins)]
        c = color or kwargs.get("color") or PALETTE[len(self.elements) % len(PALETTE)]
        elem = PlotElement(
            "bar",
            x=bin_centers,
            height=counts,
            width=bin_width * 0.9,
            bottom=0,
            color=c,
            label=label
        )
        self.elements.append(elem)
        return (counts, bin_edges, [elem])

    def set_title(self, title): self._title = str(title)
    def set_xlabel(self, xl): self._xlabel = str(xl)
    def set_ylabel(self, yl): self._ylabel = str(yl)
    def grid(self, visible=True): self._grid = bool(visible)
    def legend(self): self._legend = True
    def set_xlim(self, left=None, right=None): self._xlim = (float(left), float(right))
    def set_ylim(self, bottom=None, top=None): self._ylim = (float(bottom), float(top))


class Figure:
    def __init__(self, figsize=(7, 4.5)):
        self.figsize = figsize
        self.axes_list: List[Axes] = []
        self._current_ax: Optional[Axes] = None

    def add_subplot(self, *args, **kwargs):
        ax = Axes()
        self.axes_list.append(ax)
        self._current_ax = ax
        return ax

    def gca(self) -> Axes:
        if self._current_ax is None:
            self._current_ax = self.add_subplot(1, 1, 1)
        return self._current_ax

    def render_svg(self) -> str:
        # Default single plot render
        ax = self.gca()
        return _render_axes_to_svg(ax, 680, 420)


# Active state
_current_figure: Optional[Figure] = None
_figures: List[Figure] = []


def gcf() -> Figure:
    global _current_figure
    if _current_figure is None:
        _current_figure = Figure()
        _figures.append(_current_figure)
    return _current_figure


def gca() -> Axes:
    return gcf().gca()


def figure(num=None, figsize=(7, 4.5), **kwargs) -> Figure:
    global _current_figure
    fig = Figure(figsize=figsize)
    _figures.append(fig)
    _current_figure = fig
    return fig


def subplots(nrows=1, ncols=1, figsize=(7, 4.5), **kwargs):
    fig = figure(figsize=figsize)
    axes = []
    for _ in range(nrows * ncols):
        axes.append(fig.add_subplot())
    if nrows == 1 and ncols == 1:
        return fig, axes[0]
    return fig, axes


def subplot(*args, **kwargs) -> Axes:
    return gcf().add_subplot(*args, **kwargs)


def plot(*args, **kwargs): return gca().plot(*args, **kwargs)
def scatter(x, y, *args, **kwargs): return gca().scatter(x, y, *args, **kwargs)
def bar(x, height, *args, **kwargs): return gca().bar(x, height, *args, **kwargs)
def barh(y, width, *args, **kwargs): return gca().barh(y, width, *args, **kwargs)
def pie(x, *args, **kwargs): return gca().pie(x, *args, **kwargs)
def hist(x, *args, **kwargs): return gca().hist(x, *args, **kwargs)
def title(label, **kwargs): gca().set_title(label)
def xlabel(label, **kwargs): gca().set_xlabel(label)
def ylabel(label, **kwargs): gca().set_ylabel(label)
def grid(visible=True, **kwargs): gca().grid(visible)
def legend(*args, **kwargs): gca().legend()
def xlim(*args, **kwargs):
    if len(args) == 2: gca().set_xlim(args[0], args[1])
    elif "left" in kwargs and "right" in kwargs: gca().set_xlim(kwargs["left"], kwargs["right"])
def ylim(*args, **kwargs):
    if len(args) == 2: gca().set_ylim(args[0], args[1])
    elif "bottom" in kwargs and "top" in kwargs: gca().set_ylim(kwargs["bottom"], kwargs["top"])


def clf():
    fig = gcf()
    fig.axes_list.clear()
    fig._current_ax = None


def cla():
    gca().elements.clear()


def close(*args):
    global _current_figure, _figures
    _current_figure = None
    _figures.clear()


def show(*args, **kwargs):
    fig = gcf()
    ax = fig.gca()
    if not ax.elements:
        return

    svg_content = fig.render_svg()
    title_text = ax._title or "Matplotlib Chart"

    html = f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>{title_text}</title>
<style>
* {{ box-sizing: border-box; margin: 0; padding: 0; }}
body {{
    background: #181818;
    color: #e0e0e0;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    display: flex;
    flex-direction: column;
    min-height: 100vh;
    padding: 12px;
    align-items: center;
    justify-content: center;
}}
.chart-card {{
    background: #252526;
    border-radius: 12px;
    padding: 16px;
    width: 100%;
    max-width: 720px;
    box-shadow: 0 8px 24px rgba(0,0,0,0.5);
    border: 1px solid #333333;
}}
.chart-header {{
    display: flex;
    justify-content: space-between;
    align-items: center;
    border-bottom: 1px solid #3c3c3c;
    padding-bottom: 10px;
    margin-bottom: 12px;
}}
.chart-title {{
    font-size: 16px;
    font-weight: bold;
    color: #4CAF50;
}}
.btn {{
    background: #333333;
    color: #ffffff;
    border: 1px solid #444;
    padding: 6px 12px;
    border-radius: 6px;
    font-size: 12px;
    cursor: pointer;
}}
.btn:hover {{ background: #444444; }}
.svg-container {{
    width: 100%;
    overflow: auto;
    display: flex;
    justify-content: center;
}}
svg {{
    max-width: 100%;
    height: auto;
}}
</style>
</head>
<body>
<div class="chart-card">
    <div class="chart-header">
        <span class="chart-title">📊 {title_text}</span>
        <button class="btn" onclick="saveSvg()">💾 Save Chart</button>
    </div>
    <div class="svg-container">
        {svg_content}
    </div>
</div>
<script>
function saveSvg() {{
    const svgEl = document.querySelector('svg');
    const svgData = new XMLSerializer().serializeToString(svgEl);
    const blob = new Blob([svgData], {{type: 'image/svg+xml;charset=utf-8'}});
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'chart.svg';
    a.click();
}}
</script>
</body>
</html>
"""
    from pocketide_gui_bridge import get_current_bridge, notify_gui_ready
    bridge = get_current_bridge()
    bridge.register_matplotlib(html)
    notify_gui_ready(html, title_text)
    sys.stdout.write(f"\n[Matplotlib] Rendered plot '{title_text}'. Opening chart preview...\n")


def savefig(fname, *args, **kwargs):
    fig = gcf()
    svg = fig.render_svg()
    try:
        with open(fname, "w", encoding="utf-8") as f:
            f.write(svg)
    except Exception as e:
        sys.stderr.write(f"savefig error: {e}\n")


def _parse_plot_args(*args):
    if len(args) == 1:
        y = [float(v) for v in args[0]]
        x = list(range(len(y)))
        return x, y, ""
    elif len(args) == 2:
        if isinstance(args[1], str):
            y = [float(v) for v in args[0]]
            x = list(range(len(y)))
            return x, y, args[1]
        else:
            x = [float(v) for v in args[0]]
            y = [float(v) for v in args[1]]
            return x, y, ""
    elif len(args) >= 3:
        x = [float(v) for v in args[0]]
        y = [float(v) for v in args[1]]
        fmt = str(args[2])
        return x, y, fmt
    return [], [], ""


def _extract_fmt_color(fmt: str) -> Optional[str]:
    color_map = {
        'b': '#2196F3', 'g': '#4CAF50', 'r': '#F44336', 'c': '#00BCD4',
        'm': '#E91E63', 'y': '#FFEB3B', 'k': '#FFFFFF', 'w': '#FFFFFF'
    }
    for char in fmt:
        if char in color_map:
            return color_map[char]
    return None


def _extract_fmt_marker(fmt: str) -> Optional[str]:
    markers = ['o', 's', '^', 'v', '*', '+', 'x', 'd']
    for char in fmt:
        if char in markers:
            return char
    return None


def _render_axes_to_svg(ax: Axes, width: int = 680, height: int = 420) -> str:
    # Check for pie chart first
    for elem in ax.elements:
        if elem.kind == "pie":
            return _render_pie_svg(elem, width, height)

    pad_left = 65
    pad_right = 35
    pad_top = 45
    pad_bottom = 50

    plot_w = width - pad_left - pad_right
    plot_h = height - pad_top - pad_bottom

    # Find data ranges
    all_x: List[float] = []
    all_y: List[float] = []
    is_categorical_x = False
    categories_x: List[str] = []

    for elem in ax.elements:
        if elem.kind in ("line", "scatter", "bar"):
            x_vals = elem.kwargs.get("x", [])
            for val in x_vals:
                if isinstance(val, (int, float)):
                    all_x.append(float(val))
                else:
                    is_categorical_x = True
                    s = str(val)
                    if s not in categories_x:
                        categories_x.append(s)
            y_vals = elem.kwargs.get("y", elem.kwargs.get("height", []))
            for val in y_vals:
                if isinstance(val, (int, float)):
                    all_y.append(float(val))

    if not all_y:
        all_y = [0.0, 1.0]

    min_y = min(all_y)
    max_y = max(all_y)
    if min_y == max_y:
        min_y -= 1.0
        max_y += 1.0

    # Apply limits if configured
    if ax._ylim:
        min_y, max_y = ax._ylim

    y_margin = (max_y - min_y) * 0.08
    min_y -= y_margin
    max_y += y_margin

    if is_categorical_x:
        min_x = -0.5
        max_x = len(categories_x) - 0.5
    else:
        if not all_x:
            all_x = [0.0, 1.0]
        min_x = min(all_x)
        max_x = max(all_x)
        if min_x == max_x:
            min_x -= 1.0
            max_x += 1.0
        if ax._xlim:
            min_x, max_x = ax._xlim
        x_margin = (max_x - min_x) * 0.04
        min_x -= x_margin
        max_x += x_margin

    def to_screen_x(vx):
        if is_categorical_x:
            idx = categories_x.index(str(vx)) if str(vx) in categories_x else 0
            return pad_left + (idx + 0.5) * (plot_w / max(1, len(categories_x)))
        return pad_left + (vx - min_x) / (max_x - min_x) * plot_w

    def to_screen_y(vy):
        return pad_top + plot_h - (vy - min_y) / (max_y - min_y) * plot_h

    svg_parts = []
    svg_parts.append(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" style="background:#1e1e1e;border-radius:8px;">')

    # Grid lines
    if ax._grid:
        n_ticks_y = 6
        for i in range(n_ticks_y):
            vy = min_y + i * (max_y - min_y) / (n_ticks_y - 1)
            sy = to_screen_y(vy)
            svg_parts.append(f'<line x1="{pad_left}" y1="{sy:.1f}" x2="{width - pad_right}" y2="{sy:.1f}" stroke="#333333" stroke-width="1" stroke-dasharray="3,3"/>')

    # Axes lines
    zero_y = to_screen_y(0.0) if min_y <= 0 <= max_y else pad_top + plot_h
    svg_parts.append(f'<line x1="{pad_left}" y1="{pad_top}" x2="{pad_left}" y2="{pad_top + plot_h}" stroke="#777777" stroke-width="1.5"/>')
    svg_parts.append(f'<line x1="{pad_left}" y1="{pad_top + plot_h}" x2="{width - pad_right}" y2="{pad_top + plot_h}" stroke="#777777" stroke-width="1.5"/>')

    # Y Ticks and labels
    n_ticks_y = 6
    for i in range(n_ticks_y):
        vy = min_y + i * (max_y - min_y) / (n_ticks_y - 1)
        sy = to_screen_y(vy)
        svg_parts.append(f'<line x1="{pad_left - 5}" y1="{sy:.1f}" x2="{pad_left}" y2="{sy:.1f}" stroke="#777" stroke-width="1.5"/>')
        val_str = f"{vy:.1f}" if abs(vy) < 1000 else f"{vy:.0f}"
        svg_parts.append(f'<text x="{pad_left - 8}" y="{sy + 4:.1f}" fill="#aaaaaa" font-size="11" text-anchor="end" font-family="monospace">{val_str}</text>')

    # X Ticks and labels
    if is_categorical_x:
        for idx, cat in enumerate(categories_x):
            sx = to_screen_x(cat)
            svg_parts.append(f'<text x="{sx:.1f}" y="{pad_top + plot_h + 18}" fill="#aaaaaa" font-size="11" text-anchor="middle" font-family="sans-serif">{cat}</text>')
    else:
        n_ticks_x = 6
        for i in range(n_ticks_x):
            vx = min_x + i * (max_x - min_x) / (n_ticks_x - 1)
            sx = to_screen_x(vx)
            svg_parts.append(f'<line x1="{sx:.1f}" y1="{pad_top + plot_h}" x2="{sx:.1f}" y2="{pad_top + plot_h + 5}" stroke="#777" stroke-width="1.5"/>')
            val_str = f"{vx:.1f}" if abs(vx) < 1000 else f"{vx:.0f}"
            svg_parts.append(f'<text x="{sx:.1f}" y="{pad_top + plot_h + 18}" fill="#aaaaaa" font-size="11" text-anchor="middle" font-family="monospace">{val_str}</text>')

    # Render Elements
    color_idx = 0
    legend_items = []

    for elem in ax.elements:
        col = elem.kwargs.get("color") or PALETTE[color_idx % len(PALETTE)]
        label = elem.kwargs.get("label", "")
        if label:
            legend_items.append((label, col))

        if elem.kind == "line":
            x_pts = elem.kwargs.get("x", [])
            y_pts = elem.kwargs.get("y", [])
            marker = elem.kwargs.get("marker")
            lw = elem.kwargs.get("linewidth", 2)
            pts_svg = []
            for vx, vy in zip(x_pts, y_pts):
                sx = to_screen_x(vx)
                sy = to_screen_y(vy)
                pts_svg.append((sx, sy))

            if len(pts_svg) > 1:
                path_d = f"M {pts_svg[0][0]:.1f},{pts_svg[0][1]:.1f} " + " ".join(f"L {p[0]:.1f},{p[1]:.1f}" for p in pts_svg[1:])
                svg_parts.append(f'<path d="{path_d}" fill="none" stroke="{col}" stroke-width="{lw}" stroke-linecap="round" stroke-linejoin="round"/>')

            if marker:
                for sx, sy in pts_svg:
                    svg_parts.append(f'<circle cx="{sx:.1f}" cy="{sy:.1f}" r="4" fill="{col}" stroke="#1e1e1e" stroke-width="1.5"/>')

        elif elem.kind == "scatter":
            x_pts = elem.kwargs.get("x", [])
            y_pts = elem.kwargs.get("y", [])
            size = elem.kwargs.get("size", 40)
            radius = math.sqrt(size) / 2
            for vx, vy in zip(x_pts, y_pts):
                sx = to_screen_x(vx)
                sy = to_screen_y(vy)
                svg_parts.append(f'<circle cx="{sx:.1f}" cy="{sy:.1f}" r="{radius:.1f}" fill="{col}" opacity="0.85"/>')

        elif elem.kind == "bar":
            x_pts = elem.kwargs.get("x", [])
            h_pts = elem.kwargs.get("height", [])
            bw = (plot_w / max(1, len(x_pts))) * 0.6
            for vx, h in zip(x_pts, h_pts):
                sx = to_screen_x(vx)
                sy = to_screen_y(h)
                s_base = to_screen_y(0.0)
                y_top = min(sy, s_base)
                bar_h = abs(s_base - sy)
                svg_parts.append(f'<rect x="{sx - bw/2:.1f}" y="{y_top:.1f}" width="{bw:.1f}" height="{bar_h:.1f}" fill="{col}" rx="3"/>')

        color_idx += 1

    # Title
    if ax._title:
        svg_parts.append(f'<text x="{width / 2}" y="{pad_top - 15}" fill="#ffffff" font-size="15" font-weight="bold" text-anchor="middle" font-family="sans-serif">{ax._title}</text>')

    # Axis Labels
    if ax._xlabel:
        svg_parts.append(f'<text x="{pad_left + plot_w / 2}" y="{height - 12}" fill="#cccccc" font-size="12" text-anchor="middle" font-family="sans-serif">{ax._xlabel}</text>')
    if ax._ylabel:
        svg_parts.append(f'<text x="18" y="{pad_top + plot_h / 2}" fill="#cccccc" font-size="12" text-anchor="middle" transform="rotate(-90 18 {pad_top + plot_h / 2})" font-family="sans-serif">{ax._ylabel}</text>')

    # Legend
    if ax._legend and legend_items:
        lx = width - pad_right - 140
        ly = pad_top + 10
        svg_parts.append(f'<rect x="{lx}" y="{ly}" width="130" height="{len(legend_items) * 22 + 10}" fill="#2a2a2a" rx="5" stroke="#444" stroke-width="1"/>')
        for i, (l_name, l_col) in enumerate(legend_items):
            item_y = ly + 18 + i * 20
            svg_parts.append(f'<rect x="{lx + 8}" y="{item_y - 8}" width="12" height="12" fill="{l_col}" rx="2"/>')
            svg_parts.append(f'<text x="{lx + 26}" y="{item_y + 2}" fill="#e0e0e0" font-size="11" font-family="sans-serif">{l_name}</text>')

    svg_parts.append('</svg>')
    return "\n".join(svg_parts)


def _render_pie_svg(elem: PlotElement, width: int = 680, height: int = 420) -> str:
    vals = elem.kwargs.get("values", [])
    labels = elem.kwargs.get("labels", [])
    colors = elem.kwargs.get("colors", PALETTE)
    total = sum(vals) if vals else 1.0

    cx = width / 2
    cy = height / 2 + 10
    radius = min(width, height) * 0.36

    svg_parts = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" style="background:#1e1e1e;border-radius:8px;">']

    current_angle = 0.0
    for i, val in enumerate(vals):
        pct = val / total
        slice_angle = pct * 2 * math.pi
        x1 = cx + radius * math.cos(current_angle)
        y1 = cy + radius * math.sin(current_angle)
        x2 = cx + radius * math.cos(current_angle + slice_angle)
        y2 = cy + radius * math.sin(current_angle + slice_angle)

        large_arc = 1 if slice_angle > math.pi else 0
        col = colors[i % len(colors)]
        d = f"M {cx},{cy} L {x1:.1f},{y1:.1f} A {radius},{radius} 0 {large_arc},1 {x2:.1f},{y2:.1f} Z"
        svg_parts.append(f'<path d="{d}" fill="{col}" stroke="#1e1e1e" stroke-width="2"/>')

        # Label position
        mid_angle = current_angle + slice_angle / 2
        lx = cx + (radius * 0.7) * math.cos(mid_angle)
        ly = cy + (radius * 0.7) * math.sin(mid_angle)
        lbl_text = labels[i] if i < len(labels) else f"{pct*100:.0f}%"
        svg_parts.append(f'<text x="{lx:.1f}" y="{ly:.1f}" fill="#ffffff" font-size="11" font-weight="bold" text-anchor="middle" font-family="sans-serif">{lbl_text}</text>')

        current_angle += slice_angle

    svg_parts.append('</svg>')
    return "\n".join(svg_parts)
