import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class ImageProcessor {

    public static final int BLUR_RADIUS = 5;

    private ImageProcessor() {
    }

    /**
     * Processes ONE complete image in the thread that calls this method:
     * reads image + metadata, applies the three filters in order, writes the
     * three PNG files and returns one ImageResult. It never creates threads.
     */
    public static ImageResult processImage(
            Path imagePath,
            Path modeOutputDirectory,
            String executionMode) {

        long start = System.nanoTime();
        String threadName = Thread.currentThread().getName();
        String fileName = imagePath.getFileName().toString();
        ImageMetadata metadata = null;
        int width = 0;
        int height = 0;

        System.out.println("[" + threadName + "] START " + fileName);

        try {
            BufferedImage original = ImageIO.read(imagePath.toFile());
            if (original == null) {
                throw new IOException("Unsupported image: " + imagePath);
            }
            width = original.getWidth();
            height = original.getHeight();

            metadata = ImageMetadata.readForImage(imagePath);

            BufferedImage grayscale = ImageFilters.grayscale(original);
            BufferedImage blurred = ImageFilters.blur(original, BLUR_RADIUS);
            BufferedImage edges = ImageFilters.detectEdges(original);

            Path grayScaleDirectory = modeOutputDirectory.resolve("grayScale");
            Path blurDirectory = modeOutputDirectory.resolve("blur");
            Path edgeDirectory = modeOutputDirectory.resolve("edge");
            Files.createDirectories(grayScaleDirectory);
            Files.createDirectories(blurDirectory);
            Files.createDirectories(edgeDirectory);

            String baseName = ImageMetadata.baseName(fileName);
            Path grayScalePath = grayScaleDirectory.resolve(baseName + "_grayScale.png");
            Path blurPath = blurDirectory.resolve(baseName + "_blur.png");
            Path edgePath = edgeDirectory.resolve(baseName + "_edge.png");

            writePng(grayscale, grayScalePath);
            writePng(blurred, blurPath);
            writePng(edges, edgePath);

            long elapsed = elapsedMilliseconds(start);
            System.out.println("[" + threadName + "] DONE " + fileName + " " + elapsed + " ms");

            return new ImageResult(
                    executionMode, fileName, metadata, threadName,
                    width, height, elapsed, true, "",
                    grayScalePath.toString(), blurPath.toString(), edgePath.toString());

        } catch (IOException e) {
            long elapsed = elapsedMilliseconds(start);
            System.out.println("[" + threadName + "] FAILED " + fileName + " " + elapsed
                    + " ms: " + e.getMessage());
            return new ImageResult(
                    executionMode, fileName, metadata, threadName,
                    width, height, elapsed, false, e.getMessage(), "", "", "");

        } catch (InterruptedException e) {
            // Restore the interruption request so the owner of the thread can see it.
            Thread.currentThread().interrupt();
            long elapsed = elapsedMilliseconds(start);
            System.out.println("[" + threadName + "] CANCELLED " + fileName + " " + elapsed + " ms");
            return new ImageResult(
                    executionMode, fileName, metadata, threadName,
                    width, height, elapsed, false, "Cancelled: " + e.getMessage(), "", "", "");
        }
    }

    private static void writePng(BufferedImage image, Path target) throws IOException {
        boolean written = ImageIO.write(image, "png", target.toFile());
        if (!written) {
            throw new IOException("PNG writer not available");
        }
    }

    private static long elapsedMilliseconds(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
