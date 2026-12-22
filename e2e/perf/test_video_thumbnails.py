# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
import unittest
from video_thumbnails import ready_after


def line(stamp, message):
    return f"{stamp:.3f}  123  456 I OrdoThumbPerf: {message}\n"


class DrawTimingTest(unittest.TestCase):
    def test_waits_for_every_visible_thumbnail(self):
        log = line(1, "action=open") + line(1.2, "waiting visible=8 memory=2 pending=1 errors=0 items=1,2")
        self.assertIsNone(ready_after(log, "action=open"))
        log += line(1.3, "ready visible=8 memory=8 pending=0 errors=0 items=1,2")
        result = ready_after(log, "action=open")
        self.assertEqual(300, result["ms"])
        self.assertEqual(8, result["memory"])

    def test_error_or_new_pending_viewport_is_not_success(self):
        log = line(1, "action=back") + line(1.1, "ready visible=8 memory=8 pending=0 errors=0 items=1,2")
        log += line(1.2, "waiting visible=8 memory=7 pending=0 errors=1 items=1,3")
        self.assertIsNone(ready_after(log, "action=back"))

    def test_ignores_previous_action_and_unrelated_logs(self):
        log = line(1, "ready visible=8 memory=8 pending=0 errors=0 items=1,2")
        log += line(2, "action=open") + "unrelated line\n"
        self.assertIsNone(ready_after(log, "action=open"))
        self.assertIsNone(ready_after(log, "action=absent"))

    def test_uses_final_viewport_draw_time(self):
        log = line(1, "action=back") + line(1.1, "ready visible=4 memory=4 pending=0 errors=0 items=3,4")
        log += line(1.5, "ready visible=8 memory=8 pending=0 errors=0 items=1,2")
        self.assertEqual(500, ready_after(log, "action=back")["ms"])
        self.assertEqual("1,2", ready_after(log, "action=back")["items"])


if __name__ == "__main__":
    unittest.main()
