# Roomy deep scan benchmark

This is a standalone Linux experiment using Roomy 2.0 Kotlin, Roomy 1.5 Java and the Rust prototype. The Android build does not include this code.

## Result

At eight workers the median flat and nested times were 46.7 and 54.6 ms for Kotlin NIO, 52.4 and 63.1 ms for Java NIO, and 46.6 and 53.6 ms for Rust. Using the thin lstat wrapper, Kotlin took 47.8 and 49.5 ms and Java took 48.9 and 62.2 ms. All 630 measured scans passed validation.

Kotlin NIO improved from 79.2 to 46.5 ms on the flat fixture going from one to four workers. Additional workers made little difference there. The nested fixture had its lowest Kotlin NIO median with 16 workers (47.1 ms), while Kotlin-lstat was essentially tied at eight and 16 (49.5 and 49.7 ms). Several interquartile ranges overlap. The whole-scan results cannot isolate coroutine launch costs. Keep the Kotlin implementation and compare 4, 8 and 16 on the target phone before changing Auto.

See [medians and interquartile ranges](medians.md) and [all measured runs](results.csv). These are warm metadata scans on a shared Linux x86-64 overlay filesystem with a two-CPU cgroup quota, three visible processors, OpenJDK 21.0.13, a 384 MiB Java heap and rustc 1.85.1. The recorded Java build used javac 21.0.13. Kotlin used 2.0.21 targeting JVM 17 with kotlinx-coroutines-core-jvm 1.9.0. Performance can change with ART, Android shared storage and its FUSE layer, available cores, thermal throttling, background activity and cache state. No Android device was attached. No cold-cache, battery or peak memory claims are implied.

## What is timed

* Kotlin and Kotlin-lstat use the app’s Walk.kt and Tree.kt with only a package change to coexist with Java. A runBlocking coordinator launches workers on the shared Dispatchers.IO pool. Kotlin uses the same NIO calls as Java. Kotlin-lstat uses the same per-entry JNI wrapper as Java-lstat. Neither backend calls Android Os.lstat on this host.
* Java uses Roomy's Walk and Tree with Files.readAttributes and NOFOLLOW_LINKS in place of Android Os.lstat.
* Java-lstat uses the same Java traversal with one JNI call to a thin C lstat wrapper per entry. It approximates the Android API shape but does not create Android StructStat objects.
* Rust uses std::fs directory listing and symlink_metadata, a bounded number of in-flight tasks and a coordinator that passes packed batches into Java via JNI. Its timing includes encoding, crossing JNI, decoding, and building the same Java tree. This is a prototype of a native backend, not an isolated language comparison. It does not implement Android cancellation, error recovery or custom getdents64/statx optimizations. Only run it on the controlled test fixture. It aborts on unexpected filesystem errors.
* Each engine uses 1, 2, 4, 6, 8, 12 or 16 workers plus a coordinator, up to twice as many outstanding tasks and at most 96 entries per metadata batch. All runs include worker startup, traversal, tree construction, sorting and Review indexing. They exclude JVM startup, library loading, UI rendering, preview snapshots and post-run validation. Worker teardown differs slightly as Rust joins workers and Java requests pool shutdown.
* First batch measures time until the first file record batch is incorporated. Last batch is the last progress callback, not an exact end-of-traversal marker. Total is wall time through return of the completed tree. CPU time covers the whole JVM process, including all workers and GC, with coarse measurement resolution.
* The two fixtures each contain 24,000 sparse files. One uses one populated folder, the other 1,000 leaf directories of 24 files. Both include an empty folder and a symlink loop. File contents are never read. Before sampling, each fixture is scanned by a Java reference, followed by two untimed warm-up rounds for all configurations. Each of nine measured rounds shuffles all 70 combinations with a fixed seed. Every scan is checked against the reference for file count, paths in sorted order, sizes, modification times, directories, total bytes and skipped count. The interquartile range is descriptive, not a confidence interval.

## Reproduce

Use Linux x86-64 with Kotlin CLI 2.0.21, a full JDK 17 or 21, JAVA_HOME pointing at that JDK, rustc 1.85 or newer, a C compiler, Python 3.9+ and a temporary filesystem supporting sparse files and symlinks. From the project root run

```sh
export COROUTINES=/path/to/kotlinx-coroutines-core-jvm-1.9.0.jar
./benchmarks/run.sh > benchmarks/results.csv
python3 benchmarks/report.py > benchmarks/medians.md
```

The harness has no external Rust dependencies. To use Eclipse ECJ instead of javac, set ECJ to the compiler jar path. Set KOTLIN_STDLIB to the kotlin-stdlib.jar path if it is outside the Kotlin CLI distribution. The benchmark zip includes both sets of scanner sources.

For an Android decision, benchmark a test-only build using the actual Os.lstat backend against a hardened native prototype on identical shared-storage trees. Verify output equality before comparing medians and tail latency. Test both initial and repeated scans with live previews enabled, keeping device temperature and background load comparable. Track UI responsiveness, RSS and CPU cost alongside elapsed time.
