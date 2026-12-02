import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

import cypher.AES;

public class StreamManagerClient
{
    static String jwtTemp;
    private static final int chunkSize = 64; //En MB

    private static OutputStream outputStream;
    private static InputStream inputStream;

    private static Path rutaEscritura;

    private static Path storagePath = Paths.get("cliente", "storage");

    //Recibe la ubicacion del archivo, el nombre con el que guardarlo y la clave aes para cifrarlo
    public static void Upload(String path, String nombreArchivo, byte[] claveAES)
    {
        double size = GetSize(path);
        int chunkCount = (int) Math.ceil(size / chunkSize);
        UpStart();
        for(int i = 0; i < chunkCount; i++)
        {
            UpChunk(GetSplitedChunk(path, i, chunkSize), claveAES, jwtTemp);
        }
        UpEnd();
    }

    public static void Download(String path, int idArchivo)
    {
        
    }

    public static void UpStart()
    {

    }
    public static void UpChunk(byte[] chunk, byte[] clave, String jwt)
    {
        byte[] iv = cypher.RandKeyGenerator.GenKey(12);
        byte[] codedChunk = AES.Encode(chunk, clave, iv);
        //TODO: Enviar al servidor
    }
    public static void UpEnd()
    {

    }

    public static boolean DownStart(Path rutaDestino)
    {
        try
        {
            if (outputStream != null)
                throw new Exception("Hay un outputStream abierto");

            // Asegura que los directorios padre existan
            if (rutaDestino.getParent() != null)
                Files.createDirectories(rutaDestino.getParent());

            rutaEscritura = rutaDestino;
            outputStream = new BufferedOutputStream(
                    Files.newOutputStream(rutaDestino, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)
            );
            return true;
        } catch(Exception e)
        {
            System.err.println("Error al iniciar la bajada del archivo. " + e);
            return false;
        }
    }
    public static boolean DownChunk(byte[] chunk)
    {
        try
        {
            if (outputStream == null)
                throw new IllegalStateException("No existe outputStream abierto.");
            
            if (chunk != null && chunk.length > 0)
                outputStream.write(chunk);
            return true;
        } catch (Exception e)
        {
            System.err.println("Error al bajar un chunk del archivo. " + e);
            return false;
        }
    }
    public static boolean DownEnd()
    {
        
        try {
            if (outputStream == null)
                throw new Exception("No existe outputStream abierto");
            outputStream.flush(); // Fuerza el volcado de cualquier byte que quede en el buffer
            outputStream.close(); // Libera el archivo en el sistema operativo
        } catch(Exception e)
        {
            System.err.println("Error al finalizar la bajada del archivo. " + e);
            return false;
        } finally
        {
            outputStream = null;
        }
        return true;
    }

    //TODO
    private static byte[] GetSplitedChunk(String path, int index, int size)
    {
        return null;
    }

    private static double GetSize(String pathString)
    {
        Path path = Path.of(pathString);
        try {
            long bytes = Files.size(path);
            return bytes / (1024.0 * 1024.0);
        } catch (IOException e) {
            System.err.println("No se pudo obtener el tamaño: " + e.getMessage());
            return -1;
        }
    }
}
