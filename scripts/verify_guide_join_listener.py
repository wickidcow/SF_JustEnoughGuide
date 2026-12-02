#!/usr/bin/env python3
"""Keep Slimefun's first-join giveaway owned by core, including under python -O.

This is a source ownership guard, not a substitute for the native guide-count
regression. Java tokens make the checks independent of whitespace and comments.
"""
import argparse
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
MANAGER = Path("src/main/java/com/balugaq/jeg/core/managers/ListenerManager.java")
GUIDE = Path("src/main/java/com/balugaq/jeg/core/listeners/GuideListener.java")
TOKENS = re.compile(
    r'//[^\r\n]*|/\*.*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
    r'|[A-Za-z_$][A-Za-z0-9_$]*|[^\s]', re.DOTALL
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def java_tokens(source: str) -> list[str]:
    return [token for token in TOKENS.findall(source)
            if not token.startswith(("//", "/*"))]


def matching(tokens: list[str], start: int, opening: str, closing: str) -> int:
    depth = 0
    for index in range(start, len(tokens)):
        if tokens[index] == opening:
            depth += 1
        elif tokens[index] == closing:
            depth -= 1
            if depth == 0:
                return index
    raise ValueError("Unbalanced Java method in guide ownership source")


def method(tokens: list[str], name: str) -> tuple[int, int, int, int]:
    methods = []
    for index, token in enumerate(tokens[:-1]):
        if token != name or tokens[index + 1] != "(" or (index and tokens[index - 1] == "."):
            continue
        parameters_end = matching(tokens, index + 1, "(", ")")
        body = parameters_end + 1
        if body >= len(tokens) or tokens[body] != "{":
            continue
        end = matching(tokens, body, "{", "}")
        start = index
        while start and tokens[start - 1] not in (";", "{", "}"):
            start -= 1
        methods.append((start, index, body, end))
    require(len(methods) == 1, f"Expected one {name} method in the listener manager")
    return methods[0]


def without_imports(tokens: list[str]) -> list[str]:
    result = []
    importing = False
    for token in tokens:
        if token == "import":
            importing = True
        elif importing:
            importing = token != ";"
        else:
            result.append(token)
    return result


def without_annotations(tokens: list[str]) -> list[str]:
    result = []
    index = 0
    while index < len(tokens):
        if tokens[index] != "@":
            result.append(tokens[index])
            index += 1
            continue
        index += 2
        while index + 1 < len(tokens) and tokens[index] == ".":
            index += 2
        if index < len(tokens) and tokens[index] == "(":
            index = matching(tokens, index, "(", ")") + 1
    return result


def verify_sources(manager_source: str, guide_source: str) -> None:
    manager = java_tokens(manager_source)
    guide = java_tokens(guide_source)
    require("ListenerManager" in manager and "class" in manager, "Missing listener manager source")
    require("GuideListener" in guide and "class" in guide, "Missing JEG guide listener source")
    method(manager, "load")
    method(manager, "unload")

    for token in ("PlayerJoinEvent", "PlayerRightClickEvent", "getHandlerList", "getRegisteredListeners"):
        require(token not in manager, f"JEG must not intercept foreign event registrations: {token}")
    require(not any("implementation.listeners.SlimefunGuideListener" in token for token in manager),
            "JEG must not locate core's guide listener for interception")

    start, name, body, end = method(manager, "getSlimefunGuideListener")
    declaration = manager[start:name]
    require(all(token in declaration for token in ("public", "RegisteredListener", "Nullable", "Deprecated")),
            "Preserve the deprecated, nullable public compatibility accessor")
    require(manager[name + 1:body] == ["(", ")"],
            "Preserve the no-argument compatibility accessor")
    signature = without_annotations(declaration)
    require("static" not in signature, "Preserve the instance compatibility accessor")
    require("final" not in signature, "Preserve the overridable compatibility accessor")
    return_type = [token for token in signature if token not in ("public", "synchronized", "strictfp")]
    require(return_type in (["RegisteredListener"], ["org", ".", "bukkit", ".", "plugin", ".", "RegisteredListener"]),
            "Preserve the exact RegisteredListener return type of the compatibility accessor")
    require(manager[body + 1:end] == ["return", "null", ";"],
            "The compatibility accessor must not retain or expose a foreign listener")
    remaining = without_imports(manager[:start] + manager[end + 1:])
    require("RegisteredListener" not in remaining,
            "JEG must not retain foreign registered-listener state")

    for token in ("PlayerJoinEvent", "hasPlayedBefore"):
        require(token not in guide, f"Core owns first-join eligibility and delivery: {token}")
    require(not any("guide.receive-on-first-join" in token for token in guide),
            "Core owns the first-join guide configuration")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    args = parser.parse_args(argv)
    try:
        verify_sources((args.root / MANAGER).read_text(encoding="utf-8"),
                       (args.root / GUIDE).read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        print(f"JEG first-join guide ownership contract: FAIL: {error}", file=sys.stderr)
        return 1
    print("JEG first-join guide ownership contract: PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
