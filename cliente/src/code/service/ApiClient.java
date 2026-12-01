package service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.json.JSONObject;

public class ApiClient
{
    private static final String BASE_URL = "http://localhost:8080/api";
    private static final HttpClient client = HttpClient.newHttpClient();

    //Tamanyo de bloque: 64MB
    public static final int CHUNK_SIZE = 64 * 1024 * 1024;

    //Token corto (10 min) funciona dentro de Authorization
    private static String jwtToken = null;

    //Token largo (7 dias) pide el nuevo JWT
    private static String refreshToken = null;

    private static String currentUser = null;


    /* GESTION DE TOKENS */
    public static String getJwtToken()
    {
        return jwtToken;
    }

    public static String getRefreshToken()
    {
        return refreshToken;
    }

    public static void clearSession()
    {
        jwtToken = null;
        refreshToken = null;
        currentUser = null;
    }

    /* AUTENTICACION */

    //Crear un USUARIO (POST)
    public static String Register(String username, String authSecret, String publicKey, String privateKeyEnc, String salt, String iv)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", username)
                .put("authSecret", authSecret)
                .put("publicKey", publicKey)
                .put("privateKeyEnc", privateKeyEnc)
                .put("salt", salt)
                .put("iv", iv);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/register"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Register: " + e.getMessage(), e);
        }
    }

    //Iniciar Sesion como USUARIO (POST)
    public static String Login(String username, String authSecret)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", username)
                .put("authSecret", authSecret);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            String respuesta = enviar(req);

            String jwt = extraerCampo(respuesta, "jwt");
            String refresh = extraerCampo(respuesta, "refreshToken");

            if(jwt != null && !jwt.isEmpty())
            {
                jwtToken = jwt;
                refreshToken = refresh;
                currentUser = username;
            }

            return respuesta;
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Login: " + e.getMessage(), e);
        }
    }

    //Pedir Nuevo JWT de API Cliente (POST)
    public static String Refresh()
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", currentUser)
                .put("refreshToken", refreshToken);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/refresh"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            String respuesta = enviar(req);

            String nuevoJwt = extraerCampo(respuesta, "jwt");

            if(nuevoJwt != null && !nuevoJwt.isEmpty())
            {
                jwtToken = nuevoJwt;
            }

            return respuesta;
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Refresh: " + e.getMessage(), e);
        }
    }

    //Cerrar Sesion USUARIO (POST)
    public static String Logout()
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("refreshToken", refreshToken);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/logout"))
                .header("Authorization", "Bearer " + jwtToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            String respuesta = enviar(req);
            clearSession();

            return respuesta;
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Logout: " + e.getMessage(), e);
        }
    }

    //Obtener Clave Publica de Usuario (GET)
    public static String GetPublicKey(String username)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/users/" + encUrl(username)))
                .header("Authorization", "Bearer " + jwtToken)
                .GET()
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en GetPublicKey: " + e.getMessage(), e);
        }
    }


    /* ARCHIVOS */

    //Listar Archivos Usuario (GET)
    public static String ListFiles()
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files"))
                .header("Authorization", "Bearer " + jwtToken)
                .GET()
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en ListFiles: " + e.getMessage(), e);
        }
    }

    //Iniciar subida de archivo por bloques (POST)
    public static String InitiateUpload(String fileName, long fileSize, String iv, String aesKey, int totalChunks)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("fileName", fileName)
                .put("fileSize", fileSize)
                .put("iv", iv)
                .put("aesKey", aesKey)
                .put("totalChunks", totalChunks);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload"))
                .header("Authorization", "Bearer " + jwtToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en InitiateUpload: " + e.getMessage(), e);
        }
    }

    //Subir bloque de archivo (POST)
    public static String UploadChunk(String uploadId, int chunkNumber, String iv, byte[] chunk)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload/" + encUrl(uploadId) + "/chunk/" + chunkNumber))
                .header("Authorization", "Bearer " + jwtToken)
                .header("Content-Type", "application/octet-stream")
                .header("X-Chunk-IV", iv != null ? iv : "")
                .POST(HttpRequest.BodyPublishers.ofByteArray(chunk))
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en UploadChunk: " + e.getMessage(), e);
        }
    }

    //Finalizar transferencia de archivo (POST)
    public static String CompleteUpload(String uploadId)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload/" + encUrl(uploadId) + "/complete"))
                .header("Authorization", "Bearer " + jwtToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(new JSONObject().toString()))
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en CompleteUpload: " + e.getMessage(), e);
        }
    }

    //Obtener metadatos del archivo (GET)
    public static String GetFileMetadata(String fileId)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/" + encUrl(fileId) + "/metadata"))
                .header("Authorization", "Bearer " + jwtToken)
                .GET()
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en GetFileMetadata: " + e.getMessage(), e);
        }
    }

    //Descargar bloque de archivo (GET)
    public static byte[] DownloadChunk(String fileId, int chunkNumber)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/" + encUrl(fileId) + "/chunk/" + chunkNumber))
                .header("Authorization", "Bearer " + jwtToken)
                .GET()
                .build();

            HttpResponse<byte[]> res = client.send(req, HttpResponse.BodyHandlers.ofByteArray());

            if(res.statusCode() < 200 || res.statusCode() >= 300)
            {
                throw new RuntimeException("Error HTTP " + res.statusCode() + ": " + new String(res.body(), StandardCharsets.UTF_8));
            }

            return res.body();
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en DownloadChunk: " + e.getMessage(), e);
        }
    }

    //Verificar estado de archivo (GET)
    public static String VerifyDownload(String fileId)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/" + encUrl(fileId) + "/status"))
                .header("Authorization", "Bearer " + jwtToken)
                .GET()
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en VerifyDownload: " + e.getMessage(), e);
        }
    }

    //Compartir Archivo con Otro Usuario (POST)
    public static String ShareFile(String fileId, String targetUser, String aesKey)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("targetUser", targetUser)
                .put("aesKey", aesKey);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/" + encUrl(fileId) + "/share"))
                .header("Authorization", "Bearer " + jwtToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en ShareFile: " + e.getMessage(), e);
        }
    }

    //Borrar Archivo (DELETE)
    public static String DeleteFile(String fileId)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/" + encUrl(fileId)))
                .header("Authorization", "Bearer " + jwtToken)
                .DELETE()
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en DeleteFile: " + e.getMessage(), e);
        }
    }


    /* AUXILIARES */

    private static String enviar(HttpRequest req)
    {
        try
        {
            HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());
            return res.body();
        }
        catch (Exception e)
        {
            throw new RuntimeException("No se pudo conectar con el servidor: " + e.getMessage(), e);
        }
    }

    private static String encUrl(String valor)
    {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }

    public static String extraerCampo(String json, String clave)
    {
        try
        {
            JSONObject obj = new JSONObject(json);
            return obj.has(clave) ? obj.optString(clave, null) : null;
        }
        catch (Exception e)
        {
            return null;
        }
    }
}
