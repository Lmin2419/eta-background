"""Exercise the real curl downloader against interrupted local HTTP responses."""
import os
from pathlib import Path
import subprocess
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
import tempfile
import unittest

ARCHIVE = b'abcdefgh' * 2048
SCRIPT = Path(__file__).resolve().parents[1] / 'download-sdk.sh'


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        offset = int(self.headers.get('Range','bytes=0-')[6:-1])
        self.server.offsets.append(offset)
        if self.path == '/restart':
            offset = 0
        self.send_response(206 if offset else 200)
        self.send_header('Content-Length', str(len(ARCHIVE) - offset))
        if offset:
            self.send_header('Content-Range', f'bytes {offset}-{len(ARCHIVE)-1}/{len(ARCHIVE)}')
        self.end_headers()
        size = 2048
        if self.path == '/stall':
            size = 0
        if self.path == '/restart' and len(self.server.offsets) > 1:
            size = len(ARCHIVE)
        self.wfile.write(ARCHIVE[offset:offset+size])


class DownloadTest(unittest.TestCase):
    def download(self, path):
        with ThreadingHTTPServer(('127.0.0.1', 0), Handler) as server, tempfile.TemporaryDirectory() as folder:
            server.offsets = []
            Thread(target=server.serve_forever, daemon=True).start()
            self.addCleanup(server.shutdown)
            out = Path(folder) / 'sdk.part'
            # No network calls outside loopback. Elide only the five-second
            # backoff in this fixture, never curl or the byte comparisons.
            env = dict(os.environ, NO_PROXY='127.0.0.1', no_proxy='127.0.0.1')
            result = subprocess.run(['bash', '-c', 'sleep() { :; }; source "$0" "$@"',
                                     SCRIPT, f'http://127.0.0.1:{server.server_port}/{path}', out, '3'],
                                    env=env, capture_output=True, timeout=15)
            return result.returncode, server.offsets, out.read_bytes() if out.exists() else b''

    def test_many_interruptions_continue_at_next_byte(self):
        self.assertEqual(self.download('resume'), (0, list(range(0, len(ARCHIVE), 2048)), ARCHIVE))

    def test_mirror_without_ranges_restarts_from_zero(self):
        self.assertEqual(self.download('restart'), (0, [0, 2048, 0], ARCHIVE))

    def test_no_progress_stops_after_three_stalls(self):
        self.assertEqual(self.download('stall'), (18, [0, 0, 0], b''))


if __name__ == '__main__':
    unittest.main()
