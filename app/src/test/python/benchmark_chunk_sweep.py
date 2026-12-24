"""Opt-in Linux SQLite benchmark. From the repository root, with 6 GiB free:
python3 app/src/test/python/benchmark_chunk_sweep.py [--baseline] [--batch 32]
Only synthetic rows in a new temporary database. Android JobService timing is not measured.
"""
import argparse
import glob
import hashlib
import json
import pathlib
import resource
import sqlite3
import tempfile
import threading
import time
import queue
parser = argparse.ArgumentParser()
parser.add_argument('--baseline', action='store_true')
parser.add_argument('--batch', type=int, default=32, choices=[8, 32])
args = parser.parse_args()
index_mode = '' if args.baseline else ' NOT INDEXED'
data = json.loads(pathlib.Path(glob.glob('app/schemas/*/40.json')[0]).read_text())['database']['entities']
spec = pathlib.Path('app/src/main/kotlin/io/github/mangi/eta/data/db/ChunkMaintenance.kt').read_text()
owners = {'runtime_archive_runs': 'archive_run_id', 'runtime_inflight_runs': 'run_id', 'runtime_results': 'run_id'}
assert all((f'"{k}" to "{v}"' in spec for k, v in owners.items()))
stale = ' OR '.join((f"(owner_table = '{t}' AND NOT EXISTS (SELECT 1 FROM {t} WHERE {k} = agent_text_chunks.owner_id))" for t, k in owners.items()))

def clock():
    return time.monotonic()
with tempfile.TemporaryDirectory() as d:
    p = d + '/archive.db'
    db = sqlite3.connect(p, timeout=5)
    db.execute('pragma journal_mode=WAL')
    db.execute('pragma cache_size=-2048')
    db.execute('pragma synchronous=NORMAL')
    for a in data:
        n = a['tableName']
        if n in owners or n == 'agent_text_chunks':
            db.execute(a['createSql'].replace('$' + '{TABLE_NAME}', n))
    db.execute('CREATE TABLE probe(n INTEGER PRIMARY KEY)')
    N = 5000
    chunks = 131072
    start = clock()
    expected = hashlib.sha256()
    for i in range(N):
        count = chunks // N + (i < chunks % N)
        key = str(i)
        db.execute('insert into runtime_archive_runs (archive_run_id,run_id,handoff_id,handoff_source,handoff_payload,dismiss_entry_surface,ok,content,reasoning_content,transcript_json,user_image_previews_json,created_at) values (?,?,?,?,?,?,?,?,?,?,?,?)', (key, key, key, 'demo', '', 0, 1, '@eta:chunks:v1:' + str(count) + ':' + str(count * 16384), '', '[]', '[]', i))
        for j in range(count):
            s = (key + ':' + str(j)).ljust(16384, 'x')
            if i % 5 == 0:
                expected.update(s.encode())
            db.execute('insert into agent_text_chunks values (?,?,?,?,?)', ('runtime_archive_runs', key, 'content', j, s))
        if i % 30 == 0:
            db.commit()
    db.commit()
    assert db.execute('select count(*) from runtime_archive_runs').fetchone() == (N,)
    db.execute('delete from runtime_archive_runs where created_at%5<>0')
    db.commit()
    print('created 2 GiB, 5000 archive owners, 4000 synthetic imports in', clock() - start, 's', flush=True)
    finished = threading.Event()
    errors = queue.Queue()
    probe = []

    def reader():
        db2 = sqlite3.connect(p, timeout=10)
        while not finished.is_set():
            t = clock()
            db2.execute('insert into probe default values')
            db2.execute('select archive_run_id from runtime_archive_runs where archive_run_id="0"').fetchone()
            db2.commit()
            probe.append((clock() - t) * 1000)
            time.sleep(0.02)
        db2.close()

    def probe_target():
        try:
            reader()
        except Exception as exc:
            errors.put(exc)
    th = threading.Thread(target=probe_target)
    th.start()
    position = 0
    times = []
    start = clock()
    try:
        while True:
            t = clock()
            end = db.execute(f'SELECT max(rowid) FROM (SELECT rowid FROM agent_text_chunks WHERE rowid > ? ORDER BY rowid LIMIT {args.batch})', (position,)).fetchone()[0]
            if end is None:
                break
            db.execute(f'DELETE FROM agent_text_chunks{index_mode} WHERE rowid > ? AND rowid <= ? AND (' + stale + ')', (position, end))
            db.commit()
            position = end
            times.append((clock() - t) * 1000)
            time.sleep(0.008)
    finally:
        finished.set()
        th.join()
    if not errors.empty():
        raise errors.get()
    assert probe
    print('sweep', clock() - start, 's; batches', len(times), 'max_ms', max(times), 'p99_ms', sorted(times)[int(len(times) * 0.99)])
    print('probe', len(probe), 'max_ms', max(probe), 'p99_ms', sorted(probe)[int(0.99 * len(probe))])
    actual = hashlib.sha256()
    for s, in db.execute('select content from agent_text_chunks order by rowid'):
        actual.update(s.encode())
    assert expected.digest() == actual.digest()
    assert db.execute('select count(*) from runtime_archive_runs').fetchone() == (1000,)
    print('rows', db.execute('select count(*) from agent_text_chunks').fetchone()[0], 'remaining checksum matched; free pages', db.execute('pragma freelist_count').fetchone()[0], 'page size', db.execute('pragma page_size').fetchone()[0], 'RSS KiB', resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
    assert resource.getrusage(resource.RUSAGE_SELF).ru_maxrss < 65536
    db.close()
