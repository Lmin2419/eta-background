"""Regression tests for concurrent Linux Previewer processes."""
from concurrent.futures import ThreadPoolExecutor
import socket
import unittest
from unittest.mock import patch
from uitest import Preview, image_endpoint

class ImageEndpointTest(unittest.TestCase):
    def test_explicit_locale_is_local_and_omission_inherits_the_runner_default(self):
        with patch.object(Preview, 'locale', 'zh_TW'):
            for language in ['en_US', 'zh_CN', 'zh_TW', None]:
                screen = {} if language is None else {'locale': language}
                item = Preview('.', 'pages/FoundationPreview', '.', **screen)
                self.addCleanup(item.image_lease.close)
                self.assertEqual(item.locale, language or 'zh_TW')
                self.assertEqual(Preview.locale, 'zh_TW')
        self.assertEqual(Preview.locale, 'zh_CN')

    def test_unavailable_preview_locale_is_explicit(self):
        with self.assertRaisesRegex(ValueError, 'unsupported preview locale'):
            Preview('.', 'pages/FoundationPreview', '.', locale='invalid')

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
