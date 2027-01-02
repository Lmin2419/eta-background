"""Linux Previewer CPU samples only. All output sources are fixed labels."""
import errno
import time
from dataclasses import dataclass
from pathlib import Path

FRAMES = 24
SCENES = {
    'rich-history': ('ScrollRichHistory', 'eta-chat-message-list'),
    'conversations': ('ScrollConversations', 'pang-sidebar-list'),
    'library': ('ScrollLibrary', 'library-entry-'),
    'settings': ('ScrollSettings', 'pang-appearance-theme'),
}
# Never pass a raw thread name to a report.
ROLES = {
    'Previewer': 'preview', 'ArkUI': 'arkui', 'RenderThread': 'render',
    'RSRenderThread': 'render', 'JSWorker': 'js', 'TaskWorker': 'worker', 'OS_GC_Thread': 'gc',
    **{f'ace.bg.{i}': 'ace' for i in range(1, 64)},
    **{f'SkiaExecutor-{i}': 'skia' for i in range(64)},
    **{f'llvmpipe-{i}': 'mesa' for i in range(64)},
}


def gesture(scene):
    down = scene == 'rich-history'
    y, step = (0.32, 0.018) if down else (0.72, -0.018)
    return [dict(x=int(.45*411), y=int((y+i*step)*896)) for i in range(FRAMES+1)]


def positions(nodes):
    # The text itself, IDs, images, and inspector data never leave memory.
    return tuple(round(n['rect'][1], 2) for n in nodes
                 if n['type'] == 'Text' and n['text'] and n['rect'][3] > 0)


@dataclass
class Sample:
    wall: int
    cpu: int
    threads: dict


class LinuxMeter:
    def __init__(self, pid):
        self.pid = pid
        self.labels = {}
        self.tasks = Path('/proc') / str(pid) / 'task'

    def stamp(self):
        # Linux MAKE_PROCESS_CPUCLOCK(pid, CPUCLOCK_SCHED). No driver CPU.
        return time.monotonic_ns(), time.clock_gettime_ns((~self.pid << 3) | 2)

    def snapshot(self):
        wall, cpu = self.stamp()
        threads = {}
        for task in sorted(self.tasks.iterdir(), key=lambda p: int(p.name)):
            try:
                if task not in self.labels:
                    name = (task / 'comm').read_bytes().strip().decode('ascii', 'replace')
                    label = ROLES.get(name, 'thread') + '-' + str(len(self.labels))
                    self.labels.setdefault(task, 'main' if task.name == str(self.pid) else label)
                # schedstat's first field is scheduler CPU runtime in ns.
                threads[self.labels[task]] = int((task / 'schedstat').read_bytes().split()[0])
            except OSError as error:
                if error.errno not in (errno.ENOENT, errno.ESRCH):
                    raise
        if not threads.get('main'):
            raise RuntimeError('Previewer scheduler timing unavailable')
        return Sample(wall, cpu, threads)


def frame_row(index, start, first_event, end):
    first_wall, first_cpu = first_event
    if not (start.wall <= first_wall <= end.wall and start.cpu <= first_cpu <= end.cpu):
        raise RuntimeError('invalid event timing')
    values = []
    for key in start.threads.keys() & end.threads.keys():
        elapsed = end.threads[key] - start.threads[key]
        if elapsed < 0:
            raise RuntimeError('thread clock reversed')
        if elapsed > 0:
            values.append((elapsed, key))
    if not values or end.cpu == start.cpu:
        raise RuntimeError('empty CPU sample')
    top = ' '.join(f'{key}={ns}' for ns, key in sorted(values, key=lambda p: (-p[0], p[1]))[:3])
    return (index, first_cpu-start.cpu, end.cpu-first_cpu, end.cpu-start.cpu,
            first_wall-start.wall, end.wall-first_wall, top)


def paired_row(index, start, receipt, image):
    # Command and image use separate sockets. Both are required, but receipt
    # can be queued behind a large inspector tree on the command pipe.
    if not receipt or not image:
        raise RuntimeError('missing input acknowledgement or rendered image')
    first, last, source = (receipt, image, 'ack') if receipt.wall <= image.wall else (image, receipt, 'image')
    return (*frame_row(index, start, (first.wall, first.cpu), last), source)


def report(rows, before, after):
    if not before or not after or before == after:
        raise RuntimeError('list did not move')
    if [row[0] for row in rows] != list(range(FRAMES)):
        raise RuntimeError('incomplete gesture')
    header = ('frame\ttoFirstProcessCpuNs\tbetweenEventsProcessCpuNs\tprocessCpuNs\t'
              'toFirstWallNs\tbetweenEventsWallNs\ttopThreadCpuNs\tfirstEvent\n')
    return header + ''.join('\t'.join(map(str, row))+'\n' for row in rows)
