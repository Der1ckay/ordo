# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# Tests of the farm's own checks, against the real scripts (run: python3 -m unittest e2e/test_scripts.py, or
# e2e/selftest.sh): the a11y scanner on dumps with planted defects, and logcheck.py on logcat with planted violations.
import os
import re
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import importlib

a11y = importlib.import_module("a11y-scan")
import logcheck
import ui_dump

PKG = "com.beko2210.ordo"


def dump(*nodes):
    return '<?xml version="1.0"?><hierarchy>' + "".join(nodes) + "</hierarchy>"


def node(bounds, text="", desc="", clickable="true", enabled="true", pkg=PKG, children=""):
    return (f'<node class="android.view.View" package="{pkg}" text="{text}" content-desc="{desc}" '
            f'clickable="{clickable}" enabled="{enabled}" bounds="{bounds}">{children}</node>')


SCREEN = node("[0,0][1080,2424]", text="screen", clickable="false")


def scan(xml, density=160):
    with tempfile.NamedTemporaryFile("w", suffix=".xml", delete=False) as f:
        f.write(xml)
    try:
        return a11y.findings(f.name, density)
    finally:
        os.unlink(f.name)


class A11yScan(unittest.TestCase):
    def test_unlabelled_button_is_found(self):
        self.assertEqual(1, sum(l.startswith("unlabelled") for l in scan(dump(node("[0,0][100,100]")))))

    def test_small_target_is_found(self):
        self.assertTrue(any(l.startswith("small") for l in scan(dump(SCREEN, node("[100,100][140,140]", text="OK")))))

    def test_short_wide_target_is_found(self):
        self.assertTrue(any(l.startswith("small") for l in scan(dump(SCREEN, node("[100,100][400,140]", text="OK")))))

    def test_small_target_cut_off_at_the_screen_edge_is_not_found(self):
        self.assertEqual([], scan(dump(SCREEN, node("[1067,529][1080,728]", text="OK"), node("[0,2400][500,2424]", text="OK"))))

    def test_density_scales_the_target(self):
        self.assertEqual([], scan(dump(SCREEN, node("[100,100][196,196]", text="OK")), density=320))
        self.assertTrue(scan(dump(SCREEN, node("[100,100][170,170]", text="OK")), density=320))

    def test_clean_screen_is_quiet(self):
        child = node("[0,0][50,50]", text="Name", clickable="false")
        self.assertEqual([], scan(dump(node("[0,0][200,60]", children=child),
                                       node("[0,0][10,10]", enabled="false"),
                                       node("[0,0][10,10]", pkg="other.app"))))

    def test_script_fails_loudly_on_a_broken_dump(self):
        r = subprocess.run([sys.executable, os.path.join(HERE, "a11y-scan.py"), "/nonexistent", "160"],
                           capture_output=True)
        self.assertNotEqual(0, r.returncode)


STRICT = ("11-23 12:00:00.000  100  100 W StrictMode: StrictMode policy violation; ~duration=150 ms: "
          "android.os.strictmode.DiskReadViolation\n"
          "11-23 12:00:00.000  100  100 W StrictMode: \tat me.zhanghai.android.files.Foo.bar(Foo.kt:1)\n")


