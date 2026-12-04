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

    private static String bearer()
    {
        return "Bearer " + SessionManager.GetJWT();
    }

    /* AUTENTICACION */

    //Crear un USUARIO (POST)
    public static String Register(String username, String authSecret, String publicKey, String privateKeyEnc)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", username)
                .put("authSecret", authSecret)
                .put("publicKey", publicKey)
                .put("privateKeyEnc", privateKeyEnc);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/register"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            return enviar(req, true);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Register: " + e.getMessage(), e);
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

            return enviar(req, true);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Login: " + e.getMessage(), e);
        }
    }

    //Pedir Nuevo JWT de API Cliente (POST)
    public static String Refresh(String refresh, String username)
    {
        try
        {
            JSONObject json = new JSONObject()
                .put("username", username)
                .put("refreshToken", refresh);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/refresh"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

            String respuesta = enviar(req);

            return extraerCampo(respuesta, "jwt");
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
                .put("refreshToken", SessionManager.getRefreshToken());

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/auth/logout"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.toString()))
                .build();

                return enviar(req);
        }
        catch (Exception e)
        {
            throw new RuntimeException("Error en Logout: " + e.getMessage(), e);
        }
    }

    /* DOBLE FACTOR (2FA) */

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
            throw new RuntimeException("Error en 2FA (" + accion + "): " + e.getMessage(), e);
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
            JSONObject body = new JSONObject();
            if(signature != null && !signature.isEmpty())
                body.put("signature", signature);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/files/upload/" + encUrl(uploadId) + "/complete"))
                .header("Authorization", bearer())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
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


    /* AUXILIARES */

    private static String enviar(HttpRequest req)
    {
        return enviar(req, false);
    }

    private static String enviar(HttpRequest req, boolean permitirErrorHttp)
    {
        try
        {
            HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (!permitirErrorHttp && (res.statusCode() < 200 || res.statusCode() >= 300))
                throw new RuntimeException("Error HTTP " + res.statusCode() + ": " + res.body());
            return res.body();
        }
        catch (RuntimeException e)
        {
            throw e;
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
            }
            t = t.getCause();
        }
        return ex != null && ex.getMessage() != null ? ex.getMessage() : "Error desconocido";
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
