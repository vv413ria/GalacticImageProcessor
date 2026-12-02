import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

public class Main {

    private static final Path INPUT_DIRECTORY = Path.of("input");
    private static final Path OUTPUT_DIRECTORY = Path.of("output");

    /*
     * This is the ONE result list used by the five execution modes.
     * It is synchronized because raw threads and executor workers may add
     * results at the same time. It is cleared once before the complete
     * comparison starts. Each mode adds twelve results, so after every mode
     * finishes it contains the 60 results used by the report.
     */
    private static final List<ImageResult> results =
            Collections.synchronizedList(new ArrayList<>());

    /*
     * This object summarizes all five execution modes. Its atomic counters are
     * reset once before the complete comparison starts and receive 60 updates.
     */
    private static final ProcessingStatistics statistics =
            new ProcessingStatistics();

    private static final int POOL_SIZE = Math.max(
            1,
            Runtime.getRuntime().availableProcessors()
    );

    public static void main(String[] args) {
        try {
            List<Path> imagePaths = findImages(INPUT_DIRECTORY);

            System.out.println("Images found: " + imagePaths.size());

            resetSharedData();

            long sequentialTime = runSequentially(imagePaths);
            System.out.println("Sequential processing completed in " + sequentialTime + " ms");

            long rawThreadTime = runWithRawThreads(imagePaths);
            System.out.println("Raw thread processing completed in " + rawThreadTime + " ms");

            long executorTime = runWithExecutor(imagePaths);
            System.out.println("Executor processing completed in " + executorTime + " ms");

            long callableTime = runWithCallables(imagePaths);
            System.out.println("Callable processing completed in " + callableTime + " ms");

            long completableFutureTime = runWithCompletableFutures(imagePaths);
            System.out.println("CompletableFuture processing completed in " + completableFutureTime + " ms");
            Path reportPath = OUTPUT_DIRECTORY.resolve("report").resolve("report.html");
            ReportWriter.writeHtmlReport(reportPath, results, statistics,
                    sequentialTime, rawThreadTime, executorTime,
                    callableTime, completableFutureTime, POOL_SIZE);
            System.out.println("Report written to " + reportPath);
            System.out.println("Results stored: " + results.size()
                    + " | successful: " + statistics.getCompletedImages()
                    + " | failed: " + statistics.getFailedImages()
                    + " | accumulated task time: " + statistics.getAccumulatedTaskTime() + " ms");

        } catch (IOException e) {
            System.err.println("Unable to read the input directory: "
                    + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Main thread interrupted");
        }
    }

    private static List<Path> findImages(Path directory) throws IOException {
        List<Path> images = new ArrayList<>();

        try (Stream<Path> paths = Files.list(directory)) {
            images.addAll(paths
                    .filter(Files::isRegularFile)
                    .filter(Main::isSupportedImage)
                    .sorted()
                    .toList());
        }

        for (Path image : images) {
            String baseName = ImageMetadata.baseName(image.getFileName().toString());
            Path metadata = image.resolveSibling(baseName + ".txt");
            if (!Files.isRegularFile(metadata)) {
                System.err.println("Warning: missing metadata file " + metadata);
            }
        }

        return images;
    }

    private static boolean isSupportedImage(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        return name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg");
    }

    private static long runSequentially(List<Path> images) {
        long start = System.nanoTime();
        Path outputDirectory = OUTPUT_DIRECTORY.resolve("sequential");

        for (Path image : images) {
            ImageResult result = ImageProcessor.processImage(
                    image, outputDirectory, "Sequential");
            results.add(result);
            statistics.register(result);
        }

        return (System.nanoTime() - start) / 1_000_000;
    }

    private static long runWithRawThreads(List<Path> images)
            throws InterruptedException {

        long start = System.nanoTime();
        Path outputDirectory = OUTPUT_DIRECTORY.resolve("raw_threads");


        List<Thread> threads = new ArrayList<>();
        int number = 1;

        for (Path image : images) {
            Thread worker = new Thread(() -> {
                ImageResult result = ImageProcessor.processImage(
                        image, outputDirectory, "Raw threads");
                results.add(result);
                statistics.register(result);
            }, String.format("image-worker-%02d", number));
            threads.add(worker);
            worker.start();
            number++;
        }

        for (Thread worker : threads) {
            worker.join();
        }

        return (System.nanoTime() - start) / 1_000_000;
    }

    private static long runWithExecutor(List<Path> images)
            throws InterruptedException {

        long start = System.nanoTime();
        Path outputDirectory = OUTPUT_DIRECTORY.resolve("executor");

        ExecutorService executor = Executors.newFixedThreadPool(POOL_SIZE);
        try {
            for (Path image : images) {
                executor.submit(new ImageJob(image, outputDirectory, results, statistics));
            }
            executor.shutdown();
            if (!executor.awaitTermination(30, TimeUnit.MINUTES)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }

        return (System.nanoTime() - start) / 1_000_000;
    }

    private static long runWithCallables(List<Path> images)
            throws InterruptedException {

        long start = System.nanoTime();
        Path outputDirectory = OUTPUT_DIRECTORY.resolve("callable");

        ExecutorService executor = Executors.newFixedThreadPool(POOL_SIZE);
        List<Future<ImageResult>> futures = new ArrayList<>();

        try {
            for (Path image : images) {
                futures.add(executor.submit(new ImageCallable(image, outputDirectory)));
            }
            executor.shutdown();

            for (Future<ImageResult> future : futures) {
                try {
                    ImageResult result = future.get();
                    results.add(result);
                    statistics.register(result);
                } catch (ExecutionException e) {
                    System.err.println("Task failed: " + e.getCause());
                }
            }

            if (!executor.awaitTermination(30, TimeUnit.MINUTES)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }

        return (System.nanoTime() - start) / 1_000_000;
    }

    private static long runWithCompletableFutures(List<Path> images) {

        long start = System.nanoTime();
        Path outputDirectory = OUTPUT_DIRECTORY.resolve("completable_future");

        AtomicInteger progress = new AtomicInteger();
        int total = images.size();
        List<CompletableFuture<ImageResult>> futures = new ArrayList<>();

        for (Path image : images) {
            CompletableFuture<ImageResult> future = CompletableFuture
                    .supplyAsync(() -> ImageProcessor.processImage(
                            image, outputDirectory, "CompletableFuture"))
                    .thenApply(result -> {
                        int done = progress.incrementAndGet();
                        System.out.println("Future progress " + done + "/" + total);
                        return result;
                    });
            futures.add(future);
        }

        CompletableFuture<Void> all = CompletableFuture.allOf(
                futures.toArray(CompletableFuture[]::new));
        all.join();

        for (CompletableFuture<ImageResult> future : futures) {
            ImageResult result = future.join();
            results.add(result);
            statistics.register(result);
        }

        return (System.nanoTime() - start) / 1_000_000;
    }

    private static void resetSharedData() {
        results.clear();
        statistics.reset();
    }
}
