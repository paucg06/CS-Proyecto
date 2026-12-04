package service;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.BiConsumer;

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

    private static volatile boolean ultimaFirmaVerificada = false;
    private static volatile String ultimoError = null;

    public static boolean isUltimaFirmaVerificada()
    {
        return ultimaFirmaVerificada;
    }

    public static String getUltimoError()
    {
        return ultimoError;
    }

    /* SUBIDA (Inicio -> Chunk -> Final) ------------------------------------------------------------------------------------*/

    // Sube un archivo cifrándolo por bloques con AES-GCM y protegiendo la clave AES con la clave pública RSA
    // Devuelve el fileId asignado por el servidor, o null si falla
    public static String Upload(Path rutaArchivo, String nombreArchivo)
    {
        return Upload(rutaArchivo, nombreArchivo, null);
    }

    public static String Upload(Path rutaArchivo, String nombreArchivo, BiConsumer<Long, Long> progreso)
    {
        byte[] claveAES = null;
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
            claveAES = RandKeyGenerator.GenKey(16);
            Signature firma = RSA.IniciarFirma(SessionManager.getPrivateKey());

            String uploadId = UpStart(nombreArchivo, fileSize, totalChunks, claveAES, publicKey);
            if (uploadId == null)
                return null;

            long hechos = 0;
            if (progreso != null) progreso.accept(0L, fileSize);
            try (InputStream in = Files.newInputStream(rutaArchivo))
            {
                for (int i = 0; i < totalChunks; i++)
                {
                    byte[] plainChunk = in.readNBytes(CHUNK_SIZE_BYTES);
                    firma.update(plainChunk);
                    if (!UpChunk(uploadId, i, totalChunks, plainChunk, claveAES))
                        return null;
                    hechos += plainChunk.length;
                    if (progreso != null) progreso.accept(hechos, fileSize);
                }
            }

            return UpEnd(uploadId, Base64.getEncoder().encodeToString(firma.sign()));
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en Upload: " + e.getMessage());
            return null;
        }
        finally
        {
            if (claveAES != null)
                Arrays.fill(claveAES, (byte) 0);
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

    public static boolean UpChunk(String uploadId, int chunkNumber, int totalChunks, byte[] plainChunk, byte[] claveAES)
    {
        try
        {
            byte[] iv = RandKeyGenerator.GenKey(IV_LENGTH);
            byte[] codedChunk = AES.Encode(plainChunk, claveAES, iv, AadBloque(chunkNumber, totalChunks));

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

    public static String UpEnd(String uploadId, String firmaB64)
    {
        try
        {
            String resp = ApiClient.CompleteUpload(uploadId, firmaB64);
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
        return Download(fileId, rutaDestino, null);
    }

    public static Path Download(String fileId, Path rutaDestino, BiConsumer<Long, Long> progreso)
    {
        Path destinoFinal = null;
        boolean completado = false;
        byte[] claveAES = null;
        ultimaFirmaVerificada = false;
        ultimoError = null;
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
            long fileSize = meta.optLong("fileSize", 0);
            claveAES = RSA.Decode(Base64.getDecoder().decode(meta.getString("aesKey")), privateKey);

            String firmaB64 = meta.optString("signature", "");
            Signature verificador = firmaB64.isEmpty() ? null : RSA.IniciarVerificacion(ClavePublicaDe(meta.getString("owner")));

            long hechos = 0;
            if (progreso != null) progreso.accept(0L, fileSize);
            for (int i = 0; i < totalChunks; i++)
            {
                long escritos = DownChunk(fileId, i, totalChunks, claveAES, verificador);
                if (escritos < 0)
                {
                    ultimoError = "El archivo cifrado está dañado o ha sido manipulado (fallo de integridad AES-GCM).";
                    return null;
                }
                hechos += escritos;
                if (progreso != null) progreso.accept(hechos, fileSize);
            }

            if (!DownEnd(fileId))
                return null;

            if (verificador != null && !verificador.verify(Base64.getDecoder().decode(firmaB64)))
            {
                ultimoError = "La firma digital no es válida: el archivo no es el que subió su propietario.";
                return null;
            }
            ultimaFirmaVerificada = verificador != null;
            completado = true;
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
            if (claveAES != null)
                Arrays.fill(claveAES, (byte) 0);
            if (!completado && destinoFinal != null)
            {
                try { Files.deleteIfExists(destinoFinal); } catch (IOException ignored) {}
            }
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

    public static long DownChunk(String fileId, int chunkNumber, int totalChunks, byte[] claveAES, Signature verificador)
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
            byte[] plainChunk = AES.Decode(codedChunk, claveAES, iv, AadBloque(chunkNumber, totalChunks));

            if (verificador != null)
                verificador.update(plainChunk);
            if (plainChunk.length > 0)
                outputStream.write(plainChunk);

            return plainChunk.length;
        }
        catch (Exception e)
        {
            System.err.println("[StreamManagerClient] Error en DownChunk (" + chunkNumber + "): " + e.getMessage());
            return -1;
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

    private static byte[] AadBloque(int chunkNumber, int totalChunks)
    {
        return ByteBuffer.allocate(8).putInt(chunkNumber).putInt(totalChunks).array();
    }

    private static PublicKey ClavePublicaDe(String usuario) throws Exception
    {
        if (usuario.equals(SessionManager.getUserName()))
            return SessionManager.getPublicKey();
        JSONObject json = new JSONObject(ApiClient.GetPublicKey(usuario));
        byte[] bytes = Base64.getDecoder().decode(json.getString("publicKey"));
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(bytes));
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