class LogCheck(unittest.TestCase):
    def test_violation_in_our_code_is_found(self):
        self.assertEqual(1, len(logcheck.findings(STRICT)))

    def test_violation_in_foreign_code_is_ignored(self):
        self.assertEqual([], logcheck.findings(STRICT.replace("me.zhanghai.android.files", "com.other")))

    def test_two_violations_count_twice(self):
        self.assertEqual(2, len(logcheck.findings(STRICT + STRICT)))

    def test_unfinished_heap_analysis_is_found(self):
        dump = "11-23 12:00:00.000 100 100 D LeakCanary: Dumping the heap because 1 retained object\n"
        self.assertEqual(1, len(logcheck.findings(dump)))
        self.assertTrue(logcheck.pending(dump))
        done = dump + "11-23 12:00:09.000 100 100 D LeakCanary: 0 APPLICATION LEAKS\n"
        self.assertEqual([], logcheck.findings(done))
        self.assertFalse(logcheck.pending(done))

    def test_violation_at_every_priority_is_found(self):
        for prio in "DIWE":
            self.assertEqual(1, len(logcheck.findings(STRICT.replace(" W StrictMode", f" {prio} StrictMode"))), prio)

    def test_filter_passes_debug_strictmode_and_run_fails(self):
        # StrictMode's penaltyLog writes at D; a fake logcat honours only the tag filters it is given.
        lib = os.path.join(HERE, "lib.sh")
        line = STRICT.splitlines()[0].replace(" W StrictMode", " D StrictMode")
        stack = STRICT.splitlines()[1].replace(" W StrictMode", " D StrictMode")
        script = (f'HERE={HERE}; a() {{ case "$*" in *StrictMode:D*) printf "%s\\n%s\\n" "$LINE" "$STACK";; esac; }}; '
                  f'eval "$(sed -n \'/^debug_findings()/,/^}}/p\' {lib})"; debug_findings')
        r = subprocess.run(["bash", "-c", script], capture_output=True, text=True,
                           env={**os.environ, "LINE": line, "STACK": stack})
        self.assertIn("DiskReadViolation", r.stdout)

    def test_unreadable_logcat_fails_the_run(self):
        lib = os.path.join(HERE, "lib.sh")
        script = (f'HERE={HERE}; a() {{ echo "adb: device offline"; return 1; }}; '
                  f'eval "$(sed -n \'/^debug_findings()/,/^}}/p\' {lib})"; debug_findings')
        r = subprocess.run(["bash", "-c", script], capture_output=True, text=True)
        self.assertEqual(1, r.returncode)
        self.assertIn("could not be read", r.stdout)

    def test_leak_is_found_zero_leaks_are_not(self):
        leak = "11-23 12:00:00.000 100 100 D LeakCanary: 1 APPLICATION LEAKS\n"
        self.assertEqual(1, len(logcheck.findings(leak)))
        self.assertEqual([], logcheck.findings(leak.replace("1 APPLICATION", "0 APPLICATION")))

    def test_empty_log_is_quiet(self):
        self.assertEqual([], logcheck.findings(""))

    def test_short_disk_read_or_write_is_info_only(self):
        for kind in ("DiskRead", "DiskWrite"):
            short = STRICT.replace("~duration=150 ms", "~duration=99 ms").replace("DiskRead", kind)
            self.assertEqual([], logcheck.findings(short), kind)
            self.assertEqual(1, sum(f.startswith("INFO ") for f in logcheck.report(short)), kind)

    def test_disk_read_from_100_ms_fails(self):
        self.assertEqual(1, len(logcheck.findings(STRICT.replace("~duration=150 ms", "~duration=100 ms"))))

    def test_other_violation_fails_however_short(self):
        other = STRICT.replace("~duration=150 ms", "~duration=1 ms").replace("DiskRead", "UnbufferedIo")
        self.assertEqual(1, len(logcheck.findings(other)))
        self.assertEqual(1, len(logcheck.findings(other.replace("; ~duration=1 ms:", ":"))))

    def test_finding_names_the_first_ordo_frame(self):
        self.assertIn("Foo.bar(Foo.kt:1)", logcheck.findings(STRICT)[0])


