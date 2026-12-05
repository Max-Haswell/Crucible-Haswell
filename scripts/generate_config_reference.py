#!/usr/bin/env python3
"""Generate the HaswellCore.yml reference from the config source and translations."""

from __future__ import annotations

import argparse
import difflib
import re
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Tuple


@dataclass(frozen=True)
class Token:
    kind: str
    value: str
    start: int
    end: int


@dataclass(frozen=True)
class ConfigEntry:
    field: str
    key: str
    type_name: str
    default: str
    comments: Tuple[str, ...]


def _decode_java_escape(source: str, index: int) -> Tuple[str, int]:
    """Decode one escape after a backslash; return its character and next index."""
    if index >= len(source):
        raise ValueError("unterminated Java escape")

    escaped = source[index]
    simple = {
        "b": "\b",
        "t": "\t",
        "n": "\n",
        "f": "\f",
        "r": "\r",
        '"': '"',
        "'": "'",
        "\\": "\\",
    }
    if escaped in simple:
        return simple[escaped], index + 1

    if escaped == "u":
        while index < len(source) and source[index] == "u":
            index += 1
        digits = source[index : index + 4]
        if len(digits) != 4 or not re.fullmatch(r"[0-9a-fA-F]{4}", digits):
            raise ValueError("invalid Java Unicode escape")
        return chr(int(digits, 16)), index + 4

    if escaped in "01234567":
        limit = 3 if escaped in "0123" else 2
        end = index + 1
        while end < len(source) and end - index < limit and source[end] in "01234567":
            end += 1
        return chr(int(source[index:end], 8)), end

    raise ValueError("unsupported Java escape \\" + escaped)


def tokenize_java(source: str) -> List[Token]:
    """Tokenize the small Java subset needed to read field annotations and defaults."""
    tokens: List[Token] = []
    index = 0
    length = len(source)

    while index < length:
        char = source[index]
        if char.isspace():
            index += 1
            continue

        if source.startswith("//", index):
            newline = source.find("\n", index + 2)
            index = length if newline < 0 else newline + 1
            continue

        if source.startswith("/*", index):
            end = source.find("*/", index + 2)
            if end < 0:
                raise ValueError("unterminated Java block comment")
            index = end + 2
            continue

        if char in ('"', "'"):
            quote = char
            start = index
            index += 1
            decoded: List[str] = []
            while index < length:
                current = source[index]
                if current == quote:
                    index += 1
                    tokens.append(Token("STRING" if quote == '"' else "CHAR", "".join(decoded), start, index))
                    break
                if current in "\r\n":
                    raise ValueError("newline inside Java string or character literal")
                if current == "\\":
                    decoded_char, index = _decode_java_escape(source, index + 1)
                    decoded.append(decoded_char)
                else:
                    decoded.append(current)
                    index += 1
            else:
                raise ValueError("unterminated Java string or character literal")
            continue

        if char.isalpha() or char in "_$":
            start = index
            index += 1
            while index < length and (source[index].isalnum() or source[index] in "_$"):
                index += 1
            raw = source[start:index]
            tokens.append(Token("IDENT", raw, start, index))
            continue

        if char.isdigit():
            start = index
            index += 1
            while index < length and (source[index].isalnum() or source[index] in "._"):
                index += 1
            raw = source[start:index]
            tokens.append(Token("NUMBER", raw, start, index))
            continue

        tokens.append(Token("SYMBOL", char, index, index + 1))
        index += 1

    return tokens


def _parse_annotation(tokens: Sequence[Token], start: int) -> Tuple[str, Sequence[Token], int]:
    if start + 1 >= len(tokens) or tokens[start].value != "@":
        raise ValueError("expected a Java annotation")

    index = start + 1
    if tokens[index].kind != "IDENT":
        raise ValueError("annotation name is missing")
    parts = [tokens[index].value]
    index += 1
    while index + 1 < len(tokens) and tokens[index].value == "." and tokens[index + 1].kind == "IDENT":
        parts.append(tokens[index + 1].value)
        index += 2

    body: Sequence[Token] = ()
    if index < len(tokens) and tokens[index].kind == "SYMBOL" and tokens[index].value == "(":
        open_index = index
        depth = 1
        index += 1
        while index < len(tokens) and depth:
            if tokens[index].kind == "SYMBOL" and tokens[index].value == "(":
                depth += 1
            elif tokens[index].kind == "SYMBOL" and tokens[index].value == ")":
                depth -= 1
            index += 1
        if depth:
            raise ValueError("unterminated @" + parts[-1] + " annotation")
        body = tokens[open_index + 1 : index - 1]

    return parts[-1], body, index


