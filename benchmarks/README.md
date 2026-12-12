# Roomy deep scan benchmark

This is a standalone Linux experiment for Roomy 1.5. The Android build does not include this code.

## Result

Keep the existing Java scanner and the limit of four workers pending Android measurements. The current two-to-four heuristic is not a universal optimum. At four workers Rust took 44.5 ms versus Java NIO's 50.4 ms for one large directory. On the nested fixture Rust took 59.7 ms versus Java NIO's 57.3 ms. The thin per-entry JNI comparator took 52.8 and 59.6 ms respectively. More workers gave no consistent benefit. Variation across runs was often larger than the differences between four and eight workers.

See [medians and interquartile ranges](medians.md) and [all measured runs](results.csv). These are warm metadata scans on a shared Linux x86-64 overlay filesystem with a two-CPU cgroup quota, three visible processors, OpenJDK 21.0.13, a 384 MiB Java heap and rustc 1.85.1. The recorded Java build used Eclipse ECJ 3.39 targeting Java 17. Performance can change with ART, Android shared storage and its FUSE layer, available cores, thermal throttling, background activity and cache state. No Android device was attached. No cold-cache, battery or peak memory claims are implied.

## What is timed

* Java uses Roomy's Walk and Tree with Files.readAttributes and NOFOLLOW_LINKS in place of Android Os.lstat.
* Java-lstat uses the same Java traversal with one JNI call to a thin C lstat wrapper per entry. It approximates the Android API shape but does not create Android StructStat objects.
* Rust uses std::fs directory listing and symlink_metadata, a bounded number of in-flight tasks and a coordinator that passes packed batches into Java via JNI. Its timing includes encoding, crossing JNI, decoding, and building the same Java tree. This is a prototype of a native backend, not an isolated language comparison. It does not implement Android cancellation, error recovery or custom getdents64/statx optimizations. Only run it on the controlled test fixture. It aborts on unexpected filesystem errors.
* Each engine uses 1, 2, 4, 8 or 16 workers plus a coordinator, up to twice as many outstanding tasks and at most 96 entries per metadata batch. All runs include worker startup, traversal, tree construction, sorting and Review indexing. They exclude JVM startup, library loading, UI rendering, preview snapshots and post-run validation. Worker teardown differs slightly as Rust joins workers and Java requests pool shutdown.
* First batch measures time until the first file record batch is incorporated. Last batch is the last progress callback, not an exact end-of-traversal marker. Total is wall time through return of the completed tree. CPU time covers the whole JVM process, including all workers and GC, with coarse measurement resolution.
* The two fixtures each contain 24,000 sparse files. One uses one populated folder, the other 1,000 leaf directories of 24 files. Both include an empty folder and a symlink loop. File contents are never read. Before sampling, each fixture is scanned by a Java reference, followed by two untimed warm-up rounds for all configurations. Each of nine measured rounds shuffles all 30 combinations with a fixed seed. Every scan is checked against the reference for file count, paths in sorted order, sizes, modification times, directories, total bytes and skipped count. The interquartile range is descriptive, not a confidence interval.

## Reproduce

Use Linux x86-64 with a full JDK 17 or 21, JAVA_HOME pointing at that JDK, rustc 1.85 or newer, a C compiler, Python 3.9+ and a temporary filesystem supporting sparse files and symlinks. From the project root run

```sh
./benchmarks/run.sh > benchmarks/results.csv
python3 benchmarks/report.py > benchmarks/medians.md
```

The harness has no external Rust dependencies. To use Eclipse ECJ instead of javac, set ECJ to the compiler jar path. The standalone zip includes the two unmodified Roomy source files the benchmark needs.

For an Android decision, benchmark a test-only build using the actual Os.lstat backend against a hardened native prototype on identical shared-storage trees. Verify output equality before comparing medians and tail latency. Test both initial and repeated scans with live previews enabled, keeping device temperature and background load comparable. Track UI responsiveness, RSS and CPU cost alongside elapsed time.