class UiDump(unittest.TestCase):
    def test_scrollable_bounds_uses_nested_container_around_anchor(self):
        xml = ('<hierarchy><node scrollable="true" bounds="[0,0][1000,700]">'
               '<node scrollable="true" bounds="[300,100][900,650]">'
               '<node resource-id="com.beko2210.ordo:id/choice_root" text="One" bounds="[320,120][880,180]"/>'
               '</node></node></hierarchy>')
        self.assertEqual((300, 100, 900, 650), ui_dump.scrollable_bounds(xml, "choice_root"))

    def test_scrollable_bounds_ignores_horizontal_strip(self):
        xml = ('<hierarchy><node scrollable="true" bounds="[0,0][1000,60]"/>'
               '<node scrollable="true" bounds="[0,80][1000,700]"/></hierarchy>')
        self.assertEqual((0, 80, 1000, 700), ui_dump.scrollable_bounds(xml))

    def test_scrollable_bounds_skips_horizontal_scroll_view(self):
        xml = ('<hierarchy><node class="androidx.core.widget.NestedScrollView" scrollable="true" '
               'bounds="[0,0][1000,2000]"><node class="android.widget.HorizontalScrollView" scrollable="true" '
               'bounds="[0,1500][1000,1626]"/></node></hierarchy>')
        self.assertEqual((0, 0, 1000, 2000), ui_dump.scrollable_bounds(xml))

    def test_sideways_scroller_is_the_smallest_one_around_the_point(self):
        xml = ('<hierarchy><node class="android.widget.HorizontalScrollView" scrollable="true" bounds="[0,0][1000,700]">'
               '<node class="android.widget.HorizontalScrollView" scrollable="true" bounds="[100,100][500,160]"/>'
               '</node></hierarchy>')
        self.assertEqual((100, 100, 500, 160), ui_dump.sideways_scroller_around(xml, 300, 130))
        self.assertEqual((0, 0, 1000, 700), ui_dump.sideways_scroller_around(xml, 800, 600))
        self.assertIsNone(ui_dump.sideways_scroller_around(xml, 1200, 600))

    def test_scrollable_bounds_skips_slider(self):
        xml = ('<hierarchy><node class="androidx.core.widget.NestedScrollView" scrollable="true" '
               'bounds="[0,0][1000,2000]"><node class="android.widget.SeekBar" scrollable="true" '
               'bounds="[100,500][226,626]"/></node></hierarchy>')
        self.assertEqual((0, 0, 1000, 2000), ui_dump.scrollable_bounds(xml))

    def test_scrollable_bounds_requires_anchor_in_container(self):
        xml = ('<hierarchy><node scrollable="true" bounds="[0,0][1000,700]">'
               '<node text="Other" bounds="[0,0][20,20]"/></node></hierarchy>')
        self.assertIsNone(ui_dump.scrollable_bounds(xml, "choice_root"))


class UiFind(unittest.TestCase):
    def has(self, target):
        with tempfile.TemporaryDirectory() as home:
            cache = os.path.join(home, ".cache", "ordo-e2e")
            os.makedirs(cache)
            with open(os.path.join(cache, "SER.xml"), "w") as f:
                f.write('<hierarchy><node index="0" text="" resource-id="x:id/row" class="v" package="p" '
                        'content-desc="1.0.4 · 58,21 MB&#10;com.example.app" checkable="false" '
                        'bounds="[0,0][100,100]"/></hierarchy>')
            env = dict(os.environ, HOME=home)
            return subprocess.run([sys.executable, os.path.join(HERE, "ui.py"), "SER", "has", target],
                                  env=env, capture_output=True).returncode == 0

    def test_one_line_of_a_multiline_description_matches(self):
        self.assertTrue(self.has("com.example.app"))

    def test_partial_line_does_not_match(self):
        self.assertFalse(self.has("com.example"))


class CrashFilter(unittest.TestCase):
    def test_only_ordo_crash_is_reported(self):
        lib = os.path.join(HERE, "lib.sh")
        foreign = "E AndroidRuntime: FATAL EXCEPTION: main\nE AndroidRuntime: Process: com.other, PID: 1\nforeign\n"
        ordo = f"E AndroidRuntime: FATAL EXCEPTION: main\nE AndroidRuntime: Process: {PKG}, PID: 2\nordo stack\n"
        script = (f'PKG={PKG}; a() {{ printf "%s" "$LOG"; }}; '
                  f'eval "$(sed -n \'/^crash_report()/,/^}}/p\' {lib})"; crash_report')
        result = subprocess.run(["bash", "-c", script], capture_output=True, text=True,
                                env={**os.environ, "LOG": foreign + ordo})
        self.assertEqual(0, result.returncode)
        self.assertNotIn("foreign", result.stdout)
        self.assertIn("ordo stack", result.stdout)


