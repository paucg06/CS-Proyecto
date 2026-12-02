package service;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.Base64;

import org.json.JSONObject;

import cypher.AES;
import cypher.RSA;
import cypher.RandKeyGenerator;

public class StreamManagerClient
{
    private static final int CHUNK_SIZE_BYTES = 64 * 1024 * 1024;
    private static final int IV_LENGTH = 12;
    private static final Path STORAGE_PATH = Paths.get("cliente", "storage");

    private static OutputStream outputStream;

    /* SUBIDA (Inicio -> Chunk -> Final) ------------------------------------------------------------------------------------*/

    // Sube un archivo cifrándolo por bloques con AES-GCM y protegiendo la clave AES con la clave pública RSA
    // Devuelve el fileId asignado por el servidor, o null si falla
    public static String Upload(Path rutaArchivo, String nombreArchivo)
    {
        try
        {
            if (rutaArchivo == null || !Files.isRegularFile(rutaArchivo))
                throw new IllegalArgumentException("El archivo no existe o no es válido");

            PublicKey publicKey = SessionManager.getPublicKey();
            if (publicKey == null)
                throw new IllegalStateException("No hay clave pública activa en SessionManager");

            if (nombreArchivo == null || nombreArchivo.isBlank())
                nombreArchivo = rutaArchivo.getFileName().toString();

            long fileSize = Files.size(rutaArchivo);
            int totalChunks = Math.max(1, (int) Math.ceil((double) fileSize / CHUNK_SIZE_BYTES));
            byte[] claveAES = RandKeyGenerator.GenKey(16);

            String uploadId = UpStart(nombreArchivo, fileSize, totalChunks, claveAES, publicKey);
            if (uploadId == null)
                return null;

            try (InputStream in = Files.newInputStream(rutaArchivo))
            {
                for (int i = 0; i < totalChunks; i++)
                {
                    byte[] plainChunk = in.readNBytes(CHUNK_SIZE_BYTES);
                    if (!UpChunk(uploadId, i, plainChunk, claveAES))
                        return null;
                }
            }

            return UpEnd(uploadId);
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en Upload: " + e.getMessage());
            return null;
        }
    }

    public static String UpStart(String nombreArchivo, long fileSize, int totalChunks, byte[] claveAES, PublicKey publicKey)
    {
        try
        {
            byte[] aesCifrada = RSA.Encode(claveAES, publicKey);
            String aesKeyB64 = Base64.getEncoder().encodeToString(aesCifrada);

            String resp = ApiClient.InitiateUpload(nombreArchivo, fileSize, aesKeyB64, totalChunks);
            JSONObject json = new JSONObject(resp);
            if (!json.optBoolean("ok", false))
                return null;

            return json.getString("uploadId");
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en UpStart: " + e.getMessage());
            return null;
        }
    }

    public static boolean UpChunk(String uploadId, int chunkNumber, byte[] plainChunk, byte[] claveAES)
    {
        try
        {
            byte[] iv = RandKeyGenerator.GenKey(IV_LENGTH);
            byte[] codedChunk = AES.Encode(plainChunk, claveAES, iv);

            // Concatena [12B IV][datos cifrados + tag GCM]
            byte[] payload = new byte[IV_LENGTH + codedChunk.length];
            System.arraycopy(iv, 0, payload, 0, IV_LENGTH);
            System.arraycopy(codedChunk, 0, payload, IV_LENGTH, codedChunk.length);

            String resp = ApiClient.UploadChunk(uploadId, chunkNumber, payload);
            return new JSONObject(resp).optBoolean("ok", false);
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en UpChunk (" + chunkNumber + "): " + e.getMessage());
            return false;
        }
    }

    public static String UpEnd(String uploadId)
    {
        try
        {
            String resp = ApiClient.CompleteUpload(uploadId);
            JSONObject json = new JSONObject(resp);
            if (!json.optBoolean("ok", false))
                return null;

            return json.getString("fileId");
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en UpEnd: " + e.getMessage());
            return null;
        }
    }

