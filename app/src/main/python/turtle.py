import math
from typing import List, Dict, Any, Optional
from pocketide_gui_bridge import get_current_bridge


class Screen:
    _instance = None

    def __init__(self):
        self.width = 600
        self.height = 600
        self.bg_color = "#ffffff"
        self.title_text = "Turtle Graphics"
        self.turtles = []

    def bgcolor(self, color=None):
        if color is not None:
            self.bg_color = str(color)
        return self.bg_color

    def title(self, text=None):
        if text is not None:
            self.title_text = str(text)
        return self.title_text

    def setup(self, width=600, height=600, startx=None, starty=None):
        self.width = int(width)
        self.height = int(height)

    def screensize(self, canvwidth=None, canvheight=None, bg=None):
        if canvwidth: self.width = int(canvwidth)
        if canvheight: self.height = int(canvheight)
        if bg: self.bg_color = str(bg)

    def reset(self):
        for t in self.turtles:
            t.reset()

    def clear(self):
        for t in self.turtles:
            t.clear()

    def mainloop(self):
        done()

    def exitonclick(self):
        done()

    def bye(self):
        pass

    def listen(self):
        pass

    def onkey(self, fun, key):
        pass

    def onclick(self, fun):
        pass


def _get_screen():
    if Screen._instance is None:
        Screen._instance = Screen()
    return Screen._instance


class Turtle:
    def __init__(self, shape="classic"):
        self.screen = _get_screen()
        self.screen.turtles.append(self)
        self.x = 0.0
        self.y = 0.0
        self.angle = 0.0  # 0 is East, 90 is North
        self._pen_down = True
        self._pen_color = "#000000"
        self._fill_color = "#000000"
        self._pen_size = 2
        self._speed = 3
        self._is_visible = True
        self._filling = False
        self._current_poly = []
        self.commands: List[Dict[str, Any]] = []

    def forward(self, distance):
        rad = math.radians(self.angle)
        new_x = self.x + distance * math.cos(rad)
        new_y = self.y + distance * math.sin(rad)
        self.goto(new_x, new_y)

    fd = forward

    def backward(self, distance):
        self.forward(-distance)

    bk = backward
    back = backward

    def right(self, angle):
        self.angle = (self.angle - angle) % 360

    rt = right

    def left(self, angle):
        self.angle = (self.angle + angle) % 360

    lt = left

    def goto(self, x, y=None):
        if y is None:
            new_x, new_y = float(x[0]), float(x[1])
        else:
            new_x, new_y = float(x), float(y)

        if self._pen_down:
            self.commands.append({
                "op": "line",
                "x1": round(self.x, 2),
                "y1": round(self.y, 2),
                "x2": round(new_x, 2),
                "y2": round(new_y, 2),
                "color": self._pen_color,
                "width": self._pen_size
            })

        self.x = new_x
        self.y = new_y

        if self._filling:
            self._current_poly.append((round(self.x, 2), round(self.y, 2)))

    setpos = goto
    setposition = goto

    def setx(self, x):
        self.goto(x, self.y)

    def sety(self, y):
        self.goto(self.x, y)

    def setheading(self, to_angle):
        self.angle = float(to_angle) % 360

    seth = setheading

    def home(self):
        self.goto(0, 0)
        self.setheading(0)

    def circle(self, radius, extent=None, steps=None):
        if extent is None:
            extent = 360
        if steps is None:
            steps = max(12, int(abs(radius) * 3.14159 / 8))
            steps = min(steps, 60)

        step_extent = extent / float(steps)
        step_len = 2.0 * radius * math.sin(math.radians(step_extent / 2.0))
        if radius < 0:
            step_len = -step_len

        self.left(step_extent / 2.0)
        for _ in range(steps):
            self.forward(step_len)
            self.left(step_extent)
        self.right(step_extent / 2.0)

    def dot(self, size=None, *color):
        c = self._pen_color
        if color:
            c = str(color[0])
        s = size if size is not None else max(self._pen_size + 4, 2 * self._pen_size)
        self.commands.append({
            "op": "dot",
            "x": round(self.x, 2),
            "y": round(self.y, 2),
            "size": s,
            "color": c
        })

    def pendown(self):
        self._pen_down = True

    pd = pendown
    down = pendown

    def penup(self):
        self._pen_down = False

    pu = penup
    up = penup

    def pensize(self, width=None):
        if width is not None:
            self._pen_size = max(1, int(width))
        return self._pen_size

    width = pensize

    def isdown(self):
        return self._pen_down

    def color(self, *args):
        if len(args) == 1:
            self._pen_color = str(args[0])
            self._fill_color = str(args[0])
        elif len(args) == 2:
            self._pen_color = str(args[0])
            self._fill_color = str(args[1])
        return self._pen_color, self._fill_color

    def pencolor(self, color=None):
        if color is not None:
            self._pen_color = str(color)
        return self._pen_color

    def fillcolor(self, color=None):
        if color is not None:
            self._fill_color = str(color)
        return self._fill_color

    def begin_fill(self):
        self._filling = True
        self._current_poly = [(round(self.x, 2), round(self.y, 2))]

    def end_fill(self):
        if self._filling and len(self._current_poly) > 2:
            self.commands.append({
                "op": "polygon",
                "points": list(self._current_poly),
                "fill": self._fill_color,
                "outline": self._pen_color,
                "width": self._pen_size
            })
        self._filling = False
        self._current_poly = []

    def filling(self):
        return self._filling

    def write(self, arg, move=False, align="left", font=("Arial", 12, "normal")):
        f_size = 12
        f_face = "sans-serif"
        if isinstance(font, (list, tuple)):
            if len(font) > 0: f_face = font[0]
            if len(font) > 1: f_size = font[1]

        self.commands.append({
            "op": "text",
            "x": round(self.x, 2),
            "y": round(self.y, 2),
            "text": str(arg),
            "color": self._pen_color,
            "fontSize": f_size,
            "fontFace": f_face
        })

    def showturtle(self):
        self._is_visible = True

    st = showturtle

    def hideturtle(self):
        self._is_visible = False

    ht = hideturtle

    def isvisible(self):
        return self._is_visible

    def speed(self, s=None):
        if s is not None:
            self._speed = s
        return self._speed

    def shape(self, name=None):
        pass

    def shapesize(self, stretch_wid=None, stretch_len=None, outline=None):
        pass

    def xcor(self):
        return self.x

    def ycor(self):
        return self.y

    def pos(self):
        return self.x, self.y

    position = pos

    def heading(self):
        return self.angle

    def reset(self):
        self.x = 0.0
        self.y = 0.0
        self.angle = 0.0
        self._pen_down = True
        self.commands.clear()

    def clear(self):
        self.commands.clear()

    def stamp(self):
        return 0

    def clearstamp(self, stampid):
        pass

    def clearstamps(self, n=None):
        pass

    def undo(self):
        if self.commands:
            self.commands.pop()


