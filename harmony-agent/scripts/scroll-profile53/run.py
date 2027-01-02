"""Sample 24 real pointer updates per ArkUI view on the Linux Previewer."""
import asyncio
import os
from pathlib import Path
import signal
import sys
import tempfile
from scroll_cost import SCENES, LinuxMeter, paired_row, gesture, positions, report

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'ui-preview'))
from uitest import Preview, ERROR_PATTERNS


class Probe(Preview):
    meter = receipt = drawn = None

    def pump(self):
        # Discard all Previewer output, including inspector and application logs.
        for line in self.proc.stdout:
            if any(p in line for p in ERROR_PATTERNS):
                self.errors.append('ArkUI runtime error')
            if b'[JsEngine Crash]Engine Crash Info End.' in line:
                self.crashed = True
                os.killpg(self.proc.pid, signal.SIGKILL)
                break

    def pointer_reply(self, name, result):
        if name == self.pointer_pending == 'MouseMove' and self.meter:
            self.receipt = self.meter.snapshot()
        super().pointer_reply(name, result)

    async def frames_loop(self):
        async for data in self.ws:
            if not isinstance(data, bytes) or b'\xff\xd8\xff' not in data:
                continue
            self.frames += 1
            if self.drawn is not None and not self.drawn.done():
                self.drawn.set_result(self.meter.snapshot())

    async def view(self, marker):
        for _ in range(35):
            self.check()
            await self.inspect()
            nodes = self.nodes()
            if any(n['id'].startswith(marker) for n in nodes):
                return positions(nodes)
            await asyncio.sleep(.1)
        raise RuntimeError('target was not mounted')

    def check(self):
        if self.errors or self.crashed or self.proc.poll() is not None:
            raise RuntimeError('Previewer application error')

    async def sample(self, scene, marker):
        await self.start()
        await self.view(marker)
        await asyncio.sleep(1)
        first, *moves = gesture(scene)
        # Cross the native touch slop before timing. On SDK 26 the initial
        # intercepted movement may produce no image at all.
        lead = first['y'] + (-54 if scene == 'rich-history' else 54)
        await self.pointer('MousePress', {'x': first['x'], 'y': lead})
        point = first
        try:
            await self.pointer('MouseMove', first)
            await asyncio.sleep(.35)
            before = await self.view(marker)
            self.meter = LinuxMeter(self.proc.pid)
            self.meter.snapshot()  # Prime labels before sampling.
            rows = []
            for index, point in enumerate(moves):
                self.check()
                self.receipt = None
                self.drawn = asyncio.get_running_loop().create_future()
                start = self.meter.snapshot()
                await self.pointer('MouseMove', point)
                try:
                    end = await asyncio.wait_for(self.drawn, timeout=2.5)
                except asyncio.TimeoutError:
                    raise RuntimeError(f'no rendered frame after move {index}') from None
                rows.append(paired_row(index, start, self.receipt, end))
            self.check()
            await self.inspect()
            after = positions(self.nodes())
        finally:
            await self.pointer('MouseRelease', point)
        self.check()
        return report(rows, before, after)


async def main(build, destination):
    output = Path(destination)
    output.mkdir()
    with tempfile.TemporaryDirectory() as temp:
        for name, (page, marker) in SCENES.items():
            probe = Probe(build, 'pages/'+page, temp, width=411, height=896, density=160)
            try:
                result = await probe.sample(name, marker)
                (output / (name + '.tsv')).write_text(result)
                print(name, '24 frames OK', flush=True)
            finally:
                if hasattr(probe, 'proc'):
                    await probe.stop()


if __name__ == '__main__':
    asyncio.run(main(*sys.argv[1:]))