    /* BAJADA (Inicio -> Chunk -> Final) -------------------------------------------------------------------------------------*/

    // Descarga en cliente/storage/<nombreOriginal> y devuelve la ruta final (o null si falla)
    public static Path Download(String fileId)
    {
        return Download(fileId, null);
    }

    public static Path Download(String fileId, Path rutaDestino)
    {
        Path destinoFinal = null;
        try
        {
            PrivateKey privateKey = SessionManager.getPrivateKey();
            if (privateKey == null)
                throw new IllegalStateException("No hay clave privada activa en SessionManager");

            JSONObject meta = DownStart(fileId, rutaDestino);
            if (meta == null)
                return null;

            destinoFinal = Path.of(meta.getString("destinoFinal"));
            int totalChunks = meta.getInt("totalChunks");
            byte[] claveAES = RSA.Decode(Base64.getDecoder().decode(meta.getString("aesKey")), privateKey);

            for (int i = 0; i < totalChunks; i++)
            {
                if (!DownChunk(fileId, i, claveAES))
                    return null;
            }

            if (!DownEnd(fileId))
                return null;

            return destinoFinal;
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en Download: " + e.getMessage());
            return null;
        }
        finally
        {
            cerrarOutputStream();
        }
    }

    public static JSONObject DownStart(String fileId, Path rutaDestino)
    {
        try
        {
            if (outputStream != null)
                throw new IllegalStateException("Ya hay una descarga en curso");

            String resp = ApiClient.GetFileMetadata(fileId);
            JSONObject meta = new JSONObject(resp);
            if (!meta.optBoolean("ok", false))
                return null;

            String fileName = meta.getString("fileName");
            if (rutaDestino == null)
            {
                rutaDestino = STORAGE_PATH.resolve(fileName);
            }
            else if (Files.isDirectory(rutaDestino))
            {
                rutaDestino = rutaDestino.resolve(fileName);
            }

            if (rutaDestino.getParent() != null)
                Files.createDirectories(rutaDestino.getParent());

            outputStream = new BufferedOutputStream(
                Files.newOutputStream(rutaDestino, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)
            );

            meta.put("destinoFinal", rutaDestino.toString());
            return meta;
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en DownStart: " + e.getMessage());
            cerrarOutputStream();
            return null;
        }
    }

    public static boolean DownChunk(String fileId, int chunkNumber, byte[] claveAES)
    {
        try
        {
            if (outputStream == null)
                throw new IllegalStateException("No existe outputStream abierto");

            byte[] payload = ApiClient.DownloadChunk(fileId, chunkNumber);
            if (payload == null || payload.length < IV_LENGTH)
                throw new IllegalStateException("Bloque recibido inválido o incompleto");

            byte[] iv = Arrays.copyOfRange(payload, 0, IV_LENGTH);
            byte[] codedChunk = Arrays.copyOfRange(payload, IV_LENGTH, payload.length);
            byte[] plainChunk = AES.Decode(codedChunk, claveAES, iv);

            if (plainChunk.length > 0)
                outputStream.write(plainChunk);

            return true;
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en DownChunk (" + chunkNumber + "): " + e.getMessage());
            return false;
        }
    }

    public static boolean DownEnd(String fileId)
    {
        try
        {
            if (outputStream == null)
                throw new IllegalStateException("No existe outputStream abierto");

            outputStream.flush();
            cerrarOutputStream();

            String resp = ApiClient.VerifyDownload(fileId);
            return new JSONObject(resp).optBoolean("ok", false);
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en DownEnd: " + e.getMessage());
            return false;
        }
        finally
        {
            cerrarOutputStream();
        }
    }

    private static void cerrarOutputStream()
    {
        if (outputStream != null)
        {
            try
            {
                outputStream.close();
            }
            catch (IOException ignored) {}
            finally
            {
                outputStream = null;
            }
        }
    }
}