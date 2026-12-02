import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

public final class ImageProcessor {

    public static final int BLUR_RADIUS = 5;   // fuerza del desenfoque

    private ImageProcessor() {
    }

    /**
     * Processes ONE complete image in the thread that calls this method:
     * reads image + metadata, applies the three filters in order, writes the
     * three PNG files and returns one ImageResult. It never creates threads.
     */
    public static ImageResult processImage(
            Path imagePath,              // qué imagen procesar
            Path modeOutputDirectory,    // carpeta del modo (sequential, executor...)
            String executionMode) {      // nombre del modo, para el informe

        long start = System.nanoTime();                             // empieza el cronómetro
        String threadName = Thread.currentThread().getName();       // qué hilo la procesa
        String fileName = imagePath.getFileName().toString();
        ImageMetadata metadata = null;
        int width = 0;
        int height = 0;

        System.out.println("[" + threadName + "] START " + fileName);

        try {
            // 1. Leer la imagen. Si no es una imagen válida, ImageIO devuelve null
            BufferedImage original = ImageIO.read(imagePath.toFile());
            if (original == null) {
                throw new IOException("Unsupported image: " + imagePath);
            }
            width = original.getWidth();
            height = original.getHeight();

            // 2. Leer los datos del .txt de esta imagen
            metadata = ImageMetadata.readForImage(imagePath);

            // 3. Los 3 filtros, uno detrás de otro (aquí está el trabajo pesado)
            BufferedImage grayscale = ImageFilters.grayscale(original);
            BufferedImage blurred = ImageFilters.blur(original, BLUR_RADIUS);
            BufferedImage edges = ImageFilters.detectEdges(original);

            // 4. Crear las carpetas de salida (una por filtro) si no existen
            Path grayScaleDirectory = modeOutputDirectory.resolve("grayScale");
            Path blurDirectory = modeOutputDirectory.resolve("blur");
            Path edgeDirectory = modeOutputDirectory.resolve("edge");
            Files.createDirectories(grayScaleDirectory);
            Files.createDirectories(blurDirectory);
            Files.createDirectories(edgeDirectory);

            // 5. Rutas de los 3 PNG de salida: foto_grayScale.png, foto_blur.png...
            // DEFENSA (saltar si ya existen): estas 4 líneas se sacan FUERA del try,
            // y justo después se pone un if con Files.exists(...) que devuelve un
            // ImageResult "Skipped" antes de procesar.
            String baseName = ImageMetadata.baseName(fileName);
            Path grayScalePath = grayScaleDirectory.resolve(baseName + "_grayScale.png");
            Path blurPath = blurDirectory.resolve(baseName + "_blur.png");
            Path edgePath = edgeDirectory.resolve(baseName + "_edge.png");

            // 6. Guardar los 3 PNG en disco
            writePng(grayscale, grayScalePath);
            writePng(blurred, blurPath);
            writePng(edges, edgePath);

            // 7. Todo bien: calcular tiempo y devolver el resultado (successful = true)
            long elapsed = elapsedMilliseconds(start);
            System.out.println("[" + threadName + "] DONE " + fileName + " " + elapsed + " ms");

            return new ImageResult(
                    executionMode, fileName, metadata, threadName,
                    width, height, elapsed, true, "",
                    grayScalePath.toString(), blurPath.toString(), edgePath.toString());

            // Falló leer o escribir: NO se lanza el error, se devuelve un resultado fallido
        } catch (IOException e) {
            long elapsed = elapsedMilliseconds(start);
            System.out.println("[" + threadName + "] FAILED " + fileName + " " + elapsed
                    + " ms: " + e.getMessage());
            return new ImageResult(
                    executionMode, fileName, metadata, threadName,
                    width, height, elapsed, false, e.getMessage(), "", "", "");

            // Alguien pidió parar el hilo (shutdownNow): se devuelve "cancelado"
        } catch (InterruptedException e) {
            // Se vuelve a marcar la interrupción para que quien controla el hilo se entere
            Thread.currentThread().interrupt();
            long elapsed = elapsedMilliseconds(start);
            System.out.println("[" + threadName + "] CANCELLED " + fileName + " " + elapsed + " ms");
            return new ImageResult(
                    executionMode, fileName, metadata, threadName,
                    width, height, elapsed, false, "Cancelled: " + e.getMessage(), "", "", "");
        }
    }

    // Guarda una imagen como PNG; si no se puede escribir, lanza error
    private static void writePng(BufferedImage image, Path target) throws IOException {
        boolean written = ImageIO.write(image, "png", target.toFile());
        if (!written) {
            throw new IOException("PNG writer not available");
        }
    }

    // Milisegundos desde "startNanos" hasta ahora
    private static long elapsedMilliseconds(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}