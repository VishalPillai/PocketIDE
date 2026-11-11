import contextlib
import io
import runpy
import tempfile
import traceback
import sys
import os
import builtins
from pathlib import Path


import contextlib
import io
import runpy
import tempfile
import traceback
import sys
import os
import builtins
from pathlib import Path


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

    try:
        builtins.input = live_input
        sys.stdin = stdin_stream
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

    return {"stdout": stdout.getvalue(), "stderr": stderr.getvalue(), "exit_code": exit_code}

