#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
src=baseline
: "${COROUTINES:?Set COROUTINES to kotlinx-coroutines-core-jvm-1.9.0.jar}"
if [[ -z "${KOTLIN_STDLIB:-}" ]]; then
    KOTLIN_STDLIB="$(dirname "$(readlink -f "$(command -v kotlinc)")")/../lib/kotlin-stdlib.jar"
fi
cp="$tmp:$COROUTINES:$KOTLIN_STDLIB"
# Only relocate the package so the archived Java classes can coexist in this JVM.
for file in Walk Tree; do
    sed 's/^package dev.roomy$/package dev.roomy.current/' "../app/src/main/kotlin/dev/roomy/$file.kt" > "$tmp/$file.kt"
done
kotlinc -jvm-target 17 -cp "$cp" -d "$tmp" KotlinBench.kt "$tmp"/{Walk,Tree}.kt
rustc --edition=2021 -O -C panic=abort --crate-type staticlib walk.rs -o "$tmp/libwalk.a"
cc -O3 -shared -fPIC -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" bridge.c "$tmp/libwalk.a" -ldl -lm -pthread -o "$tmp/libbench.so"
if [[ -n "${ECJ:-}" ]]; then
    java -jar "$ECJ" -17 -proc:none -cp "$cp" -d "$tmp" Bench.java "$src"/{Walk,Tree}.java
else
    javac -cp "$cp" -d "$tmp" Bench.java "$src"/{Walk,Tree}.java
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
java -Xms384m -Xmx384m -Djava.library.path="$tmp" -cp "$cp" dev.roomy.Bench "$tmp"
