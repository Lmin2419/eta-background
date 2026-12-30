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

    async def test_mixed_case_uses_shift_only_for_uppercase_letters_and_symbols(self):
        events = []
        self.preview.command = lambda name, args: events.append((name, args))
        await self.preview.type('AbZ:0')
        typed = [event for name, event in events if event['keyCode'] != Preview.SHIFT]
        self.assertEqual([event['keyString'] for event in typed], list('AAbbZZ::00'))
        self.assertEqual([event['keyAction'] for event in typed], [0, 1] * 5)
        self.assertEqual([event['pressedCodes'] for event in typed[::2]],
                         [[Preview.SHIFT, 2017], [2018], [Preview.SHIFT, 2042], [Preview.SHIFT, 2062], [2000]])
        shifts = [event['keyAction'] for _, event in events if event['keyCode'] == Preview.SHIFT]
        self.assertEqual(shifts, [0, 1] * 3)

    async def test_back_waits_for_its_own_dispatch_result(self):
        sent = asyncio.Queue()
        self.preview.command = lambda name, args: sent.put_nowait((name, args))
        task = asyncio.create_task(self.preview.back())
        self.assertEqual(await asyncio.wait_for(sent.get(), 2), ('BackClicked', {}))
        self.preview.pointer_reply('MouseRelease', True)
        await asyncio.sleep(0)
        self.assertFalse(task.done())
        self.preview.pointer_reply('BackClicked', True)
        await task

    async def test_rejected_back_fails_before_assertions(self):
        self.preview.command = lambda name, args: self.preview.pointer_reply(name, False)
        with self.assertRaisesRegex(RuntimeError, 'BackClicked rejected'):
            await self.preview.back()

    async def test_swipe_preserves_all_points_and_absolute_deadlines(self):
        clock = [100.0]
        def reply(name, point):
            self.events.append((name, point, clock[0]))
            clock[0] += 0.006  # time spent sending a sample and receiving its receipt
            self.preview.pointer_reply(name, True)

        async def elapse(seconds):
            clock[0] += seconds

        self.preview.command = reply
        with patch('uitest.time', monotonic=lambda: clock[0]), patch('asyncio.sleep', elapse):
            await self.preview.swipe(300, 517.65, 300, 196.35, 0.45)
        self.assertEqual([n for n, _, _ in self.events], ['MousePress'] + 12*['MouseMove'] + ['MouseRelease'])
        self.assertEqual(self.events[0][1], {'x': 300, 'y': 517})
        self.assertEqual(self.events[-1][1], {'x': 300, 'y': 196})
        for i, (_, point, tick) in enumerate(self.events[1:-1], 1):
            self.assertEqual(point, {'x': 300, 'y': int(517.65-321.3*i/12)})
            self.assertAlmostEqual(tick, 100.006+0.45*i/12)

    async def test_late_swipe_receipt_does_not_burst_remaining_moves(self):
        clock = [0.0]
        def reply(name, point):
            self.events.append((name, point, clock[0]))
            # A slow preview frame blocks command dispatch across several samples.
            if len(self.events) == 6:
                clock[0] += 0.160
            self.preview.pointer_reply(name, True)

        async def elapse(seconds):
            clock[0] += seconds

        self.preview.command = reply
        with patch('uitest.time', monotonic=lambda: clock[0]), patch('asyncio.sleep', elapse):
            await self.preview.swipe(300, 600, 300, 120, 0.48)
        self.assertEqual([n for n, _, _ in self.events], ['MousePress'] + 12*['MouseMove'] + ['MouseRelease'])
        for i, (_, point, tick) in enumerate(self.events[1:-1], 1):
            self.assertEqual(point, {'x': 300, 'y': 600 - 40*i})
            self.assertAlmostEqual(tick, 0.04*i + (0.16 if i > 5 else 0))
        self.assertEqual(self.events[-1][1], {'x': 300, 'y': 120})

    async def test_rejected_swipe_is_released_without_replay(self):
        def reply(name, point):
            self.events.append((name, point))
            self.preview.pointer_reply(name, name != 'MouseMove')
        self.preview.command = reply
        with self.assertRaisesRegex(RuntimeError, 'MouseMove rejected'):
            await self.preview.swipe(12, 30, 120, 30, 0.12)
        self.assertEqual(self.events, [('MousePress', {'x': 12, 'y': 30}),
                                       ('MouseMove', {'x': 21, 'y': 30}),
                                       ('MouseRelease', {'x': 21, 'y': 30})])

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


class InspectorReceiptTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.p = Preview('.', 'pages/FoundationPreview', '.')
        self.addCleanup(self.p.image_lease.close)

    async def test_unsolicited_page_cannot_satisfy_new_request_or_change_previous_assertion(self):
        self.p.tree = {'id': 'previous'}
        self.p.inspector_reply('{"id":"unsolicited"}')
        self.assertEqual(self.p.tree, {'id': 'previous'})
        def command(name):
            self.assertEqual(name, 'inspector')
            self.assertFalse(self.p.tree_event.is_set())
            self.p.inspector_reply('{"id":"current","$children":[{"text":"测"}]}')
        self.p.command = command
        self.assertEqual(await self.p.inspect(), {'id':'current','$children':[{'text':'测'}]})
        self.p.inspector_reply('{"id":"later"}')
        self.assertEqual(self.p.tree['id'], 'current')

    async def test_malformed_inspection_does_not_reuse_a_good_page(self):
        self.p.tree = {'id':'old'}
        self.p.command = lambda name: self.p.inspector_reply('{"id":')
        with self.assertRaisesRegex(RuntimeError, 'invalid inspector'):
            await self.p.inspect()

    async def test_complete_decoding_is_inside_the_inspector_deadline(self):
        self.p.command = lambda name: self.p.inspector_reply('{"id":"late"}')
        with patch('uitest.time.perf_counter', side_effect=[1, 3.51]):
            with self.assertRaisesRegex(RuntimeError, 'inspector did not answer'):
                await self.p.inspect()


class KeyReceiptTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.p = Preview('.', 'pages/FoundationPreview', '.')
        self.addCleanup(self.p.image_lease.close)
        self.sent = asyncio.Queue()
        class Pipe:
            def sendall(pipe, data):
                self.sent.put_nowait(data)
        self.p.clients['_commandPipe'] = Pipe()

    async def test_typing_waits_for_both_key_actions_before_next_inspection(self):
        task = asyncio.create_task(self.p.type('a'))
        for action in (0, 1):
            self.assertIn(b'"keyAction": %d' % action, await asyncio.wait_for(self.sent.get(), 1))
        self.p.key_reply(True)
        self.p.pointer_reply('MouseRelease', True)
        await asyncio.sleep(.05)
        self.assertFalse(task.done())
        self.p.key_reply(True)
        await asyncio.wait_for(task, 1)

    async def test_next_character_does_not_overtake_the_previous_release(self):
        task = asyncio.create_task(self.p.type('ab'))
        for char in (b'a', b'b'):
            for action in (0, 1):
                packet = await asyncio.wait_for(self.sent.get(), 1)
                self.assertIn(b'"keyAction": %d' % action, packet)
                self.assertIn(b'"keyString": "' + char + b'"', packet)
            self.p.key_reply(True)
            await asyncio.sleep(.06)
            self.assertTrue(self.sent.empty())
            self.assertFalse(task.done())
            self.p.key_reply(True)
        await asyncio.wait_for(task, 1)

    async def test_shift_or_caret_rejection_is_not_lost_behind_a_success(self):
        for key, count in [('End', 2), ('A', 4)]:
            task = asyncio.create_task(self.p.key(key) if key == 'End' else self.p.type(key))
            for index in range(count):
                await asyncio.wait_for(self.sent.get(), 1)
                self.p.key_reply(index != 0)
            with self.assertRaisesRegex(RuntimeError, 'KeyPress rejected'):
                await asyncio.wait_for(task, 1)


class PaintedFrameTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.p = Preview('.', 'pages/FoundationPreview', '.')
        self.addCleanup(self.p.image_lease.close)

    async def test_blank_then_visible_does_not_accept_a_stale_frame(self):
        seen = []
        async def inspect():
            seen.append('inspect')
        def ready(targets):
            seen.append(self.p.frames)
            if not self.p.frames:
                asyncio.get_running_loop().call_soon(setattr, self.p, 'frames', 1)
                return False
            return True
        self.p.targets_painted = ready
        self.p.inspect = inspect
        await self.p.wait_for_paint([{'id':'region'}], 1)
        self.assertEqual(seen, [0, 1, 'inspect', 1])

    async def test_target_lost_on_recheck_is_not_a_capture(self):
        async def inspect():
            self.p.targets_painted = lambda _: False
        self.p.targets_painted = lambda _: True
        self.p.inspect = inspect
        with self.assertRaisesRegex(AssertionError, 'no painted frame'):
            await self.p.wait_for_paint([{'id':'region'}], .1)

    async def test_no_frame_or_crash_never_passes(self):
        with self.assertRaisesRegex(AssertionError, 'no painted frame'):
            await self.p.wait_for_paint([{'id':'region'}], .1)
        self.p.crashed = True
        with self.assertRaisesRegex(AssertionError, 'crashed'):
            await self.p.wait_for_paint([{'id':'region'}], 1)


class PreviewCommandStreamTest(unittest.TestCase):
    def test_inspector_payload_split_in_utf8_and_followed_by_tap_ack(self):
        from uitest import command_frames
        prompt = '预览'.encode()
        body = b'{"command":"inspector","result":"' + b'x' * 3000000 + prompt + b'"}'
        press = b'{"command":"MousePress","result":true}'
        release = b'{"command":"MouseRelease","result":true}'
        chunks = [body[i:min(i+8192, len(body)-4)] for i in range(0, len(body)-4, 8192)]
        chunks += [body[-4:] + b'\0' + press + b'\0' + release[:7], release[7:], b'\0']
        self.assertEqual(list(command_frames(chunks)), [body, press, release])

    def test_unterminated_frame_never_counts_as_a_pointer_reply(self):
        from uitest import command_frames
        self.assertEqual(list(command_frames([b'a\0\0b', b'c\0', b'partial'])), [b'a', b'', b'bc'])


if __name__ == '__main__':
    unittest.main()
