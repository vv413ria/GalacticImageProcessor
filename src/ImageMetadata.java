import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads the supplied key=value metadata file associated with an image.
 * This class is complete and does not need to be modified.
 *
 * ImageMetadata is a record. Java generates the accessors imageName(),
 * location(), coordinates(), capturedAt() and description(). For example,
 * use metadata.location(), not metadata.getLocation().
 */
// record = ficha de 5 datos de solo lectura (se leen sin "get")
public record ImageMetadata(
        String imageName,
        String location,
        String coordinates,
        String capturedAt,
        String description) {

    // Lee el .txt de una imagen y devuelve la ficha con sus datos
    public static ImageMetadata readForImage(Path imagePath)
            throws IOException {

        // foto.png -> "foto" -> busca "foto.txt" en la misma carpeta
        String baseName = baseName(imagePath.getFileName().toString());
        Path metadataPath = imagePath.resolveSibling(baseName + ".txt");

        // Mapa (diccionario): clave -> valor. Ej: "LOCATION" -> "Saturno"
        Map<String, String> values = new HashMap<>();

        // Recorre el .txt línea a línea
        for (String line : Files.readAllLines(
                metadataPath,
                StandardCharsets.UTF_8)) {

            // Ignora líneas vacías y comentarios (los que empiezan por #)
            boolean hasData = !line.isBlank()
                    && !line.stripLeading().startsWith("#");

            if (hasData) {
                // Busca el "=" que separa clave y valor
                int separator = line.indexOf('=');
                if (separator <= 0) {
                    // Sin "=" (o sin clave): línea mal escrita -> error
                    throw new IOException(
                            "Invalid metadata line in "
                                    + metadataPath + ": " + line
                    );
                }

                // Izquierda del "=" = clave; derecha = valor
                String key = line.substring(0, separator).trim();
                String value = line.substring(separator + 1).trim();
                values.put(key, value);   // guarda en el mapa
            }
        }

        // Devuelve la ficha con los datos; required() da error si falta alguno
        return new ImageMetadata(
                required(values, "IMAGE", metadataPath),
                required(values, "LOCATION", metadataPath),
                required(values, "COORDINATES", metadataPath),
                required(values, "CAPTURED_AT", metadataPath),
                required(values, "DESCRIPTION", metadataPath)
        );
    }

    // Quita la extensión: "foto.png" -> "foto" (se usa en varias clases)
    public static String baseName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    // Saca un valor del mapa; si no existe o está vacío, lanza error
    private static String required(
            Map<String, String> values,
            String key,
            Path metadataPath) throws IOException {

        String value = values.get(key);   // get = sacar el valor de esa clave
        if (value == null || value.isBlank()) {
            throw new IOException(
                    "Missing " + key + " in " + metadataPath
            );
        }
        return value;
    }
}