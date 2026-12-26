#!/usr/bin/env python3
"""return_to_oneui.sh and guest apps that outlive the kill loop (Tab S8 Ultra, 2026-12-20).

Samsung's framework freezes apps in a cgroup v1 freezer; a process frozen there dies on SIGKILL only once it is let
go, so it is moved out first. Runs the script's own lines against a made-up /proc, with kill as a function.
"""
import pathlib
import subprocess
import tempfile
import unittest

SRC = (pathlib.Path(__file__).resolve().parent.parent / 'switcher/assets/return_to_oneui.sh').read_text()


def cut(a, b):
    i = SRC.index(a)
    return SRC[i:SRC.index(b, i)]


UNFREEZE = cut('V1_FREEZER=', 'if [ -n "$GUEST_NS" ]')
LOOP = cut('if [ -n "$GUEST_NS" ] && [ "$GUEST_NS" != "$HOST_NS" ]; then\n    # Repeated', 'echo "Kill loop finished')
KILL_NS = UNFREEZE + cut('kill_ns() {', '# Guest processes that outlived')
STUCK = cut('guest_left() {', 'seen=" "\n')
CHECK = cut('stage_left() {', "# Nor anything on One UI's own partitions")
PRE = r'''
say() { echo "SAY $*"; }
failsafe() { echo "FAILSAFE $*"; exit 0; }
sleep() { :; }
timeout() { echo "RUN $*"; }
# A process dies on SIGKILL unless it is frozen and was not let go, or never does (stuck).
kill() {
    command echo "$2" >> "$T/killed"
    d="$T/proc/$2"
    [ -f "$d/stuck" ] && return 0
    [ -f "$d/frozen" ] && [ "$(cat "$T/freezer/cgroup.procs")" != "$2" ] && return 0
    rm -rf "$d"
}
# Upstream's ns_pids (0.5.79) parses "busybox ls -l /proc/*/ns/mnt"; here the same answer from the fake /proc.
ns_pids() { for q in $T/proc/[0-9]*; do [ "$(readlink "$q/ns/mnt")" = "$1" ] && echo "${q##*/}"; done; return 0; }
I_NS=mnt:1; B_NS=mnt:2; SELF_NS=mnt:1; GUEST_MM=7:99; S=/data/local/tmp/oneos
'''


