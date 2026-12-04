import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class StreamManagerServer
{
    public static final int CHUNK_SIZE = 64; //En MB
    public static final int PLAIN_CHUNK_BYTES = CHUNK_SIZE * 1024 * 1024; // 64 MB en claro
    public static final int OVERHEAD_PER_CHUNK = 12 + 16;         // 12B IV + 16B Tag GCM
    public static final int ENCRYPTED_CHUNK_BYTES = PLAIN_CHUNK_BYTES + OVERHEAD_PER_CHUNK;

    private static final int BUFFER_SIZE = 1024 * 1024; // 1 MB de buffer para no saturar RAM
    private static final Path STORAGE_PATH = Paths.get("servidor", "storage");

    private static final Map<String, OutputStream> streamsActivos = new ConcurrentHashMap<>();

    public record FileMeta(int totalChunks, long plainFileSize) {}

    /* SUBIDA (Inicio -> Chunk -> Final)  ------------------------------------------------------------------------------------*/

    // Inicia la subida creando servidor/storage/<uploadId>.enc y abriendo su OutputStream
    public static Path ReciveStart(String uploadId)
    {
        if (!esIdValido(uploadId))
            return null;

        try
        {
            if (streamsActivos.containsKey(uploadId))
                throw new IllegalStateException("Ya existe un stream abierto para: " + uploadId);

            Files.createDirectories(STORAGE_PATH);
            Path rutaDestino = STORAGE_PATH.resolve(uploadId + ".enc");

            OutputStream out = new BufferedOutputStream(
                Files.newOutputStream(rutaDestino, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)
            );
            streamsActivos.put(uploadId, out);
            return rutaDestino;
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerServer] Error en ReciveStart: " + e.getMessage());
            return null;
        }
    }

    // Escribe el chunk recibido (con su IV concatenado delante) en el archivo único
    public static boolean ReciveChunk(String uploadId, InputStream data)
    {
        OutputStream out = streamsActivos.get(uploadId);
        if (out == null || data == null)
            return false;

        try
        {
            synchronized (out)
            {
                data.transferTo(out);
            }
            return true;
        }
        catch (IOException e)
        {
            System.err.println("[StreamManagerServer] Error en ReciveChunk: " + e.getMessage());
            return false;
        }
    }

    public static boolean ReciveChunk(String uploadId, InputStream data, long maxBytes)
    {
        OutputStream out = streamsActivos.get(uploadId);
        if (out == null || data == null)
            return false;

        try
        {
            synchronized (out)
            {
                byte[] buffer = new byte[BUFFER_SIZE];
                long total = 0;
                int leidos;
                while ((leidos = data.read(buffer)) != -1)
                {
                    total += leidos;
                    if (total > maxBytes)
                    {
                        System.err.println("[StreamManagerServer] Bloque demasiado grande en " + uploadId);
                        return false;
                    }
                    out.write(buffer, 0, leidos);
                }
            }
            return true;
        }
        catch (IOException e)
        {
            System.err.println("[StreamManagerServer] Error en ReciveChunk: " + e.getMessage());
            return false;
        }
    }

    // Vuelca y cierra el OutputStream al finalizar la subida
    public static boolean ReciveEnd(String uploadId)
    {
        OutputStream out = streamsActivos.remove(uploadId);
        if (out == null)
            return false;

        try (out)
        {
            out.flush();
            return true;
        }
        catch (IOException e)
        {
            System.err.println("[StreamManagerServer] Error en ReciveEnd: " + e.getMessage());
            return false;
        }
    }

    // Limpia el stream y el archivo parcial si una subida se cancela o falla
    public static void AbortarSubida(String uploadId)
    {
        ReciveEnd(uploadId);
        if (esIdValido(uploadId))
        {
            BorrarArchivo(STORAGE_PATH.resolve(uploadId + ".enc").toString());
        }
    }

    /* BAJADA (Inicio -> Chunk -> Final) -------------------------------------------------------------------------------------*/

    // Fase 1 (Inicio): valida el archivo en storage y devuelve totalChunks y tamaño en claro
    public static FileMeta SendStart(Path archivoEnc)
    {
        try
        {
            if (archivoEnc == null || !Files.exists(archivoEnc))
                return null;

            long encSize = Files.size(archivoEnc);
            if (encSize <= 0)
                return new FileMeta(0, 0);

            int totalChunks = (int) Math.ceil((double) encSize / ENCRYPTED_CHUNK_BYTES);
            long plainSize = Math.max(0, encSize - ((long) totalChunks * OVERHEAD_PER_CHUNK));
            return new FileMeta(totalChunks, plainSize);
        }
        catch (IOException e)
        {
            System.err.println("[StreamManagerServer] Error en SendStart: " + e.getMessage());
            return null;
        }
    }

    // Devuelve el tamaño exacto del bloque cifrado (para Content-Length) o -1 si no existe
    public static long GetChunkSize(Path archivoEnc, int chunkNumber) throws IOException
    {
        if (archivoEnc == null || chunkNumber < 0 || !Files.exists(archivoEnc))
            return -1;

        long totalSize = Files.size(archivoEnc);
        long offset = (long) chunkNumber * ENCRYPTED_CHUNK_BYTES;
        if (offset >= totalSize)
            return -1;

        return Math.min(ENCRYPTED_CHUNK_BYTES, totalSize - offset);
    }

    // Fase 2 (Chunk): lee el bloque chunkNumber desde su offset y lo escribe en out
    public static boolean SendChunk(Path archivoEnc, int chunkNumber, OutputStream out)
    {
        try
        {
            long bytesRestantes = GetChunkSize(archivoEnc, chunkNumber);
            if (bytesRestantes <= 0 || out == null)
                return false;

            long offset = (long) chunkNumber * ENCRYPTED_CHUNK_BYTES;
            byte[] buffer = new byte[BUFFER_SIZE];

            try (RandomAccessFile raf = new RandomAccessFile(archivoEnc.toFile(), "r"))
            {
                raf.seek(offset);
                while (bytesRestantes > 0)
                {
                    int maxLeer = (int) Math.min(buffer.length, bytesRestantes);
                    int leidos = raf.read(buffer, 0, maxLeer);
                    if (leidos == -1)
                        break;

                    out.write(buffer, 0, leidos);
                    bytesRestantes -= leidos;
                }
            }
            out.flush();
            return true;
        }
        catch (IOException e)
        {
            System.err.println("[StreamManagerServer] Error en SendChunk: " + e.getMessage());
            return false;
        }
    }

    // Fase 3 (Final): verifica que el archivo sigue íntegro y devuelve sus metadatos finales (/status)
    public static FileMeta SendEnd(Path archivoEnc)
    {
        return SendStart(archivoEnc);
    }

    /* BORRADO Y VALIDACIÓN */

    public static boolean BorrarArchivo(String rutaArchivo)
    {
        if (rutaArchivo == null || rutaArchivo.isBlank())
            return false;

        try
        {
            Path base = STORAGE_PATH.toAbsolutePath().normalize();
            Path objetivo = Path.of(rutaArchivo).toAbsolutePath().normalize();
            if (!objetivo.startsWith(base))
                return false;

            return Files.deleteIfExists(objetivo);
        }
        catch (IOException e)
        {
            System.err.println("[StreamManagerServer] Error al borrar archivo: " + e.getMessage());
            return false;
        }
    }

    private static boolean esIdValido(String uploadId)
    {
        return uploadId != null && !uploadId.isBlank()
                && !uploadId.contains("..") && !uploadId.contains("/") && !uploadId.contains("\\");
    }
}