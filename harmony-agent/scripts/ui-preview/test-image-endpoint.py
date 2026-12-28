"""Regression tests for concurrent Linux Previewer processes."""
from concurrent.futures import ThreadPoolExecutor
import socket
import unittest
from uitest import Preview, image_endpoint

class ImageEndpointTest(unittest.TestCase):
    def test_same_process_previews_are_isolated(self):
        a, b = [Preview('.', 'pages/FoundationPreview', '.') for _ in range(2)]
        self.addCleanup(a.image_lease.close)
        self.addCleanup(b.image_lease.close)
        self.assertNotEqual(a.port, b.port)
        self.assertNotEqual(a.image_lease.getsockname(), b.image_lease.getsockname())

    def test_concurrent_handoff(self):
        with ThreadPoolExecutor(max_workers=8) as pool:
            leases = list(pool.map(lambda _: image_endpoint(), range(64)))
        for _, lease in leases:
            self.addCleanup(lease.close)
        self.assertEqual(len({port for port, _ in leases}), len(leases))
        for port, lease in leases:
            with socket.socket(socket.AF_UNIX, socket.SOCK_DGRAM) as other:
                with self.assertRaises(OSError):
                    other.bind(lease.getsockname())
            with socket.socket() as tcp:
                tcp.bind(('127.0.0.1', port))

if __name__ == '__main__':
    unittest.main()
