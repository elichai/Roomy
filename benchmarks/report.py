import csv
from pathlib import Path
from statistics import median, quantiles

rows=list(csv.DictReader(Path(__file__).with_name('results.csv').open()))
assert len(rows)==630
for layout in ['flat','nested']:
    print('## '+layout.capitalize()+' layout\n')
    print('| Engine | Workers | First batch (ms) | Last batch (ms) | Total (ms) | Total IQR (ms) | CPU (ms) |')
    print('|---|---:|---:|---:|---:|---:|---:|')
    for engine in ['Java','Java-lstat','Kotlin','Kotlin-lstat','Rust']:
        for workers in ['1','2','4','6','8','12','16']:
            group=[r for r in rows if (r['layout'],r['engine'],r['workers'])==(layout,engine,workers)]
            assert sorted(int(r['round']) for r in group)==list(range(1,10))
            def values(key): return [float(r[key+'_ms']) for r in group]
            first,last,total,cpu=[median(values(k)) for k in ['first','last_batch','total','cpu']]
            lo,_,hi=quantiles(values('total'),method='inclusive')
            print(f'| {engine} | {workers} | {first:.1f} | {last:.1f} | {total:.1f} | {lo:.1f}–{hi:.1f} | {cpu:.0f} |')
    if layout == "flat": print()
