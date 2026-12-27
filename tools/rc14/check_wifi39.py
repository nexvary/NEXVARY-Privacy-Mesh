"""Check five isolated AVD windows. Keep input PCAPs and guest logs private."""
import re
import sys
from pathlib import Path
from meshpcap import inspect


def check(folder):
    raw = (folder / 'wifi2.log').read_bytes()
    log = raw.decode('utf-16' if raw.startswith(b'\xff\xfe') else 'utf-8-sig')
    trials = re.split(r'(?m)^trial ', log)[1:]
    expected = ['idle', 'live-tor-check', 'live-tor'] + ['live-tor-check', 'live-tor']
    if len(trials) != len(expected):
        raise ValueError('Missing windows')
    for i, (trial, mode) in enumerate(zip(trials, expected), 1):
        lines = trial.splitlines()
        if lines[0] != f'{i} {mode}':
            raise ValueError('Wrong sequence')
        counts = inspect(folder / f'mesh39b-{i}.pcap')
        stats = [int(x) for x in re.findall(r'(?m)^(\d+) packets? ', trial)]
        pairs = [int(x) for x in re.findall(r'(?m)^(\d+) \d+\s*$', trial)]
        frames = counts['frames']
        if (not frames and mode != 'idle') or stats != [frames, frames, 0] or len(pairs) != 8:
            raise ValueError(f'Window {i} incomplete: {stats}, {frames} frames, {len(pairs)} counters')
        if any(counts[k] for k in ('dns', 'dot', 'plain_http', 'exposed_marker')):
            raise ValueError(f'Review window {i}')
        if pairs[1] or pairs[2] or pairs[5] or pairs[6]:
            raise ValueError(f'Review UID ports in window {i}')
        if mode == 'idle':
            if not frames:
                print('Idle capture empty. No independent baseline evidence from this window.')
            if any(pairs):
                raise ValueError('Non-idle UID')
        else:
            marker = 'verified_exit_ms=' if mode.endswith('check') else 'onion_https_ms='
            if 'MESH_LIVE_OK' not in trial or marker not in trial or 'FAIL' in trial:
                raise ValueError(f'Unverified request {i}')
            if not counts['internet_syn'] or not pairs[0]+pairs[4] or not pairs[3]+pairs[7]:
                raise ValueError(f'No new UID flow {i}')
        print(i, mode, frames, 'frames, UID SYNs:', pairs[0]+pairs[4],
              'outgoing UID packets:', pairs[3]+pairs[7])


if __name__ == '__main__':
    check(Path(sys.argv[1]))
