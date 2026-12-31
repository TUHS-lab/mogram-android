import ast
import asyncio
import builtins
import hashlib
import inspect
import json
import re
from mogram_sdk import base_plugin as desktop_api
from mogram_sdk.base_plugin import BasePlugin


def desktop_import(name, *args, **kwargs):
    # Plugins in the desktop format see the small command API, not the engine SDK.
    if name == "base_plugin":
        return desktop_api
    return builtins.__import__(name, *args, **kwargs)


# Only these verified versions of desktop send hooks can transform a supplied draft.
# No automatic outgoing hooks, chat history or send API.
DESKTOP = {
    "quick_phrases": [
        "8dfb805d0c429c914db3019dd94681c7865e7241194c48bd41818dedd880b525",
        [
            "phrase"
        ]
    ],
    "random_picker": [
        "d1ce7b0f115615024f290a37765fcddacdc7e95e88d4365b5b4ad2baed178296",
        [
            "roll",
            "pick"
        ]
    ],
    "text_tools": [
        "b54664a1a7628efee44470065207da89c82806dfe2b093f3d904ef1726e4b9b0",
        [
            "up",
            "low",
            "rev",
            "mock"
        ]
    ]
}


def manifest(tree, source):
    fields = {}
    commands = []
    for stmt in tree.body:
        if isinstance(stmt, ast.Assign) and isinstance(stmt.targets[0], ast.Name):
            key = stmt.targets[0].id
            if key in ("__id__", "__name__", "__version__", "__author__", "__permissions__"):
                fields[key] = ast.literal_eval(stmt.value)
        if isinstance(stmt, ast.ClassDef):
            for fn in stmt.body:
                if not isinstance(fn, (ast.FunctionDef, ast.AsyncFunctionDef)):
                    continue
                for dec in fn.decorator_list:
                    if not isinstance(dec, ast.Call) or getattr(dec.func, "id", None) != "command":
                        continue
                    args = {k.arg: ast.literal_eval(k.value) for k in dec.keywords}
                    name = ast.literal_eval(dec.args[0]) if dec.args else args.get("name", fn.name)
                    aliases = ast.literal_eval(dec.args[2]) if len(dec.args) > 2 else args.get("aliases", ())
                    for cmd in (name, *aliases):
                        if not re.fullmatch(r"[a-zA-Z0-9_]{1,32}", cmd) or cmd in commands:
                            raise ValueError("invalid command")
                        commands.append(cmd)
    pid = fields.get("__id__", "")
    hook = pid in DESKTOP
    if hook:
        digest, commands = DESKTOP[pid]
        if hashlib.sha256(source.encode("utf-8")).hexdigest() != digest:
            raise ValueError("unapproved desktop source")
    if not re.fullmatch(r"[a-zA-Z0-9_-]{1,48}", pid) or not commands or (fields.get("__permissions__") and not hook):
        raise ValueError("unsupported plugin")
    return dict(id=pid, title=str(fields.get("__name__", pid))[:64],
                version=str(fields.get("__version__", "1"))[:20], commands=commands)


class Context:
    def __init__(self, name, args):
        self.command, self.args = name, args
        self.text = "." + name + " " + args
        self.result = ""

    def reply(self, text, **kwargs):
        self.result = str(text)

    answer = reply
    edit = reply


def dispatch(source, cmd, arg, locale, settings):
    tree = ast.parse(source, filename="<mog plugin>")
    info = manifest(tree, source)
    if not cmd:
        return json.dumps(info)
    if cmd not in info["commands"]:
        raise ValueError("unknown command")
    namespace = {"__name__": info["id"], "__builtins__": {**vars(builtins), "__import__": desktop_import}}
    exec(compile(tree, "<mog plugin>", "exec"), namespace)
    for cls in namespace.values():
        if not isinstance(cls, type) or cls is BasePlugin or not issubclass(cls, BasePlugin):
            continue
        if info["id"] in DESKTOP and "send_message_hook" in vars(cls):
            from mogram_sdk.base_plugin import HookStrategy
            text = arg if cmd == "phrase" else "." + cmd + " " + arg
            response = cls().send_message_hook({"text": text})
            result = response.params["text"] if response.strategy == HookStrategy.MODIFY else ""
            return json.dumps(dict(result=result[:4096], settings=settings))
        for method in vars(cls).values():
            meta = getattr(method, "_mog_cmd", None)
            if meta is None or cmd not in (meta[0], *meta[2]):
                continue
            plugin = cls()
            plugin._ctx = ctx = Context(cmd, arg)
            plugin._settings = json.loads(settings)
            plugin._locale = locale
            result = method(plugin, ctx)
            if inspect.isawaitable(result):
                result = asyncio.run(result)
            data = json.dumps(plugin._settings, ensure_ascii=False, allow_nan=False)
            if len(data) > 16384:
                raise ValueError("settings too large")
            return json.dumps(dict(result=(ctx.result or str(result or ""))[:4096], settings=data))
    raise ValueError("missing handler")
