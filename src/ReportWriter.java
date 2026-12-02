import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

public final class ReportWriter {

    private ReportWriter() {
    }

    public static void writeHtmlReport(
            Path reportPath,
            List<ImageResult> results,
            ProcessingStatistics statistics,
            long sequentialTime,
            long rawThreadTime,
            long executorTime,
            long callableTime,
            long completableFutureTime,
            int poolSize) throws IOException {

        Files.createDirectories(reportPath.getParent());

        int images = results.size() / 5;

        StringBuilder html = new StringBuilder();
        html.append("<!doctype html>\n<html lang=\"en\">\n");
        html.append("<head><meta charset=\"UTF-8\">");
        html.append("<title>Galactic Image Processor Report</title></head>\n<body>\n");
        html.append("<h1>Galactic Image Processor Report</h1>\n");

        html.append("<h2>1 General summary</h2>\n<ul>\n");
        html.append("<li>Report created: ").append(LocalDateTime.now().withNano(0)).append("</li>\n");
        html.append("<li>Source images: ").append(images).append("</li>\n");
        html.append("<li>Executions: ").append(results.size()).append("</li>\n");
        html.append("<li>Successful: ").append(statistics.getCompletedImages()).append("</li>\n");
        html.append("<li>Failed: ").append(statistics.getFailedImages()).append("</li>\n");
        html.append("<li>Pool size: ").append(poolSize).append("</li>\n");
        html.append("<li>Blur radius: ").append(ImageProcessor.BLUR_RADIUS).append("</li>\n");
        html.append("</ul>\n");

        html.append("<h2>2 Performance</h2>\n<table border=\"1\">\n");
        html.append("<tr><th>Execution mode</th><th>Workers</th>");
        html.append("<th>Total time (ms)</th><th>Speedup</th></tr>\n");
        addRow(html, "Sequential", "1", sequentialTime, sequentialTime);
        addRow(html, "Raw threads", String.valueOf(images), rawThreadTime, sequentialTime);
        addRow(html, "ExecutorService", String.valueOf(poolSize), executorTime, sequentialTime);
        addRow(html, "Callable", String.valueOf(poolSize), callableTime, sequentialTime);
        addRow(html, "CompletableFuture", "Common pool", completableFutureTime, sequentialTime);
        html.append("</table>\n");

        html.append("<h2>3 Processed images</h2>\n<table border=\"1\">\n");
        html.append("<tr><th>Mode</th><th>File</th><th>Location</th><th>Coordinates</th>");
        html.append("<th>Captured at</th><th>Description</th><th>Width</th><th>Height</th>");
        html.append("<th>Worker</th><th>Task (ms)</th><th>Status</th><th>Error</th>");
        html.append("<th>grayScale</th><th>blur</th><th>edge</th></tr>\n");

        // Iterating a synchronized list must be done inside a synchronized block.
        synchronized (results) {
            for (ImageResult result : results) {
                addImageRow(html, result, reportPath);
            }
        }
        html.append("</table>\n");

        html.append("<h2>4 Conclusion</h2>\n");
        html.append(buildConclusion(sequentialTime, rawThreadTime, executorTime,
                callableTime, completableFutureTime, poolSize));

        html.append("</body>\n</html>\n");
        Files.writeString(reportPath, html.toString(), StandardCharsets.UTF_8);
    }

    private static void addRow(StringBuilder html, String mode, String workers,
                               long totalTime, long sequentialTime) {
        double speedup = (double) sequentialTime / totalTime;
        html.append("<tr><td>").append(mode).append("</td><td>")
                .append(workers).append("</td><td>")
                .append(totalTime).append("</td><td>")
                .append(String.format(Locale.ROOT, "%.2f", speedup))
                .append("</td></tr>\n");
    }

    private static void addImageRow(StringBuilder html, ImageResult result, Path reportPath) {
        ImageMetadata m = result.metadata();
        String location = m == null ? "MISSING" : m.location();
        String coordinates = m == null ? "MISSING" : m.coordinates();
        String capturedAt = m == null ? "MISSING" : m.capturedAt();
        String description = m == null ? "MISSING" : m.description();
        String status = result.successful() ? "OK" : "FAILED";
        String error = (result.errorMessage() == null || result.errorMessage().isEmpty())
                ? "-" : result.errorMessage();

        html.append("<tr>");
        cell(html, result.executionMode());
        cell(html, result.fileName());
        cell(html, location);
        cell(html, coordinates);
        cell(html, capturedAt);
        cell(html, description);
        cell(html, String.valueOf(result.width()));
        cell(html, String.valueOf(result.height()));
        cell(html, result.threadName());
        cell(html, String.valueOf(result.elapsedMilliseconds()));
        cell(html, status);
        cell(html, error);
        html.append("<td>").append(link(result.grayScaleOutput(), "grayScale", reportPath)).append("</td>");
        html.append("<td>").append(link(result.blurOutput(), "blur", reportPath)).append("</td>");
        html.append("<td>").append(link(result.edgeOutput(), "edge", reportPath)).append("</td>");
        html.append("</tr>\n");
    }

    private static void cell(StringBuilder html, String text) {
        String safe = text == null ? "" : text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        html.append("<td>").append(safe).append("</td>");
    }

    // Relative link from the report folder; a dash if the file was not created.
    private static String link(String output, String label, Path reportPath) {
        if (output == null || output.isEmpty()) {
            return "-";
        }
        Path relative = reportPath.getParent().relativize(Path.of(output));
        String url = relative.toString().replace('\\', '/');
        return "<a href=\"" + url + "\">" + label + "</a>";
    }

    // The conclusion is built from the times measured in this run.
    private static String buildConclusion(long sequential, long raw, long executor,
                                          long callable, long completable, int poolSize) {
        String[] names = {"Raw threads", "ExecutorService", "Callable", "CompletableFuture"};
        long[] times = {raw, executor, callable, completable};

        int fastest = 0;
        for (int i = 1; i < times.length; i++) {
            if (times[i] < times[fastest]) {
                fastest = i;
            }
        }
        double bestSpeedup = (double) sequential / times[fastest];

        return "<p>The sequential run is the reference (" + sequential + " ms). "
                + "In this run the fastest concurrent mode was " + names[fastest]
                + " with " + times[fastest] + " ms, a speedup of "
                + String.format(Locale.ROOT, "%.2f", bestSpeedup) + ".</p>\n"
                + "<p>All concurrent modes process the same images with the same filters, "
                + "so their times are similar. The work is CPU bound and every image is an "
                + "independent task, so the speedup is limited by the available processors "
                + "(the fixed pools use " + poolSize + " workers), by reading and writing "
                + "files, and by the cost of creating and coordinating threads.</p>\n"
                + "<p>Raw threads create one thread per image, ExecutorService and Callable "
                + "reuse a fixed pool, and CompletableFuture uses Java's common pool, which "
                + "normally has one worker fewer than the processors. Callable and "
                + "CompletableFuture change how results are returned and chained, not how "
                + "fast the filters run, so small differences between modes are normal.</p>\n";
    }
}