def _annotation_strings(body: Sequence[Token]) -> Tuple[str, ...]:
    return tuple(token.value for token in body if token.kind == "STRING")


def _find_initializer_end(tokens: Sequence[Token], start: int) -> int:
    paren = bracket = brace = 0
    for index in range(start, len(tokens)):
        token = tokens[index]
        if token.kind != "SYMBOL":
            continue
        value = token.value
        if value == "(":
            paren += 1
        elif value == ")":
            paren -= 1
        elif value == "[":
            bracket += 1
        elif value == "]":
            bracket -= 1
        elif value == "{":
            brace += 1
        elif value == "}":
            brace -= 1
        elif value == ";" and paren == bracket == brace == 0:
            return index
        if paren < 0 or bracket < 0 or brace < 0:
            raise ValueError("unbalanced delimiters in a config field initializer")
    raise ValueError("config field has no terminating semicolon")


def _normalize_java_expression(expression: str) -> str:
    """Collapse formatting whitespace without changing whitespace inside literals."""
    result: List[str] = []
    quote: Optional[str] = None
    escaped = False
    pending_space = False

    for char in expression:
        if quote is not None:
            result.append(char)
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == quote:
                quote = None
            continue

        if char in ('"', "'"):
            if pending_space and result:
                result.append(" ")
            pending_space = False
            quote = char
            result.append(char)
        elif char.isspace():
            pending_space = True
        else:
            if pending_space and result:
                result.append(" ")
            pending_space = False
            result.append(char)

    return "".join(result).strip()


def extract_config_entries(source: str) -> List[ConfigEntry]:
    tokens = tokenize_java(source)
    entries: List[ConfigEntry] = []
    modifiers = {"public", "protected", "private", "static", "final", "transient", "volatile"}
    index = 0

    while index < len(tokens):
        if tokens[index].value != "@":
            index += 1
            continue

        annotations: List[Tuple[str, Sequence[Token]]] = []
        cursor = index
        while cursor < len(tokens) and tokens[cursor].value == "@":
            name, body, cursor = _parse_annotation(tokens, cursor)
            annotations.append((name, body))

        comment_lines: List[str] = []
        custom_path: Optional[str] = None
        for name, body in annotations:
            if name == "Comment":
                strings = _annotation_strings(body)
                if len(strings) != 1:
                    raise ValueError("@Comment must contain exactly one string")
                comment_lines.extend(strings)
            elif name == "Comments":
                strings = _annotation_strings(body)
                if not strings:
                    raise ValueError("@Comments must contain at least one string")
                comment_lines.extend(strings)
            elif name == "Path":
                strings = _annotation_strings(body)
                if len(strings) != 1:
                    raise ValueError("@Path must contain exactly one string")
                custom_path = strings[0]

        if not comment_lines:
            index = cursor
            continue

        declaration_start = cursor
        while declaration_start < len(tokens) and tokens[declaration_start].value in modifiers:
            declaration_start += 1
        if declaration_start >= len(tokens):
            raise ValueError("@Comment is not followed by a field declaration")

        equals = declaration_start
        while equals < len(tokens) and tokens[equals].value != "=":
            if tokens[equals].value == ";":
                break
            equals += 1
        if equals >= len(tokens) or tokens[equals].value != "=":
            raise ValueError("@Comment is not followed by a field with a default value")

        name_index = equals - 1
        if tokens[name_index].kind != "IDENT" or name_index <= declaration_start:
            raise ValueError("could not identify the annotated config field name")
        field_name = tokens[name_index].value
        type_name = source[tokens[declaration_start].start : tokens[name_index].start].strip()
        type_name = re.sub(r"\s+", " ", type_name)
        if not type_name:
            raise ValueError("config field " + field_name + " has no declared type")

        semicolon = _find_initializer_end(tokens, equals + 1)
        if semicolon == equals + 1:
            raise ValueError("config field " + field_name + " has an empty default value")
        default = _normalize_java_expression(
            source[tokens[equals + 1].start : tokens[semicolon - 1].end]
        )
        key = custom_path if custom_path is not None else field_name.replace("_", ".")
        entries.append(ConfigEntry(field_name, key, type_name, default, tuple(comment_lines)))
        index = semicolon + 1

    if not entries:
        raise ValueError("no @Comment/@Comments config fields were found")

    keys = [entry.key for entry in entries]
    duplicates = sorted({key for key in keys if keys.count(key) > 1})
    if duplicates:
        raise ValueError("duplicate generated config keys: " + ", ".join(duplicates))

    return entries


