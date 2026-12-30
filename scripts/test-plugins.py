"""Run from any directory with Python 3.10+."""
import json
from pathlib import Path
import sys
import unittest

sys.dont_write_bytecode = True
main = Path(__file__).resolve().parents[1] / "Mogram/src/main"
sys.path.insert(0, str(main / "python"))
from mog_runtime import dispatch

example = (main / "assets/mog_case.py").read_text(encoding="utf-8")


class PluginTest(unittest.TestCase):
    def call(self, cmd="", arg="", src=example, settings="{}"):
        return json.loads(dispatch(src, cmd, arg, "ru", settings))

    def test_preview_does_not_run(self):
        src = 'raise RuntimeError("unexpected execution")\n' + example
        self.assertEqual(self.call(src=src)["commands"], ["upper", "lower", "clean"])

    def test_example(self):
        self.assertEqual(self.call("upper", "привет")["result"], "ПРИВЕТ")
        self.assertEqual(self.call("lower", "HELLO")["result"], "hello")
        self.assertEqual(self.call("clean", "  a  b ")["result"], "a b")

    def test_async_alias_and_settings(self):
        src = """from base_plugin import BasePlugin, command
__id__ = "count"
class Counter(BasePlugin):
    @command("count", aliases=["num"])
    async def count(self, ctx):
        n = self.get_setting("visits", 0) + 1
        self.set_setting("visits", n)
        ctx.reply(n)
"""
        result = self.call("num", src=src)
        self.assertEqual(result["result"], "1")
        self.assertEqual(self.call("count", src=src, settings=result["settings"])["result"], "2")

    def test_desktop_hook_requires_pinned_source(self):
        for pid in ("text_tools", "random_picker", "quick_phrases"):
            with self.assertRaises(ValueError):
                self.call(src=example.replace("mog_case", pid))

    def test_catalog_matches_runtime(self):
        from mog_runtime import DESKTOP
        import re
        java = main.parents[2] / "TMessagesProj/src/main/java/org/telegram/messenger/mogram/MogPluginCatalog.java"
        entries = re.findall(r'new Entry\("([^"]+)", "[^"]+", [0-9]+, "([0-9a-f]{64})"\)', java.read_text(encoding="utf-8"))
        self.assertEqual(dict(entries), {key: value[0] for key, value in DESKTOP.items()})

    def test_limits(self):
        self.assertEqual(len(self.call("lower", "x" * 5000)["result"]), 4096)
        for src in [example.replace("lower\")", "upper\")"), example + '\n__permissions__ = ["network"]', example.replace("mog_case", "../oops")]:
            with self.assertRaises(ValueError):
                self.call(src=src)


if __name__ == "__main__":
    unittest.main()
