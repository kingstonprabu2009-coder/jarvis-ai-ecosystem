#!/usr/bin/env python3
"""Source-level audit: interactive Compose controls must expose a non-empty click handler."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
CONTROL = re.compile(r"\b(Button|OutlinedButton|TextButton|IconButton|NavigationBarItem|DropdownMenuItem|clickable)\s*\(")


def matching_call_end(source: str, open_index: int) -> int:
    stack = [')']
    i = open_index + 1
    quote = None
    triple = False
    while i < len(source):
        if quote:
            if triple:
                if source.startswith('"""', i):
                    quote = None
                    triple = False
                    i += 3
                    continue
                i += 1
                continue
            if source[i] == '\\':
                i += 2
                continue
            if source[i] == quote:
                quote = None
            i += 1
            continue
        if source.startswith('//', i):
            end = source.find('\n', i)
            i = len(source) if end < 0 else end + 1
            continue
        if source.startswith('/*', i):
            depth, i = 1, i + 2
            while i < len(source) and depth:
                if source.startswith('/*', i):
                    depth += 1; i += 2
                elif source.startswith('*/', i):
                    depth -= 1; i += 2
                else:
                    i += 1
            continue
        if source.startswith('"""', i):
            quote, triple, i = '"', True, i + 3
            continue
        ch = source[i]
        if ch in ('"', "'"):
            quote = ch; i += 1; continue
        if ch == '(':
            stack.append(')')
        elif ch == '{':
            stack.append('}')
        elif ch == '[':
            stack.append(']')
        elif ch in ')}]':
            if not stack or stack[-1] != ch:
                raise ValueError(f"Unbalanced delimiter near offset {i}")
            stack.pop()
            if not stack:
                return i
        i += 1
    raise ValueError(f"Unclosed Compose control call at offset {open_index}")


def main() -> int:
    total = 0
    errors = []
    for path in sorted((ROOT / 'app/src/main/java').rglob('*.kt')):
        source = path.read_text(encoding='utf-8')
        for match in CONTROL.finditer(source):
            open_index = source.find('(', match.start())
            end = matching_call_end(source, open_index)
            call = source[match.start():end + 1]
            total += 1
            if not re.search(r"\bonClick\s*=", call):
                line = source.count('\n', 0, match.start()) + 1
                errors.append(f"{path.relative_to(ROOT)}:{line}: {match.group(1)} has no onClick handler")
            elif re.search(r"\bonClick\s*=\s*\{\s*\}", call):
                line = source.count('\n', 0, match.start()) + 1
                errors.append(f"{path.relative_to(ROOT)}:{line}: {match.group(1)} has an empty onClick handler")
    print(f"Compose action audit: {total} interactive controls scanned")
    if errors:
        print('\n'.join(errors), file=sys.stderr)
        return 1
    print("PASS: every scanned control has a non-empty onClick handler")
    return 0

if __name__ == '__main__':
    raise SystemExit(main())