def _unescape_properties(value: str) -> str:
    result: List[str] = []
    index = 0
    mapping = {"t": "\t", "n": "\n", "r": "\r", "f": "\f"}
    while index < len(value):
        if value[index] != "\\":
            result.append(value[index])
            index += 1
            continue
        index += 1
        if index >= len(value):
            result.append("\\")
            break
        char = value[index]
        if char == "u":
            while index < len(value) and value[index] == "u":
                index += 1
            digits = value[index : index + 4]
            if len(digits) != 4 or not re.fullmatch(r"[0-9a-fA-F]{4}", digits):
                raise ValueError("invalid Unicode escape in comments.properties")
            result.append(chr(int(digits, 16)))
            index += 4
        else:
            result.append(mapping.get(char, char))
            index += 1
    return "".join(result)


def load_comment_translations(text: str) -> Dict[str, str]:
    """Read the Java-properties catalog and map trimmed English text to Russian text."""
    logical_lines: List[str] = []
    pending = ""
    for physical in text.splitlines():
        line = physical.lstrip(" \t\f") if pending else physical
        pending += line
        trailing_slashes = len(pending) - len(pending.rstrip("\\"))
        if trailing_slashes % 2:
            pending = pending[:-1]
            continue
        logical_lines.append(pending)
        pending = ""
    if pending:
        logical_lines.append(pending)

    properties: Dict[str, str] = {}
    for line in logical_lines:
        stripped = line.lstrip(" \t\f")
        if not stripped or stripped[0] in "#!":
            continue

        index = 0
        escaped = False
        while index < len(stripped):
            char = stripped[index]
            if not escaped and (char.isspace() or char in "=:"):
                break
            if char == "\\" and not escaped:
                escaped = True
            else:
                escaped = False
            index += 1

        key = _unescape_properties(stripped[:index])
        while index < len(stripped) and stripped[index].isspace():
            index += 1
        if index < len(stripped) and stripped[index] in "=:":
            index += 1
        while index < len(stripped) and stripped[index].isspace():
            index += 1
        properties[key] = _unescape_properties(stripped[index:])

    by_id: Dict[str, Dict[str, str]] = {}
    for key, value in properties.items():
        match = re.fullmatch(r"comment\.(\d+)\.(src|ru)", key)
        if match:
            by_id.setdefault(match.group(1), {})[match.group(2)] = value

    translations: Dict[str, str] = {}
    for entry_id, values in by_id.items():
        english = values.get("src")
        russian = values.get("ru")
        if english is None or russian is None:
            continue
        english = english.strip()
        russian = russian.strip()
        previous = translations.get(english)
        if previous is not None and previous != russian:
            raise ValueError("conflicting Russian translations for: " + english[:100])
        translations[english] = russian

    return translations


def _table_text(value: str) -> str:
    lines = value.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    escaped: List[str] = []
    for line in lines:
        line = line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        line = line.replace("|", "&#124;").replace("*", "\\*").replace("_", "\\_")
        line = line.replace("[", "\\[").replace("]", "\\]").replace("`", "\\`")
        escaped.append(line)
    return "<br>".join(escaped)


def _table_code(value: str) -> str:
    value = value.replace("|", "\\|").replace("`", "\\`")
    value = value.replace("\r\n", " ").replace("\r", " ").replace("\n", " ")
    return "`" + value + "`"


