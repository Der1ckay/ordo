#!/bin/bash
# Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later
# farm: orient=once timeout=600
# The built-in FTP server (a foreground service) still answers after the device was forced into Doze. WRITES: starts the
# FTP server with anonymous login for the run, forces deep Doze with `cmd deviceidle`, lists the root over an adb
# forward, then undoes Doze, the fake battery state and the login switch. Touches no files. Over adb the connection
# does not use Wi-Fi: the check covers the process and the server socket staying alive; a real Wi-Fi client is a manual
# follow-up (the service holds a wake and Wi-Fi lock, WakeWifiLock).
. "$(dirname "$0")/lib.sh" "$@"
PORT=2121
export SERIAL ADB

cleanup() {
    a shell cmd deviceidle unforce >/dev/null 2>&1
    a shell dumpsys battery reset >/dev/null 2>&1
    a forward --remove tcp:$PORT >/dev/null 2>&1
}
trap cleanup EXIT

launch
a shell am start -W -n "$PKG/me.zhanghai.android.files.ftpserver.FtpServerActivity" >/dev/null
sleep 2
guard
check_or_abort "the FTP server screen opens" on ftpserver.FtpServerActivity
if ui has "Anonymer Login|Anonymous login"; then
    ui checked "Anonymer Login|Anonymous login" || { ui tap "Anonymer Login|Anonymous login" >/dev/null; sleep 0.5; }
fi
ui tap "Status" >/dev/null; sleep 3
guard
check_or_abort "the FTP server is running" ui has "Läuft|Running"

# Doze only starts on battery: pretend to be unplugged, then force deep idle.
a shell dumpsys battery unplug >/dev/null
a shell cmd deviceidle force-idle deep >/dev/null 2>&1 || a shell cmd deviceidle force-idle >/dev/null 2>&1
sleep 5
check "the device is in Doze" bash -c "'$ADB' -s '$SERIAL' shell cmd deviceidle get deep < /dev/null | grep -q IDLE"

a forward tcp:$PORT tcp:$PORT >/dev/null
listed=$(python3 - "$PORT" <<'PY'
import os, subprocess, sys
from ftplib import FTP

adb = os.environ.get("ADB", "adb")
serial = os.environ["SERIAL"]

class ForwardFtp(FTP):
    def makepasv(self):
        _host, data_port = super().makepasv()
        subprocess.check_call([adb, "-s", serial, "forward", "tcp:%d" % data_port, "tcp:%d" % data_port],
                              stdout=subprocess.DEVNULL)
        return "127.0.0.1", data_port

ftp = ForwardFtp()
ftp.connect("127.0.0.1", int(sys.argv[1]), timeout=15)
ftp.login()
lines = []
ftp.retrlines("LIST", lines.append)
ftp.quit()
print(len(lines))
PY
)
code=$?
check "the server answers a LIST during Doze" test "$code" = 0 -a "${listed:-0}" -gt 0
check "Ordo has not crashed" test "$(crashes)" = 0

cleanup
guard
ui tap "Status" >/dev/null; sleep 2
if ui has "Anonymer Login|Anonymous login" && ui checked "Anonymer Login|Anonymous login"; then
    ui tap "Anonymer Login|Anonymous login" >/dev/null; sleep 0.5
fi
finish
