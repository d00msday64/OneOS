#!/usr/bin/env python3
"""return_to_oneui.sh takes a guest app's stage mounts off with /data last.

nsenter runs busybox from /data/adb inside the app's mount namespace: once /data is gone, nothing else can be
unmounted there. A Tab S8 Ultra kept 4 of 68 (all in /apex) in apps that did not die, and the return rebooted.
"""
import pathlib
import re
import subprocess
import tempfile
import unittest

SRC = (pathlib.Path(__file__).resolve().parent.parent / 'switcher/assets/return_to_oneui.sh').read_text()
LINE = re.search(r'^    mps=\$\(.*?\)\n(?=    \[ -n "\$mps" \])', SRC, re.M | re.S).group(0)
STAGE = '/data/local/tmp/oneos'


def order(mounts):
    with tempfile.TemporaryDirectory() as t:
        bb = pathlib.Path(t, 'bb')
        bb.write_text('#!/bin/sh\nexec "$@"\n')
        bb.chmod(0o755)
        pathlib.Path(t, 'mountinfo').write_text(
            ''.join(f'{i} 1 254:58 {src} {mp} rw - f2fs /dev/x rw\n' for i, (src, mp) in enumerate(mounts)))
        out = subprocess.run(['sh', '-c', LINE + 'printf "%s\\n" $mps'], text=True, capture_output=True, check=True,
                             env={'PATH': '/usr/bin:/bin', 'BB': str(bb), 'S': STAGE, 'p': t})
        return out.stdout.split()


class Order(unittest.TestCase):
    def test_data_goes_last_and_children_before_parents(self):
        src = '/local/tmp/oneos/x'
        got = order([('/', '/'), (src, '/data'), (src, '/data/adb'), (src, '/apex/com.android.bt/javalib/a.jar'),
                     (src, '/vendor/etc'), (src, '/vendor/etc/a.xml'), (src, '/database'), ('/other', '/mnt/x')])
        self.assertEqual(['/vendor/etc/a.xml', '/vendor/etc', '/database', '/apex/com.android.bt/javalib/a.jar',
                          '/data/adb', '/data'], got)

    def test_the_stage_itself_is_still_found(self):
        self.assertEqual([STAGE + '/rootfs/sys', STAGE + '/rootfs'],
                         order([('/', STAGE + '/rootfs'), ('/', STAGE + '/rootfs/sys'), ('/', '/sys')]))

    def test_nothing_to_do(self):
        self.assertEqual([], order([('/', '/'), ('/', '/data')]))


if __name__ == '__main__':
    unittest.main()
