import contextlib
import io
import runpy
import tempfile
import traceback
import sys
import os
import builtins
from pathlib import Path

from pocketide_gui_bridge import reset_bridge, get_current_bridge


def _patch_matplotlib_if_needed():
    if "matplotlib" in sys.modules:
        try:
            import matplotlib
            matplotlib.use("Agg")
            if "matplotlib.pyplot" in sys.modules:
                import matplotlib.pyplot as plt
                figs = [plt.figure(num) for num in plt.get_fignums()]
                if figs:
                    import base64
                    from pocketide_gui_bridge import get_current_bridge, notify_gui_ready
                    img_htmls = []
                    for fig in figs:
                        buf = io.BytesIO()
                        fig.savefig(buf, format='png', bbox_inches='tight', dpi=150)
                        buf.seek(0)
                        b64 = base64.b64encode(buf.read()).decode('utf-8')
                        img_htmls.append(f'<div style="text-align:center;margin:16px 0;"><img src="data:image/png;base64,{b64}" style="max-width:100%;border-radius:8px;box-shadow:0 4px 12px rgba(0,0,0,0.3);"></div>')

                    html = f"""<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Matplotlib Plot - PocketIDE</title>
<style>
body {{ background: #181818; color: #fff; font-family: -apple-system, sans-serif; padding: 16px; margin: 0; }}
.header {{ display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid #333; padding-bottom: 8px; margin-bottom: 16px; }}
h2 {{ font-size: 16px; color: #4CAF50; margin: 0; }}
</style>
</head>
<body>
<div class="header">
    <h2>📊 Matplotlib Plot</h2>
</div>
{"".join(img_htmls)}
</body>
</html>"""
                    bridge = get_current_bridge()
                    bridge.register_matplotlib(html)
                    notify_gui_ready(html, "Matplotlib Plot")
                    plt.close('all')
        except Exception:
            pass


class LiveOutputStream(io.TextIOBase):
    def __init__(self, callback_func):
        self.callback_func = callback_func
        self.total_output = io.StringIO()

    def write(self, s):
        if s:
            self.total_output.write(s)
            if self.callback_func:
                try:
                    self.callback_func(s)
                except Exception:
                    pass
        return len(s) if s else 0

    def flush(self):
        pass

    def getvalue(self):
        return self.total_output.getvalue()


class LiveInputStream(io.TextIOBase):
    def __init__(self, readline_func):
        self.readline_func = readline_func

    def readline(self, size=-1):
        if self.readline_func:
            try:
                line = self.readline_func()
                if line is None:
                    return ""
                return str(line)
            except Exception:
                return ""
        return ""

    def readable(self):
        return True


def run_source(source, callback=None, stdin_input=""):
    # If callback is a string or None, handle backwards compatibility
    if isinstance(callback, str):
        stdin_input = callback
        callback = None

    stdout = LiveOutputStream(callback.onStdout if callback else None)
    stderr = LiveOutputStream(callback.onStderr if callback else None)

    # Pre-populate any initial stdin lines if provided
    initial_stdin_lines = (stdin_input or "").splitlines()
    stdin_iter = iter(initial_stdin_lines)
    path = None

    orig_input = builtins.input

    def live_input(prompt=""):
        prompt_str = str(prompt) if prompt is not None else ""
        if prompt_str:
            stdout.write(prompt_str)

        # 1. Check if we have pre-provided stdin lines first
        try:
            next_line = next(stdin_iter)
            stdout.write(str(next_line) + "\n")
            return str(next_line)
        except StopIteration:
            pass

        # 2. Otherwise request live interactive input from user
        if callback is not None:
            try:
                line = callback.onInputRequest(prompt_str)
                if line is None:
                    raise EOFError("EOF when reading a line")
                line_str = str(line)
                stdout.write(line_str + "\n")
                return line_str
            except EOFError:
                raise
            except Exception as e:
                stderr.write(f"\n[Input error: {e}]\n")
                return ""
        return ""

    def live_stdin_readline():
        val = live_input("")
        return (val + "\n") if val else ""

    stdin_stream = LiveInputStream(live_stdin_readline)

    orig_stdin = sys.stdin

    bridge = reset_bridge(callback)

    if "turtle" in sys.modules:
        try:
            sys.modules["turtle"].reset_all()
        except Exception:
            pass

    try:
        builtins.input = live_input
        sys.stdin = stdin_stream

        # Ensure base python dir is in sys.path so tkinter and turtle can be imported
        curr_dir = Path(__file__).resolve().parent
        if str(curr_dir) not in sys.path:
            sys.path.insert(0, str(curr_dir))

        if os.name == "nt":
            work_dir = Path(tempfile.gettempdir()) / "pocketide_python_exec"
        else:
            work_dir = Path("/data/user/0/com.pocketide.app/cache/python_exec")
        work_dir.mkdir(parents=True, exist_ok=True)
        os.chdir(str(work_dir))
        if str(work_dir) not in sys.path:
            sys.path.insert(0, str(work_dir))

        with tempfile.NamedTemporaryFile("w", suffix=".py", delete=False, encoding="utf-8", dir=str(work_dir)) as script:
            script.write(source)
            path = Path(script.name)

        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            runpy.run_path(str(path), run_name="__main__")

        if "turtle" in sys.modules:
            try:
                t_mod = sys.modules["turtle"]
                if hasattr(t_mod, "_get_screen"):
                    scr = t_mod._get_screen()
                    if scr and scr.turtles and any(len(t.commands) > 0 for t in scr.turtles):
                        t_mod.done()
            except Exception:
                pass

        _patch_matplotlib_if_needed()
        exit_code = 0
    except SystemExit as e:
        exit_code = e.code if isinstance(e.code, int) else (0 if e.code is None else 1)
    except BaseException:
        traceback.print_exc(file=stderr)
        exit_code = 1
    finally:
        builtins.input = orig_input
        sys.stdin = orig_stdin
        if path is not None:
            path.unlink(missing_ok=True)

    # Check if a GUI was created
    is_gui = False
    html_content = ""
    if bridge.root_window is not None or bridge.turtle_data is not None or bridge.matplotlib_html is not None:
        is_gui = True
        html_content = bridge.generate_html(live_mode=False)

    return {
        "stdout": stdout.getvalue(),
        "stderr": stderr.getvalue(),
        "exit_code": exit_code,
        "is_gui": is_gui,
        "html_content": html_content
    }

