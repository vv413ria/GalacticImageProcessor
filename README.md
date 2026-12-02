# Galactic Image Processor

Java 21 starter project for the concurrency assignment.

1. Open this folder as a Maven project in IntelliJ IDEA.
2. Run `SingleImageDemo` first. It demonstrates the supplied filters on one image.
3. Read the assignment document.
4. Complete the `TODO` sections in the remaining classes.

The `input` folder contains twelve 1920 x 1080 PNG images and twelve UTF-8 metadata files. Every image has a TXT file with the same base filename.

Each execution mode must create exactly these filter directories when needed:

- `grayScale`
- `blur`
- `edge`

Output names must follow `originalName_grayScale.png`, `originalName_blur.png` and `originalName_edge.png`. The final report must be written to `output/report/report.html` and must include the supplied location, coordinates and capture time for every image.

`Main` supplies one synchronized `List<ImageResult>` and one `ProcessingStatistics` object. Call `resetSharedData()` only once, before the sequential execution. Do not clear or reset these objects between modes. Each execution adds twelve results, so the final list contains 60 `ImageResult` objects and the statistics summarize the same 60 executions. Every result stores its execution mode (`Sequential`, `Raw threads`, `ExecutorService`, `Callable` or `CompletableFuture`) so that `ReportWriter` can distinguish the rows.

The advanced extension adds two real processing modes. `ImageCallable` returns one `ImageResult` through a `Future<ImageResult>` and uses a fixed `ExecutorService`. The `CompletableFuture` mode follows the approach used in the notes: it calls `supplyAsync()` without passing an executor, so Java uses its common pool. It reports progress in a chained stage and waits for the complete group with `allOf()`. Students must not create or shut down an executor for this mode. `ProcessingStatistics` uses `AtomicInteger` and `AtomicLong`, and the CompletableFuture progress counter uses a local `AtomicInteger`.

No external libraries are required. The project uses only the Java standard library.

## Records used in the project

`ImageResult` and `ImageMetadata` are Java records: compact, immutable classes
intended to carry data. Create one by passing every component in the order
declared in the record, for example `new ImageMetadata(imageName, location,
coordinates, capturedAt, description)`.

Java automatically creates an accessor with the same name as each component.
Use `result.successful()`, `result.elapsedMilliseconds()` and
`result.metadata().location()`. Do not write `getSuccessful()`,
`getElapsedMilliseconds()` or `getLocation()`. Record components are final and
cannot be changed after construction; create a new record if different values
are required.

Do not use `break` or `continue` in the completed solution. Organize loop bodies with conditions, helper methods and the normal loop condition instead.

---
## Final submission – Unit 1 Practice (Parts 0 to 11)

- **Student:** Valeria Marín Ferrándiz
- **Java version:** 25 (OpenJDK 25, compiled with release 21)
- **How to run it:** open this folder as a Maven project in IntelliJ and run `Main`. It creates the `output/` folders for the five modes and the report `output/report/report.html`.
- **Implemented:** image discovery (`findImages`), `ImageProcessor.processImage`, the sequential mode, raw `Thread` workers with `join`, a synchronized result list and atomic counters, a fixed-pool `ExecutorService` (`ImageJob`), `Callable`/`Future` (`ImageCallable`), `CompletableFuture` with `supplyAsync` without an executor, `allOf` and atomic progress, and the HTML report (`ReportWriter`).
- **Implementation decisions:**
    - `BLUR_RADIUS = 5`, because the sequential run takes more than 5 seconds.
    - One image is one task: the three filters are applied in order inside the same task.
    - The fixed pools use `availableProcessors()` threads (12 on my computer).
    - `InterruptedException` is caught and the interruption flag is restored; in the executor and Callable modes `shutdownNow()` is called if `main` is interrupted.
    - `ImageCallable` does not touch the shared list or the statistics: it returns the result and `Main` stores it.
    - The `CompletableFuture` mode neither creates nor shuts down any executor.
    - No `break`/`continue`, no `Thread.sleep()` and no parallel streams.
- **Results:** at the end there are 60 `ImageResult` objects (12 per mode) and the statistics add up to 60 successful executions with 0 failures.
- **Times (ms), two runs:**

| Mode | Run 1 | Run 2 |
|---|---|---|
| Sequential | 17902 | 14200 |
| Raw threads | 4159 | 2297 |
| ExecutorService | 3298 | 2209 |
| Callable | 2787 | 2381 |
| CompletableFuture | 3835 | 3398 |

- **Output images:** they are not included because Aules limits uploads to 50 MB. They are generated in full by running `Main` (about 40 seconds). The report `output/report/report.html` is included.

## Interpretation of the results

The times change between runs because they depend on the state of the system at that moment, such as other open programs, the disk and its cache; in my case the sequential mode went from 17902 ms to 14200 ms and the raw threads mode from 4159 ms to 2297 ms. All concurrent modes are clearly faster than the sequential one, with a speedup between 4 and 6.4, because every image is an independent task and my computer has 12 processors. The speedup does not reach 12 because part of the time goes into reading and writing files and into creating and coordinating threads. The fastest mode is not always the same (Callable won the first run and the executor won the second), and the differences between them are small, so no concurrent mode is clearly better than the others. Callable and CompletableFuture do not make the filters faster: they only change how results are returned and chained, and a correctly sized executor already uses all the cores. CompletableFuture was the slowest (3398 ms) because Java's common pool uses one thread fewer than the number of processors, so 11, and image 12 has to wait for a free thread and is processed alone at the end.