#!/usr/bin/env python3
"""一次加 / 改三语字符串。

用法：python3 etax/tools/addstr.py strings.json
JSON：{"name": ["English", "简体中文", "繁體中文"], ...}
已有的同名字符串整行替换，没有的追加到 </resources> 前。会转义 & < ' "，以及开头的 @ 和 ?。
"""
import json
import pathlib
import re
import sys

RES = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/res"
LOCALES = {"values": 0, "values-b+zh+Hans": 1, "values-b+zh+Hant": 2}


def escape(value: str) -> str:
    value = value.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "\\n")
    value = value.replace("'", "\\'").replace('"', '\\"')
    if value[:1] in ("@", "?"):
        value = "\\" + value
    return value


def main() -> None:
    data = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))
    for folder, index in LOCALES.items():
        path = RES / folder / "strings.xml"
        text = path.read_text(encoding="utf-8")
        for name, values in data.items():
            if len(values) != 3:
                raise SystemExit(f"{name}: need [en, hans, hant]")
            line = f'  <string name="{name}">{escape(values[index])}</string>'
            pattern = re.compile(r'[ \t]*<string name="' + re.escape(name) + r'"[^>]*>.*?</string>', re.S)
            if pattern.search(text):
                text = pattern.sub(lambda _: line, text, count=1)
            else:
                text = text.replace("</resources>", line + "\n</resources>")
        path.write_text(text, encoding="utf-8")


if __name__ == "__main__":
    main()