def render_reference(entries: Sequence[ConfigEntry], translations: Dict[str, str]) -> str:
    missing: List[Tuple[str, str]] = []
    rows: List[Tuple[ConfigEntry, str, str]] = []
    for entry in entries:
        english_lines: List[str] = []
        russian_lines: List[str] = []
        for comment in entry.comments:
            english = comment.strip()
            russian = translations.get(english)
            if russian is None:
                missing.append((entry.key, english))
                continue
            english_lines.append(english)
            russian_lines.append(russian)
        rows.append((entry, "\n".join(english_lines), "\n".join(russian_lines)))

    if missing:
        detail = "\n".join("  - " + key + ": " + text[:180] for key, text in missing)
        raise ValueError(
            "comments.properties is missing Russian translations for "
            + str(len(missing))
            + " config description(s):\n"
            + detail
        )

    rows.sort(key=lambda row: row[0].key.casefold())
    output = [
        "<!-- Generated by ./gradlew generateConfigReference; edit the source annotations and translation catalog instead. -->",
        "# HaswellCore.yml — справочник параметров",
        "",
        "Справочник строится из [HaswellCoreConfigs.java](../src/main/java/io/github/haswellcore/HaswellCoreConfigs.java) "
        "и [comments.properties](../src/main/resources/assets/haswellcore/lang/comments.properties). "
        "Чтобы обновить его, выполните `./gradlew generateConfigReference`.",
        "",
        "В колонке «По умолчанию» указан инициализатор поля из исходного кода; для коллекций и вычисляемых значений это Java-выражение, а не развёрнутое значение YAML.",
        "",
        "| Ключ | Тип | По умолчанию | Описание (EN) | Описание (RU) |",
        "|---|---|---|---|---|",
    ]

    for entry, english, russian in rows:
        output.append(
            "| "
            + _table_code(entry.key)
            + " | "
            + _table_code(entry.type_name)
            + " | "
            + _table_code(entry.default)
            + " | "
            + _table_text(english)
            + " | "
            + _table_text(russian)
            + " |"
        )

    return "\n".join(output) + "\n"


def generate(source_path: Path, catalog_path: Path) -> str:
    source = source_path.read_text(encoding="utf-8")
    catalog = catalog_path.read_text(encoding="utf-8")
    entries = extract_config_entries(source)
    translations = load_comment_translations(catalog)
    return render_reference(entries, translations)


def main(argv: Optional[Sequence[str]] = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=Path("src/main/java/io/github/haswellcore/HaswellCoreConfigs.java"))
    parser.add_argument("--catalog", type=Path, default=Path("src/main/resources/assets/haswellcore/lang/comments.properties"))
    parser.add_argument("--output", type=Path, default=Path("docs/config-reference.md"))
    parser.add_argument("--check", action="store_true", help="fail if the checked-in document is out of date")
    args = parser.parse_args(argv)

    try:
        expected = generate(args.source, args.catalog)
    except (OSError, ValueError) as error:
        print("config-reference: " + str(error), file=sys.stderr)
        return 1

    if args.check:
        if not args.output.is_file():
            print(
                "config-reference: "
                + str(args.output)
                + " is missing; run ./gradlew generateConfigReference",
                file=sys.stderr,
            )
            return 1
        actual = args.output.read_text(encoding="utf-8")
        if actual != expected:
            diff = difflib.unified_diff(
                actual.splitlines(),
                expected.splitlines(),
                fromfile=str(args.output),
                tofile="generated config reference",
                lineterm="",
            )
            print(
                "config-reference: "
                + str(args.output)
                + " is out of date; run ./gradlew generateConfigReference",
                file=sys.stderr,
            )
            for line_number, line in enumerate(diff):
                if line_number == 80:
                    print("... diff truncated ...", file=sys.stderr)
                    break
                print(line, file=sys.stderr)
            return 1
        print("Config reference is up to date.")
        return 0

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(expected.encode("utf-8"))
    entries = extract_config_entries(args.source.read_text(encoding="utf-8"))
    comment_count = sum(len(entry.comments) for entry in entries)
    print(
        "Generated "
        + str(args.output)
        + " ("
        + str(len(entries))
        + " settings, "
        + str(comment_count)
        + " English/Russian description lines)."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
