"""Mogram desktop command API, independent from the plugin engine SDK."""
def command(name=None, description="", aliases=()):
    def decorate(fn):
        fn._mog_cmd = (name or fn.__name__, description, tuple(aliases))
        return fn
    return decorate


class BasePlugin:
    strings = {}

    def s(self, key, *args, **kwargs):
        table = self.strings.get(self._locale, self.strings.get("en", self.strings))
        return table.get(key, key).format(*args, **kwargs)

    def get_setting(self, key, default=None):
        return self._settings.get(key, default)

    def set_setting(self, key, value):
        self._settings[key] = value
        return True

    def show_toast(self, text, **kwargs):
        self._ctx.reply(text)


class HookStrategy:
    MODIFY = 1


class HookResult:
    def __init__(self, strategy=None, params=None):
        self.strategy = strategy
        self.params = params
