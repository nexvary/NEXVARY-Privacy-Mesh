"""Match ordered redacted Android display events to a single build's confirmed launches."""
import argparse
import csv
import json
import math
from pathlib import Path
from statistics import median


def compare(rows, events, code):
    launches = [row for row in rows if row['trial'] in ('cold', 'warm')]
    timeline = [event for event in events if event['build'] == str(code)]
    if not launches or len(timeline) != len(launches) * 2:
        raise ValueError('Missing or extra launch events')
    result = {}
    for i, row in enumerate(launches):
        first, ready = timeline[2*i:2*i+2]
        if (row['status'] != 'OBSERVED' or first['phase'] != 'Displayed'
                or ready['phase'] != 'Fully drawn' or first['ms'] != row['total_ms']
                or not 0 < int(first['ms']) <= int(ready['ms'])):
            raise ValueError(f'Unconfirmed or mismatched launch {i+1}')
        trial = result.setdefault(row['trial'], {'ttid': [], 'ttfd': []})
        trial['ttid'].append(int(first['ms']))
        trial['ttfd'].append(int(ready['ms']))
    return {kind: {phase: {'n': len(values), 'median_ms': median(values),
                           'p95_ms': sorted(values)[math.ceil(0.95*len(values))-1],
                           'within_2s': sum(value <= 2000 for value in values)}
                   for phase, values in phases.items()} for kind, phases in result.items()}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('launches', type=Path)
    parser.add_argument('events', type=Path)
    parser.add_argument('code', type=int, choices=[35, 36, 37, 38, 39])
    args = parser.parse_args()
    with args.launches.open(newline='') as rows, args.events.open(newline='') as events:
        print(json.dumps(compare(csv.DictReader(rows), csv.DictReader(events), args.code), indent=2))
