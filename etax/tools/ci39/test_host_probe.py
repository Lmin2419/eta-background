"""Host exit predicate test using a local dummy child, no Android device."""
import pathlib
import subprocess
import unittest

PROBE = pathlib.Path(__file__).with_name("host_probe.sh")
class HostProbeTest(unittest.TestCase):
    def test_alive_is_not_exit_then_dead_is_exit(self):
        completed = subprocess.run(["bash", "-c", '''
source "$1"
sleep 0.2 & child=$!
if eta_host_exited "$child"; then exit 1; fi
wait "$child"
eta_host_exited "$child"
''', "test", str(PROBE)])
        self.assertEqual(completed.returncode, 0)

    def test_invalid_pid_is_not_proof(self):
        completed = subprocess.run(["bash", "-c",
            'source "$1"; ! eta_host_exited "" && ! eta_host_exited 0 && ! eta_host_exited -1',
            "test", str(PROBE)])
        self.assertEqual(completed.returncode, 0)
if __name__ == "__main__":
    unittest.main()