class BuildAndSurroundChecks(unittest.TestCase):
    def test_debuggable_package_flag_with_pipefail(self):
        from pathlib import Path
        helper = next(line for line in Path(HERE, "lib.sh").read_text().splitlines()
                      if line.startswith("is_debuggable()"))
        for flags, expected in [("SYSTEM DEBUGGABLE HAS_CODE", 0), ("HAS_CODE", 1),
                                ("PROFILEABLE_BY_SHELL HAS_CODE", 1)]:
            # Enough output after the match to catch grep -q closing dumpsys's pipe under pipefail.
            output = "pkgFlags=[ " + flags + " ]\n" + "other package information\n" * 10000
            result = subprocess.run(["bash", "-c", "set -o pipefail; PKG=test; a() { cat; }; " +
                                     helper + "; is_debuggable"], input=output, capture_output=True, text=True)
            self.assertEqual(expected, result.returncode, flags)

    def test_surround_texts_match_resources_and_the_effect_state(self):
        import re
        from pathlib import Path
        import xml.etree.ElementTree as ET
        script = Path(HERE, "video-sound.sh").read_text()
        helper = re.search(r"^surround_note\(\) \{.*?^\}", script, re.M | re.S).group()
        prefix = 'part() { printf "%s\n" "$NOTE" | grep -E -- "$1" >/dev/null; }; '
        for locale in ["values", "values-de"]:
            resources = {}
            for file in ["video_sound_strings.xml", "headphones_strings.xml"]:
                resources.update({item.attrib["name"]: item.text for item in
                                  ET.parse(Path(HERE).parent / "app/src/main/res" / locale / file).getroot()})
            for key in ["video_sound_surround_format", "video_sound_spatial_held_back_format",
                        "video_sound_spatial_format", "headphones_virtual_surround_format"]:
                value = resources[key].replace("%1$s", "5.1").replace("\\'", "'")
                for state in ["saved", "effects"]:
                    expected = 1 if state == "effects" and key == "video_sound_spatial_format" else 0
                    for note, code in [(value + "|surroundNote|", expected),
                                       (value + " extra|surroundNote|", 1),
                                       (value + "|wrongNote|", 1),
                                       (value.replace("5.1", "7.1") + "|surroundNote|", 1)]:
                        result = subprocess.run(["bash", "-c", prefix + helper + "; surround_note " + state],
                                                env={**os.environ, "NOTE": note}, capture_output=True, text=True)
                        self.assertEqual(code, result.returncode, (locale, key, state, note))

    def test_sound_switches_set_instead_of_toggle_saved_state(self):
        import re
        from pathlib import Path
        helper = re.search(r"^switch_set\(\) \{.*?^\}", Path(HERE, "video-sound.sh").read_text(), re.M | re.S).group()
        stubs = ('sheet_to() { return 0; }; sleep() { :; }; '
                 'ui() { case "$1" in checked) [ "$CHECKED" = 1 ];; tap) echo tap >&2;; esac; }; ')
        for checked in ["0", "1"]:
            for wanted in ["0", "1"]:
                result = subprocess.run(["bash", "-c", stubs + helper + '; switch_set label ' + wanted],
                                        env={**os.environ, "CHECKED": checked}, capture_output=True, text=True)
                self.assertEqual(0, result.returncode)
                self.assertEqual("tap\n" if checked != wanted else "", result.stderr)



# a() runs adb with < /dev/null, so anything piped or redirected into "a ..." never reaches the device (#266).
STDIN_INTO_A = re.compile(r"(?:^\s*|[;&|{]\s*|\$\(\s*)a\s[^|;&]*<(?!\s*/dev/null)|(?<!\|)\|\s*a\s")


def stdin_into_a(script):
    """Lines of a script that feed input into a(); quoted text and comments are not looked at."""
    hits = []
    for number, line in enumerate(script.splitlines(), 1):
        code = re.sub(r"'[^']*'|\"(?:[^\"\\\\]|\\\\.)*\"", "", line)
        if not code.lstrip().startswith("#") and STDIN_INTO_A.search(code):
            hits.append(number)
    return hits


