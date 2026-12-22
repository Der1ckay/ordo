#!/usr/bin/env python3
"""Self-test for roadmap.py. Run with: python3 utils/test_roadmap.py"""

import unittest

import roadmap


def issue(number, title, state="open", labels=()):
    return {
        "number": number,
        "title": title,
        "state": state,
        "labels": [{"name": label} for label in labels],
        "html_url": f"https://github.test/issues/{number}",
        "updated_at": f"2026-12-{number:02d}T12:00:00Z",
    }


class RoadmapTest(unittest.TestCase):
    def setUp(self):
        self.data = {
            "milestones": [
                {"number": 20, "title": "2.0.0", "state": "open", "open_issues": 1, "closed_issues": 0,
                 "description": "Alles grün.", "due_on": None, "html_url": "https://github.test/m/20",
                 "updated_at": "2026-12-01T00:00:00Z"},
                {"number": 11, "title": "1.1.0 – Ordo Bilder", "state": "open", "open_issues": 2,
                 "closed_issues": 3, "description": "Bilder.", "due_on": "2027-01-03T00:00:00Z",
                 "html_url": "https://github.test/m/11", "updated_at": "2026-12-02T00:00:00Z"},
                {"number": 12, "title": "1.2.0 – PDF", "state": "open", "open_issues": 1, "closed_issues": 0,
                 "description": "PDF.", "due_on": None, "html_url": "https://github.test/m/12",
                 "updated_at": "2026-12-03T00:00:00Z"},
            ],
            "milestone_issues": {
                "11": [issue(3, "Offene Arbeit", labels=("bug",)), issue(4, "Schon fertig", "closed")],
                "12": [issue(5, "PDF-Arbeit")],
                "20": [issue(6, "Hundert Prozent")],
            },
            "releases": [{"tag_name": "v1.0.7", "name": "Stabil", "body": "Erste Zeile\nMehr",
                          "published_at": "2026-12-07T10:00:00Z", "created_at": "2026-12-07T09:00:00Z",
                          "html_url": "https://github.test/r/1.0.7"}],
            "pulls": [{"number": 8, "title": "Nach Release", "merged_at": "2026-12-08T10:00:00Z",
                       "html_url": "https://github.test/p/8"}],
            "unplanned": [issue(9, "Später")],
        }

    def test_render_progress_order_and_coverage(self):
        bounds = roadmap.parse_bounds('BOUNDS = {"zwei": 81, "eins": 79}\n')
        output = roadmap.render(self.data, bounds)
        self.assertIn("`▓▓▓░░ 3/5`", output)
        first = output.index("https://github.test/m/11")
        second = output.index("https://github.test/m/12")
        third = output.index("https://github.test/m/20")
        self.assertLess(first, second)
        self.assertLess(second, third)
        self.assertIn("**1 von 2 Paketen bei ≥ 80 %.**", output)
        self.assertIn("| `eins` | 79 % | 100 % |", output)
        self.assertIn("| `zwei` | 81 % | 100 % |", output)
        self.assertNotIn("Schon fertig", output.split("## 1.2.0")[0])

    def test_untrusted_titles_cannot_add_markup(self):
        text = roadmap.markdown_text('x <img src=a onerror=b> [link](http://evil) ![i](u) | cell `code` **b**\nnext')
        self.assertNotIn("<", text)
        self.assertNotIn("](", text)
        self.assertNotIn("\n", text)
        self.assertIn("&lt;img", text)
        self.assertIn("\\|", text)

    def test_bounds_is_parsed_not_executed(self):
        source = 'raise RuntimeError("darf nicht laufen")\nBOUNDS = {"pkg": 80}\n'
        self.assertEqual({"pkg": 80}, roadmap.parse_bounds(source))


if __name__ == "__main__":
    unittest.main()