class Stuck(unittest.TestCase):
    def run_it(self, procs, code, v1=True):
        with tempfile.TemporaryDirectory() as t:
            t = pathlib.Path(t)
            (t / 'bb').write_text('#!/bin/sh\nexec "$@"\n')
            (t / 'bb').chmod(0o755)
            (t / 'freezer').mkdir()
            (t / 'freezer/cgroup.procs').write_text('')
            (t / 'proc').mkdir()
            (t / 'proc/mounts').write_text(f'none /sys/fs/cgroup cgroup2 rw 0 0\nnone /dev/cpuset cgroup rw,cpuset 0 0\n'
                                           + (f'none {t}/freezer cgroup rw,relatime,freezer 0 0\n' if v1 else ''))
            for pid, (ns, root, stage, *marks) in procs.items():
                d = t / 'proc' / str(pid)
                (d / 'ns').mkdir(parents=True)
                (d / 'ns/mnt').symlink_to(ns)
                (d / 'comm').write_text(f'app{pid}\n')
                (d / 'status').write_text('State:\tD (disk sleep)\n')
                (d / 'cgroup').write_text('5:freezer:/frozen\n0::/uid_1\n')
                (d / 'task/1').mkdir(parents=True)
                (d / 'task/1/status').write_text('State:\tD (disk sleep)\n')
                (d / 'task/1/stack').write_text('[<0>] __switch_to+0x1/0x2\n[<0>] __refrigerator+0x1/0x2\n')
                (d / 'mountinfo').write_text(
                    f'1 0 {root} / / rw - ext4 /dev/r ro\n' +
                    ('2 1 254:58 /local/tmp/oneos/data/a.apk /system/a.apk rw - f2fs /dev/d rw\n' if stage else ''))
                for m in marks:
                    (d / m).write_text('')
            code = (PRE + code + '\necho END\n').replace('/proc/', f'{t}/proc/').replace('$T' + f'{t}/proc/', '$T/proc/')
            code = code.replace('/sys/fs/', f'{t}/sys/fs/').replace('$T' + f'{t}/sys/fs/', '$T/sys/fs/')
            # The sed that takes the pid from a "/proc/<pid>/mountinfo" line.
            r = subprocess.run(['sh', '-c', code], text=True, capture_output=True,
                               env={'PATH': '/usr/bin:/bin', 'BB': str(t / 'bb'), 'T': str(t)}, timeout=60)
            self.assertEqual('', r.stderr)
            killed = (t / 'killed').read_text().split() if (t / 'killed').exists() else []
            return r.stdout.replace(str(t), ''), set(killed), (t / 'freezer/cgroup.procs').read_text().strip()

    def test_the_kill_loop_lets_a_frozen_app_go_first(self):
        procs = {10: ('mnt:1', '8:1', False), 20: ('mnt:5', '7:99', True, 'frozen'), 30: ('mnt:6', '8:1', False, 'frozen')}
        out, killed, freed = self.run_it(procs, 'GUEST_NS=mnt:4; HOST_NS=mnt:1; GUEST_DEV=1\n' + UNFREEZE + LOOP + KILL_NS + STUCK + CHECK)
        self.assertEqual(({'20'}, '20'), (killed, freed))
        self.assertNotIn('guest process left', out)
        self.assertNotIn('FAILSAFE', out)
        self.assertIn('END', out)

    def test_without_a_v1_freezer(self):
        out, killed, freed = self.run_it({20: ('mnt:5', '7:99', True)}, KILL_NS + STUCK + CHECK, v1=False)
        self.assertEqual(({'20'}, ''), (killed, freed))
        self.assertIn('END', out)

    def test_a_frozen_app_is_let_go_and_goes(self):
        out, killed, freed = self.run_it({10: ('mnt:1', '8:1', False), 20: ('mnt:5', '7:99', True, 'frozen'),
                                          30: ('mnt:6', '8:1', False)}, KILL_NS + STUCK + CHECK)
        self.assertEqual('20', freed)
        self.assertEqual({'20'}, killed)
        self.assertIn('guest process left after the kill loop: 20 app20 state D freezer /frozen', out)
        self.assertIn('__refrigerator', out)
        self.assertIn('guest processes still there: none', out)
        self.assertNotIn('FAILSAFE', out)
        self.assertIn('END', out)

    def test_nothing_left_touches_nothing(self):
        out, killed, freed = self.run_it({10: ('mnt:1', '8:1', False), 30: ('mnt:6', '8:1', False)},
                                         KILL_NS + STUCK + CHECK)
        self.assertEqual(('END\n', set(), ''), (out, killed, freed))

    def test_one_that_never_goes_still_reboots(self):
        out, _, _ = self.run_it({20: ('mnt:5', '7:99', True, 'stuck')}, KILL_NS + STUCK + CHECK)
        self.assertIn('guest processes still there: 20', out)
        self.assertIn('FAILSAFE stage still mounted: /proc/20/mountinfo:2', out)
        self.assertNotIn('END', out)

    def test_a_holder_in_its_own_namespace_is_killed_but_never_inits(self):
        out, killed, _ = self.run_it({40: ('mnt:8', '8:1', True)}, KILL_NS + STUCK + CHECK)
        self.assertEqual({'40'}, killed)
        self.assertNotIn('FAILSAFE', out)
        out, killed, _ = self.run_it({41: ('mnt:1', '8:1', True), 42: ('mnt:2', '8:1', True)}, KILL_NS + STUCK + CHECK)
        self.assertEqual(set(), killed)
        self.assertIn('FAILSAFE', out)


if __name__ == '__main__':
    unittest.main()
