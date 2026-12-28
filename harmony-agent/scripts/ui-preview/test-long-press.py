"""Previewer command ordering for a long press on a busy UI thread."""
import asyncio
import unittest
from unittest.mock import patch

from uitest import Preview


class LongPressTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.preview = Preview('.', 'pages/FoundationPreview', '.')
        self.addCleanup(self.preview.image_lease.close)
        self.events = []
        def acknowledge(name, args):
            self.events.append((name, args))
            self.preview.pointer_reply(name, True)

        self.preview.command = acknowledge
        self.node = {'rect': [80, 212, 100, 50]}
        self.point = {'x': 78, 'y': 237}

    async def test_tap_waits_for_both_receipts_without_repeating(self):
        sent = asyncio.Queue()
        self.preview.command = lambda name, point: sent.put_nowait((name, point))

        async def hold(seconds):
            self.events.append(seconds)

        with patch('asyncio.sleep', hold):
            task = asyncio.create_task(self.preview.tap(self.node, (-52, 0)))
            self.assertEqual(await asyncio.wait_for(sent.get(), 2), ('MousePress', self.point))
            self.assertEqual(self.events, [])
            self.preview.pointer_reply('MousePress', True)
            self.assertEqual(await asyncio.wait_for(sent.get(), 2), ('MouseRelease', self.point))
            self.assertEqual(self.events, [0.06])
            self.assertFalse(task.done())
            self.preview.pointer_reply('MouseRelease', True)
            await task
            self.assertTrue(sent.empty())

    async def test_rejected_tap_fails_after_one_release(self):
        def respond(name, point):
            self.events.append(name)
            self.preview.pointer_reply(name, name == 'MouseRelease')
        self.preview.command = respond
        with self.assertRaisesRegex(RuntimeError, 'MousePress rejected'):
            await self.preview.tap(self.node)
        self.assertEqual(self.events, ['MousePress', 'MouseRelease'])

    async def test_hold_begins_after_the_ui_round_trip(self):
        started = asyncio.Event()
        received = asyncio.Event()

        async def inspect():
            started.set()
            await received.wait()
            self.events.append(('inspected', None))

        async def hold(seconds):
            self.events.append(('hold', seconds))

        self.preview.inspect = inspect
        with patch('asyncio.sleep', hold):
            pending = asyncio.create_task(self.preview.long_press(self.node, 1.25, (-52, 0)))
            await asyncio.wait_for(started.wait(), timeout=2)
            self.assertEqual(self.events, [('MousePress', self.point)])
            received.set()
            await pending
        self.assertEqual(self.events, [('MousePress', self.point), ('inspected', None),
                                       ('hold', 1.25), ('MouseRelease', self.point)])

    async def test_unrelated_notifications_cannot_start_a_hold(self):
        sent = asyncio.Event()

        def command(name, args):
            self.events.append((name, args))
            sent.set()

        self.preview.command = command
        task = asyncio.create_task(self.preview.pointer('MousePress', self.point))
        await asyncio.wait_for(sent.wait(), timeout=2)
        self.preview.tree_event.set()
        self.preview.pointer_reply('MouseRelease', True)
        self.assertFalse(self.preview.pointer_event.is_set())
        self.preview.pointer_reply('MousePress', True)
        await task

    async def test_rejection_and_missing_receipt_both_fail(self):
        self.preview.command = lambda name, args: self.preview.pointer_reply(name, False)
        with self.assertRaisesRegex(RuntimeError, 'MousePress rejected'):
            await self.preview.pointer('MousePress', self.point)
        self.preview.command = lambda name, args: None
        with patch.object(self.preview.pointer_event, 'wait', return_value=False):
            with self.assertRaisesRegex(RuntimeError, 'MousePress did not answer'):
                await self.preview.pointer('MousePress', self.point)

    async def test_failed_acknowledgement_releases_and_fails(self):
        async def inspect():
            raise RuntimeError('inspector did not answer')

        self.preview.inspect = inspect
        with self.assertRaisesRegex(RuntimeError, 'inspector did not answer'):
            await self.preview.long_press(self.node, 1, (-52, 0))
        self.assertEqual(self.events, [('MousePress', self.point), ('MouseRelease', self.point)])


if __name__ == '__main__':
    unittest.main()
