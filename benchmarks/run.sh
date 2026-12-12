#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
src=../app/src/main/java/dev/roomy
rustc --edition=2021 -O -C panic=abort --crate-type staticlib walk.rs -o "$tmp/libwalk.a"
cc -O3 -shared -fPIC -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" bridge.c "$tmp/libwalk.a" -ldl -lm -pthread -o "$tmp/libbench.so"
if [[ -n "${ECJ:-}" ]]; then
    java -jar "$ECJ" -17 -proc:none -d "$tmp" Bench.java "$src"/{Walk,Tree}.java
else
    javac -d "$tmp" Bench.java "$src"/{Walk,Tree}.java
fi
python3 - "$tmp" <<'PY'
import sys,os
from pathlib import Path
for layout in ['flat','nested']:
    root=Path(sys.argv[1])/layout
    (root/'empty').mkdir(parents=True)
    (root/'loop').symlink_to(root)
    for i in range(24000):
        if i%24==0:
            d=root/'DCIM' if layout=='flat' else root/('Download' if i%48 else 'DCIM')/str(i//2400)/str(i//24)
            d.mkdir(parents=True,exist_ok=True)
        ext=['.mp4','.zip','.jpg','.apk','.bin'][i%5]
        p=d/f'item_{i:06}{ext}'
        with p.open('wb') as f:
            f.truncate(600000000 if i%37==0 else (i*733)%100000)
        os.utime(p,(1700000000,1700000000))
PY
java -Xms384m -Xmx384m -Djava.library.path="$tmp" -cp "$tmp" dev.roomy.Bench "$tmp"