# Global default turtle
_default_turtle: Optional[Turtle] = None


def _get_turtle() -> Turtle:
    global _default_turtle
    if _default_turtle is None:
        _default_turtle = Turtle()
    return _default_turtle


# Delegate module-level turtle functions
def forward(distance): _get_turtle().forward(distance)
def backward(distance): _get_turtle().backward(distance)
def right(angle): _get_turtle().right(angle)
def left(angle): _get_turtle().left(angle)
def goto(x, y=None): _get_turtle().goto(x, y)
def setpos(x, y=None): _get_turtle().setpos(x, y)
def setposition(x, y=None): _get_turtle().setposition(x, y)
def setx(x): _get_turtle().setx(x)
def sety(y): _get_turtle().sety(y)
def setheading(to_angle): _get_turtle().setheading(to_angle)
def home(): _get_turtle().home()
def circle(radius, extent=None, steps=None): _get_turtle().circle(radius, extent, steps)
def dot(size=None, *color): _get_turtle().dot(size, *color)
def pendown(): _get_turtle().pendown()
def penup(): _get_turtle().penup()
def pensize(width=None): return _get_turtle().pensize(width)
def width(width=None): return _get_turtle().width(width)
def color(*args): return _get_turtle().color(*args)
def pencolor(color=None): return _get_turtle().pencolor(color)
def fillcolor(color=None): return _get_turtle().fillcolor(color)
def begin_fill(): _get_turtle().begin_fill()
def end_fill(): _get_turtle().end_fill()
def write(arg, move=False, align="left", font=("Arial", 12, "normal")): _get_turtle().write(arg, move, align, font)
def showturtle(): _get_turtle().showturtle()
def hideturtle(): _get_turtle().hideturtle()
def speed(s=None): return _get_turtle().speed(s)
def clear(): _get_turtle().clear()
def reset(): _get_turtle().reset()
def xcor(): return _get_turtle().xcor()
def ycor(): return _get_turtle().ycor()
def pos(): return _get_turtle().pos()
def heading(): return _get_turtle().heading()

fd = forward
bk = backward
back = backward
rt = right
lt = left
seth = setheading
pd = pendown
down = pendown
pu = penup
up = penup
st = showturtle
ht = hideturtle

def bgcolor(c=None): return _get_screen().bgcolor(c)
def title(t=None): return _get_screen().title(t)
def setup(w=600, h=600): _get_screen().setup(w, h)
def screensize(w=None, h=None, bg=None): _get_screen().screensize(w, h, bg)


def done():
    screen = _get_screen()
    all_cmds = []
    for t in screen.turtles:
        all_cmds.extend(t.commands)

    turtle_state = {
        "width": screen.width,
        "height": screen.height,
        "bgcolor": screen.bg_color,
        "commands": all_cmds
    }

    bridge = get_current_bridge()
    bridge.register_turtle(turtle_state)
    html = bridge.generate_turtle_html()
    from pocketide_gui_bridge import notify_gui_ready
    notify_gui_ready(html, screen.title_text)
    import sys
    sys.stdout.write(f"\n[Turtle Graphics] Generated {len(all_cmds)} drawing steps. Opening canvas...\n")


def reset_all():
    global _default_turtle
    _default_turtle = None
    Screen._instance = None


def mainloop():
    done()


def exitonclick():
    done()
