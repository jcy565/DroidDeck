import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).with_name("gradle-rate-limit-retry.sh")
RATE_LIMIT = "Could not GET 'https://repo.maven.apache.org/maven2/a.pom'. Received status code 429"


class GradleRateLimitRetryTest(unittest.TestCase):
    def run_case(self, first, second, expected_status, expected_calls):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            sleep = root / "sleep"
            sleep.write_text('#!/bin/sh\nprintf "%s\\n" "$*" >> "$RETRY_SLEEP"\n')
            sleep.chmod(0o755)
            count = root / "count"
            delays = root / "delays"
            env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ["PATH"], RETRY_SLEEP=str(delays))
            command = """import sys
from pathlib import Path
p = Path(sys.argv[1])
n = int(p.read_text()) if p.exists() else 0
p.write_text(str(n + 1))
i = 2 if n == 0 else 4
print(sys.argv[i], file=sys.stderr)
sys.exit(int(sys.argv[i + 1]))
"""
            result = subprocess.run(["bash", str(SCRIPT), sys.executable, "-c", command,
                                     str(count), first[0], str(first[1]), second[0], str(second[1])],
                                    env=env, capture_output=True, text=True, timeout=10)
            self.assertEqual(result.returncode, expected_status, result.stdout + result.stderr)
            self.assertEqual(int(count.read_text()), expected_calls)
            self.assertEqual(delays.read_text() if delays.exists() else "", "60\n" if expected_calls == 2 else "")
            return result

    def test_success(self):
        self.run_case(("ok", 0), ("unused", 9), 0, 1)

    def test_transient_rate_limit(self):
        self.run_case((RATE_LIMIT, 1), ("ok", 0), 0, 2)

    def test_persistent_rate_limit(self):
        self.run_case((RATE_LIMIT, 1), (RATE_LIMIT, 7), 7, 2)

    def test_compiler_error_is_not_retried(self):
        self.run_case(("Kotlin compile error", 4), ("ok", 0), 4, 1)

    def test_other_host_is_not_retried(self):
        self.run_case((RATE_LIMIT.replace("repo.maven.apache.org", "example.org"), 5), ("ok", 0), 5, 1)

    def test_missing_command(self):
        result = subprocess.run(["bash", str(SCRIPT)], capture_output=True, text=True, timeout=10)
        self.assertEqual(result.returncode, 2)

    def test_compiler_failure_after_retry_is_not_masked(self):
        self.run_case((RATE_LIMIT, 1), ("Kotlin compile error", 8), 8, 2)


if __name__ == "__main__":
    unittest.main()
