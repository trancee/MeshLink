"""Tests for the spec's one-definition check (Constitution O9, ticket 102)."""

import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))

import one_definition  # noqa: E402

LIMITS = [
    {"name": "clock-skew", "value": 30, "unit": "s"},
    {"name": "unicast-seen-window", "value": 30000, "unit": "ms"},
    {"name": "large-reassembly-budget", "value": 524288, "unit": "B"},
    {"name": "link-budget", "value": 6, "unit": "streams"},
]

DEFINING = """# Identity

## Clocks

A certificate is usable until `not_after + clock-skew`, and `clock-skew` is 30 s here.

| Name | Value | Unit | Decision |
|---|---|---|---|
| clock-skew | 30 | s | D-46 |
| unicast-seen-window | 30000 | ms | D-61 |
| large-reassembly-budget | 524288 | B | D-59 |
| link-budget | 6 | streams | - |
"""


def findings(*documents):
    return one_definition.restatements(LIMITS, [("docs/spec/identity.md", DEFINING)] + list(documents))


class RestatementsTest(unittest.TestCase):
    def test_a_limit_named_with_its_value_outside_its_section_is_a_restatement(self):
        # Arrange
        other = ("docs/spec/routing.md", "# Routing\n\n5. `now < not_after + 30 s`, allowing the `clock-skew`.\n")

        # Act
        result = findings(other)

        # Assert
        self.assertEqual(["docs/spec/routing.md:3: clock-skew restates its value 30 s"], result)

    def test_every_rendering_of_a_value_counts(self):
        # Arrange
        other = ("docs/spec/link.md", "\n".join([
            "# Link",
            "A frame is seen for `unicast-seen-window` (30 s).",
            "A frame is seen for `unicast-seen-window` (30,000 ms).",
            "`large-reassembly-budget` is 512 KiB.",
            "`link-budget` allows 6 streams.",
        ]))

        # Act
        result = findings(other)

        # Assert
        self.assertEqual([
            "docs/spec/link.md:2: unicast-seen-window restates its value 30 s",
            "docs/spec/link.md:3: unicast-seen-window restates its value 30,000 ms",
            "docs/spec/link.md:4: large-reassembly-budget restates its value 512 KiB",
            "docs/spec/link.md:5: link-budget restates its value 6",
        ], result)

    def test_a_name_without_its_value_or_another_number_is_no_restatement(self):
        # Arrange
        other = ("docs/spec/link.md", "\n".join([
            "# Link",
            "Wait `clock-skew`, then twice `clock-skew`: 60 s.",
            "Within `clock-skew` of 300 s or 130 s.",
            "`link-budget` and 16 other things.",
        ]))

        # Act
        result = findings(other)

        # Assert
        self.assertEqual([], result)

    def test_the_decision_log_tables_and_code_are_exempt(self):
        # Arrange
        log = ("docs/spec/decisions.md", "# Log\n\n`clock-skew` became 30 s.\n")
        other = ("docs/spec/link.md", "# Link\n\n| clock-skew | 30 s |\n\n```\nclock-skew = 30 s\n```\n")

        # Act
        result = findings(log, other)

        # Assert
        self.assertEqual([], result)

    def test_a_longer_name_that_contains_a_limit_name_is_not_that_limit(self):
        # Arrange
        other = ("docs/spec/link.md", "# Link\n\n`clock-skew-extra` is 30 s.\n")

        # Act
        result = findings(other)

        # Assert
        self.assertEqual([], result)


if __name__ == "__main__":
    unittest.main()
