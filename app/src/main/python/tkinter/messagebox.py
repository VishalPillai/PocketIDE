from pocketide_gui_bridge import get_current_bridge

INFO = 'info'
WARNING = 'warning'
ERROR = 'error'
QUESTION = 'question'

YES = 'yes'
NO = 'no'
OK = 'ok'
CANCEL = 'cancel'
RETRY = 'retry'

def _show(title, message, icon, buttons, default=None):
    bridge = get_current_bridge()
    dialog_data = {
        "title": str(title),
        "message": str(message),
        "icon": icon,
        "buttons": buttons
    }
    bridge.add_dialog(dialog_data)
    # Return sensible default for scripts that check return value
    return default

def showinfo(title="Info", message="", **kwargs):
    return _show(title, message, INFO, ["OK"], default=OK)

def showwarning(title="Warning", message="", **kwargs):
    return _show(title, message, WARNING, ["OK"], default=OK)

def showerror(title="Error", message="", **kwargs):
    return _show(title, message, ERROR, ["OK"], default=OK)

def askquestion(title="Question", message="", **kwargs):
    _show(title, message, QUESTION, ["Yes", "No"], default=YES)
    return YES

def askokcancel(title="Confirm", message="", **kwargs):
    _show(title, message, QUESTION, ["OK", "Cancel"], default=True)
    return True

def askyesno(title="Confirm", message="", **kwargs):
    _show(title, message, QUESTION, ["Yes", "No"], default=True)
    return True

def askretrycancel(title="Retry", message="", **kwargs):
    _show(title, message, QUESTION, ["Retry", "Cancel"], default=True)
    return True
