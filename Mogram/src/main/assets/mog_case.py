from base_plugin import BasePlugin, command

__id__ = "mog_case"
__name__ = "Text Tools"
__version__ = "1.0"


class TextTools(BasePlugin):
    @command("upper")
    def upper(self, ctx):
        return ctx.args.upper()

    @command("lower")
    def lower(self, ctx):
        return ctx.args.lower()

    @command("clean")
    def clean(self, ctx):
        return " ".join(ctx.args.split())
