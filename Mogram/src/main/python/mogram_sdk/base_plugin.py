from base_plugin import BasePlugin, command


class HookStrategy:
    MODIFY = 1


class HookResult:
    def __init__(self, strategy=None, params=None):
        self.strategy = strategy
        self.params = params
