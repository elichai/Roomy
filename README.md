# Roomy 1.3

Native Java storage explorer for Android 11 and later. The APK is a locally signed test build. The project uses only Android platform APIs and requests no internet permission.

<img src="screenshots/review.png" width="260" alt="Review files"> <img src="screenshots/map.png" width="260" alt="Folder map"> <img src="screenshots/files.png" width="260" alt="Largest files">

## Review files

Review ranks groups by size using the completed scan. Each nonempty file appears at most once. APK installers take priority, then downloads last modified at least 90 days ago, then videos of at least 500 MB and other files of at least 500 MB. These totals show files worth inspecting. Only you can decide which ones to delete. App caches are shown separately.

## First scan

1. Grant Roomy **All files access** and return to the app. This broad permission allows reading and changing shared files. Roomy needs it for arbitrary file types, directory traversal and user-confirmed deletion.
2. Tap a colored area or a folder row to drill down. Tap **Up** to return one level or **Map** to return to the root. The size of each tile represents its share of the current directory. **Other** jumps to the remaining entries.
3. **Large files** ranks files across all scanned folders. Narrow the results to common video extensions, the Download folder, or files last modified over 365 days ago. Age alone does not establish that a file is safe to remove.
4. Tap a file in either scan mode and choose **Open** to launch a compatible installed viewer. Android grants temporary read access to that file via a private content provider. Copy path copies the full path including the filename. **Deletion is permanent** and requires a second confirmation. Roomy checks the canonical path, file type, size and modification time before deleting. There is no bulk or folder deletion.
5. In **Apps**, grant usage access separately to compare installed apps by total or cache size. Tap a row to see the breakdown and open Android app settings. Review the difference between clearing cache and clearing data before making changes.

## Background and live results

Scans continue when you switch apps through a foreground service. Allow notifications on Android 13+ for the notification controls. Tap Stop in a tab to cancel its job or Stop scans in the notification to cancel both. Android may delay the notification or stop the process. Scans and completed results are in memory only. They survive an Activity restart but not a process restart.

The map previews top-level items while the scan runs. Large files and Apps show the largest 100 items found so far. Partial results update about every 600 ms as batches arrive. You can open files and copy paths while scanning. Deletion and folder drill-down become available after the scan finishes. A cancelled refresh returns to the previous complete result if one exists.

## How scanning works

- Quick scan streams a single MediaStore.Files query on primary shared storage. Android batches cursor rows. No per-file filesystem calls are needed to populate the map. The index can lag behind filesystem changes and excludes pending, trashed and untyped entries.
- Deep scan replaces that result with an iterative directory walk using one listing per readable folder and one lstat per entry. It shares batches of up to 96 names between two to four workers, with at most two outstanding batches per worker on average. Directory listing and metadata reads can overlap, even for files in a single large directory. A single coordinator merges the batches. Android provides no public bulk lstat call, so this still reads metadata once per entry. It avoids following symbolic links and includes readable hidden files. It may show trash or files Android excludes from its index. Use refresh after external changes.
- Files are stored as a tree in memory with parent references and sorted lists. Scan, sort and file filter preparation happen on a worker. Extremely large trees can exhaust available heap. The displayed scan timer includes tree construction and sorting. Stop cancels cooperatively between batches and periodically inside batches. A blocking filesystem call may take longer to return.
- App sizes use StorageStatsManager once per unique UID, on demand. Android reports cache inside data. Shared UID totals appear under one representative package. Package visibility and usage access are sensitive permissions. This is intended for local sideloading. Play distribution would require reviewing restricted permission policies.
- Internal capacity uses StatFs on the data partition. The map shows logical file sizes on primary shared storage only. Android may hide private directories and other apps' data even during deep scans. Removable volumes are excluded. App measurements may overlap shared files, and filesystem allocation differs from logical sizes. Do not add the map and app totals together.

## Build and test

Open the project in Android Studio with JDK 17, Android SDK 35 and Gradle 8.9, or run `gradle :app:assembleDebug` with that toolchain. The debug APK will be in `app/build/outputs/apk/debug/`. Your own build has a different signing key from the supplied APK. Uninstall the test build before installing a differently signed build.

Run the plain JVM tests from this directory with a JDK.

```sh
mkdir -p build/tests
javac -d build/tests app/src/main/java/dev/roomy/{Tree,Preview,Walk}.java tests/{Tree,Walk}Test.java
java -Xmx96m -cp build/tests dev.roomy.TreeTest
java -Xmx96m -cp build/tests dev.roomy.WalkTest
```

Use Bash for the brace expansion above. These tests cover tree totals, partitions, a 6,000-file temporary directory, symlinks, cancellation, snapshots and concurrent traversal with a Java NIO metadata reader. They do not measure Android storage or permission behavior. For device comparisons, time repeated quick and deep scans separately on the same files and compare counts alongside elapsed times.


## Screenshot QA

Run the Screenshots JUnit class from Android Studio or use `gradle :app:testDebugUnitTest --tests dev.roomy.Screenshots`. The tests render the actual Activity content using Robolectric 4.14.1 with native graphics, Android 14 and a 390 × 844 dp viewport. The screenshots directory is relative to the test working directory. All capacity, file and app data and the on-screen times are fixtures. The tests also exercise the foreground service stop action and ensure live updates reuse the list. Device testing is still needed for Android storage latency, permission screens, notification display and OS background restrictions.
