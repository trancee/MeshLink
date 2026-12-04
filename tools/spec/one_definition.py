"""Find spec prose that restates a registered limit's value outside the limit's section.

Constitution O9 and ADR 0006 (amendment 2026-12-04, ticket 102): a limit's value is stated once, in
the section whose table lists it; other sections name the limit and link it. A prose line that
names a limit together with its value in any rendering (30 s, 30,000 ms, 512 KiB) outside that
section is a restatement. The decision log is exempt: it records each value with its rationale.
Table rows and fenced code are not prose. Python 3 standard library only.
"""

import os
import re

EXEMPT = {"decisions.md"}

ROW = re.compile(r"^\|\s*([a-z0-9-]+)\s*\|")

TIME = (("h", 3600), ("min", 60), ("s", 1))


def numbers(value):
    texts = [str(value)]
    if value >= 1000:
        texts.append("{:,}".format(value))
    return texts


def renderings(limit):
    """Each text that states `limit`'s value, longest first so a match reports its widest form."""
    value, unit = limit["value"], limit["unit"]
    forms = []
    if unit in ("s", "ms"):
        seconds_value = value if unit == "s" else value / 1000
        if unit == "ms":
            forms += ["%s ms" % text for text in numbers(value)]
        for name, size in TIME:
            if seconds_value >= size and seconds_value % size == 0:
                forms += ["%s %s" % (text, name) for text in numbers(int(seconds_value // size))]
    elif unit == "B":
        forms += ["%s %s" % (text, word) for text in numbers(value) for word in ("B", "bytes")]
        for name, size in (("MiB", 1 << 20), ("KiB", 1 << 10)):
            if value >= size and value % size == 0:
                forms.append("%d %s" % (value // size, name))
    elif unit in ("B/s", "%"):
        forms += ["%s %s" % (text, unit) for text in numbers(value)]
    else:
        forms += numbers(value)
    return sorted(set(forms), key=len, reverse=True)


def pattern(form):
    tail = r"(?![\w/%])" if not form[-1].isdigit() else r"(?![\d]|[.,]\d)"
    return re.compile(r"(?<![\d.,])" + re.escape(form) + tail)


def prose(text):
    """Yields (line number, heading index, line) for each prose line of a Markdown document."""
    heading, fenced = 0, False
    for number, line in enumerate(text.split("\n"), start=1):
        if line.startswith("```"):
            fenced = not fenced
            continue
        if fenced:
            continue
        if line.startswith("#"):
            heading = number
        yield number, heading, line


def restatements(limits, documents):
    """Returns `path:line: name restates its value V` for each restatement in `documents`.

    `documents` holds (path, Markdown text) pairs; a limit's defining sections are those whose table
    has a row for it.
    """
    defining = {}
    for path, text in documents:
        for _, heading, line in prose(text):
            row = ROW.match(line)
            if row:
                defining.setdefault(row.group(1), set()).add((path, heading))
    found = []
    for path, text in documents:
        if os.path.basename(path) in EXEMPT:
            continue
        for number, heading, line in prose(text):
            if line.startswith("|"):
                continue
            for limit in limits:
                name = limit["name"]
                if (path, heading) in defining.get(name, set()):
                    continue
                if not re.search(r"(?<![a-z0-9-])" + re.escape(name) + r"(?![a-z0-9-])", line):
                    continue
                matches = [(match.start(), form) for form in renderings(limit) for match in pattern(form).finditer(line)]
                if matches:
                    found.append("%s:%d: %s restates its value %s" % (path, number, name, min(matches, key=lambda match: (match[0], -len(match[1])))[1]))
    return found