class NoStdinIntoAdb(unittest.TestCase):
    def test_every_script_is_free_of_input_into_a(self):
        from pathlib import Path
        found = [f"{p.name}:{n}" for p in sorted(Path(HERE).glob("*.sh")) for n in stdin_into_a(p.read_text())]
        self.assertEqual([], found)

    def test_the_forms_that_lost_data_are_found(self):
        for line in ['a shell "run-as $PKG sh -c \'cat > $P\'" < "$tmp/p.xml"',
                     'python3 - <<\'PY\' | a shell "cat > $DIR/x.wav"',
                     'cat f | a shell "cat > x"', '    a shell "cat > x" < f', 'a shell cat <<< "x"', '[ -s f ] && a shell "cat > x" < f']:
            self.assertEqual([1], stdin_into_a(line), line)

    def test_harmless_forms_are_not_found(self):
        for line in ['a shell "wc -c < $f" | tr -d "\\r"', 'x=$(a shell cat f) < /dev/null', 'read -r W H < <(screen_size)',
                     'a() { "$ADB" -s "$S" "$@" < /dev/null; }', 'a exec-out screencap -p > "$1"', '# a shell x < y',
                     'a shell dumpsys | grep -q x', 'read -r l t r b <<<"$x"; a shell input tap 1 2']:
            self.assertEqual([], stdin_into_a(line), line)


def run_sh_lists(text):
    """The three lists of run.sh: (default, write, not_in_runner), each a list of names."""
    import re
    text = "\n".join(re.sub(r"(^|\s)#.*", "", line) for line in text.replace("\\\n", " ").split("\n"))
    default = re.findall(r'^tests="([^"]*)"', text, re.M)
    write = re.findall(r'^\[ "\$write" = 1 \] && tests="\$tests ([^"]*)"', text, re.M)
    skipped = re.findall(r'^not_in_runner="([^"]*)"', text, re.M)
    return [" ".join(found).split() for found in (default, write, skipped)]


def suites_of(directory):
    return {
        f[:-3] for f in os.listdir(directory)
        if f.endswith(".sh") and os.path.isfile(os.path.join(directory, f)) and os.access(os.path.join(directory, f), os.X_OK)
    } - {"lib", "preflight", "selftest", "run", "farm"}


class RunnerLists(unittest.TestCase):
    def test_every_suite_is_in_one_list_of_run_sh(self):
        lists = run_sh_lists(open(os.path.join(HERE, "run.sh")).read())
        listed = [name for names in lists for name in names]
        suites = suites_of(HERE)
        self.assertEqual([], sorted(suites - set(listed)), "suite in none of the lists of run.sh")
        self.assertEqual([], sorted(set(listed) - suites), "run.sh lists a suite that does not exist")
        self.assertEqual([], sorted({n for n in listed if listed.count(n) > 1}), "suite in more than one list")

    def test_reader_handles_comments_continuations_and_several_statements(self):
        text = (
            '# tests="$tests commented"\n'
            'tests="a b"  # trailing\n'
            '[ "$write" = 1 ] && tests="$tests c \\\n d"\n'
            '[ "$write" = 1 ] && tests="$tests e"\n'
            'not_in_runner="f"\n'
        )
        self.assertEqual([["a", "b"], ["c", "d", "e"], ["f"]], run_sh_lists(text))

    def test_only_executable_regular_sh_files_are_suites(self):
        with tempfile.TemporaryDirectory() as d:
            for name, mode in (("a.sh", 0o755), ("helper.sh", 0o644), ("lib.sh", 0o755)):
                with open(os.path.join(d, name), "w") as out:
                    out.write("#!/bin/bash\n")
                os.chmod(os.path.join(d, name), mode)
            os.mkdir(os.path.join(d, "dir.sh"))
            self.assertEqual({"a"}, suites_of(d))


if __name__ == "__main__":
    unittest.main()
