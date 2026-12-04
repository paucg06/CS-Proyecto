package service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import org.json.JSONObject;

public class ApiClient
{
    private static final String BASE_URL = "http://localhost:8080/api";
    private static final HttpClient client = HttpClient.newHttpClient();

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

    public static String getCurrentUser()
    {
        return currentUser;
    }

    public static void clearSession()
    {
        jwtToken = null;
        refreshToken = null;
        currentUser = null;
    }

    /* AUTENTICACION */

    //Crear un USUARIO (POST)
    public static String Register(String username, String authSecret, String publicKey, String privateKeyEnc, String clientSalt)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", username)
                .put("authSecret", authSecret)
                .put("publicKey", publicKey)
                .put("privateKeyEnc", privateKeyEnc)
                .put("clientSalt", clientSalt);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/register"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            return enviarCrudo(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Register: " + e.getMessage(), e);
        }
    }

    public static String GetSalt(String username)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/salt?username=" + encUrl(username)))
                .GET()
                .build();

            return extraerCampo(enviar(req), "salt");
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en GetSalt: " + e.getMessage(), e);
        }
    }

    //Iniciar Sesion como USUARIO (POST)
    public static String Login(String username, String authSecret)
    {
        return Login(username, authSecret, null);
    }

    public static String Login(String username, String authSecret, String code)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", username)
                .put("authSecret", authSecret);
            if(code != null && !code.isBlank())
                json.put("code", code.trim());

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            String respuesta = enviarCrudo(req);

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
    public static synchronized String Refresh()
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
            String nuevoRefresh = extraerCampo(respuesta, "refreshToken");

            if(nuevoJwt != null && !nuevoJwt.isEmpty())
            {
                jwtToken = nuevoJwt;
            }
            if(nuevoRefresh != null && !nuevoRefresh.isEmpty())
            {
                refreshToken = nuevoRefresh;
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

            try
            {
                return enviar(req);
            }
            finally
            {
                clearSession();
            }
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
                .header("Authorization", bearer())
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
                .header("Authorization", bearer())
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
    public static String InitiateUpload(String fileName, long fileSize, String aesKey, int totalChunks)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("fileName", fileName)
                .put("fileSize", fileSize)
                .put("aesKey", aesKey)
                .put("totalChunks", totalChunks);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload"))
                .header("Authorization", bearer())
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
    public static String UploadChunk(String uploadId, int chunkNumber, byte[] chunk)
    {
        try
        {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload/" + encUrl(uploadId) + "/chunk/" + chunkNumber))
                .header("Authorization", bearer())
                .header("Content-Type", "application/octet-stream")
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
        return CompleteUpload(uploadId, null);
    }

    public static String CompleteUpload(String uploadId, String signature)
    {
        try
        {
            JSONObject json = new JSONObject();
            if(signature != null)
                json.put("signature", signature);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload/" + encUrl(uploadId) + "/complete"))
                .header("Authorization", bearer())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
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
                .header("Authorization", bearer())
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
                .header("Authorization", bearer())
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
                .header("Authorization", bearer())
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
                .header("Authorization", bearer())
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
                .header("Authorization", bearer())
                .DELETE()
                .build();

            return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en DeleteFile: " + e.getMessage(), e);
        }
    }


    public static String Status2FA()
    {
        return peticion2FA("/status", null);
    }

    public static String Setup2FA()
    {
        return peticion2FA("/setup", new JSONObject());
    }

    public static String Confirm2FA(String code)
    {
        return peticion2FA("/confirm", new JSONObject().put("code", code));
    }

    public static String Disable2FA(String code)
    {
        return peticion2FA("/disable", new JSONObject().put("code", code));
    }

    private static String peticion2FA(String accion, JSONObject json)
    {
        try
        {
            HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/2fa" + accion))
                .header("Authorization", bearer());
            if(json == null)
                b.GET();
            else
                b.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json.toString()));

            return enviar(b.build());
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en 2FA" + accion + ": " + e.getMessage(), e);
        }
    }


    /* AUXILIARES */

    private static String bearer()
    {
        if(jwtToken != null && refreshToken != null && segundosRestantes(jwtToken) < 30)
        {
            Refresh();
        }
        return "Bearer " + jwtToken;
    }

    private static long segundosRestantes(String jwt)
    {
        try
        {
            String[] partes = jwt.split("\\.");
            JSONObject payload = new JSONObject(new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8));
            return payload.getLong("exp") - Instant.now().getEpochSecond();
        }
        catch (Exception e)
        {
            return 0;
        }
    }

    private static String enviarCrudo(HttpRequest req)
    {
        try
        {
            return client.send(req, HttpResponse.BodyHandlers.ofString()).body();
        }
        catch (Exception e)
        {
            throw new RuntimeException("No se pudo conectar con el servidor: " + e.getMessage(), e);
        }
    }

    public static String MensajeError(Throwable ex)
    {
        Throwable t = ex;
        while (t != null)
        {
            if (t instanceof java.net.ConnectException)
                return "No se pudo conectar con el servidor. ¿Está arrancado?";
            String msg = t.getMessage();
            if (msg != null)
            {
                int i = msg.indexOf('{');
                if (i >= 0)
                {
                    String error = extraerCampo(msg.substring(i), "error");
                    if (error != null) return error;
                }
                if (msg.contains("ConnectException") || msg.contains("Connection refused"))
                    return "No se pudo conectar con el servidor. ¿Está arrancado?";
            }
            t = t.getCause();
        }
        return "Ha ocurrido un error inesperado.";
    }

    private static String enviar(HttpRequest req)
    {
        try
        {
            HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() < 200 || res.statusCode() >= 300)
                throw new RuntimeException("Error HTTP " + res.statusCode() + ": " + res.body());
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
