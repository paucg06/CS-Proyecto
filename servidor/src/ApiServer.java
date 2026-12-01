import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class ApiServer
{
    //Almacenamiento Temporal en Memoria + bloques en servidor/storage
    private static final Path STORAGE_DIR = Path.of("servidor", "storage");
    private static final Map<String, JSONObject> usuarios = new ConcurrentHashMap<>();
    private static final Map<String, JSONObject> archivos = new ConcurrentHashMap<>();
    private static final Map<String, JSONObject> uploadsActivos = new ConcurrentHashMap<>();
    private static final AtomicInteger contadorArchivos = new AtomicInteger(1);

    public static void Iniciar(int puerto) throws IOException
    {
        HttpServer server = HttpServer.create(new InetSocketAddress(puerto), 0);

        server.createContext("/api/auth/register", ApiServer::handleRegister);
        server.createContext("/api/auth/login", ApiServer::handleLogin);
        server.createContext("/api/auth/refresh", ApiServer::handleRefresh);
        server.createContext("/api/auth/logout", ApiServer::handleLogout);
        server.createContext("/api/users/", ApiServer::handleUsers);
        server.createContext("/api/files", ApiServer::handleFiles);

        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("[ApiServer] Escuchando en http://localhost:" + puerto);
    }

    /* AUTENTICACION */

    //Crear un USUARIO (POST)
    private static void handleRegister(HttpExchange ex) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String username = body.optString("username", "").trim();
        String authSecret = body.optString("authSecret", "");

        if(username.isEmpty() || authSecret.isEmpty())
        {
            responderError(ex, 400, "Faltan campos obligatorios");
            return;
        }
        if(usuarios.containsKey(username))
        {
            responderError(ex, 409, "El usuario ya existe");
            return;
        }

        // TODO: cambiar por ServerDb
        usuarios.put(username, new JSONObject()
                .put("username", username)
                .put("authSecret", authSecret)
                .put("publicKey", body.optString("publicKey", ""))
                .put("privateKeyEnc", body.optString("privateKeyEnc", ""))
                .put("salt", body.optString("salt", ""))
                .put("iv", body.optString("iv", "")));

        System.out.println("[REGISTER] Usuario creado: " + username);
        responderJson(ex, 201, new JSONObject().put("ok", true).put("mensaje", "Usuario registrado"));
    }

    //Iniciar Sesion como USUARIO (POST)
    private static void handleLogin(HttpExchange ex) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String username = body.optString("username", "").trim();
        String authSecret = body.optString("authSecret", "");

        if(username.isEmpty() || authSecret.isEmpty())
        {
            responderError(ex, 400, "Faltan credenciales");
            return;
        }
        if(SessionManager.bloqueado(username))
        {
            responderError(ex, 429, "Demasiados intentos fallidos");
            return;
        }

        // TODO: cambiar por ServerDb + PasswordManager
        JSONObject u = usuarios.get(username);
        if(u == null || !u.getString("authSecret").equals(authSecret))
        {
            SessionManager.registrarFallo(username);
            responderError(ex, 401, "Usuario o contrasena incorrectos");
            return;
        }

        SessionManager.limpiarFallos(username);

        String jwt = JWTManager.GenerateJWT(username, "USR");
        // TODO: cambiar por RefreshTokenManager.GenerateRefreshToken(username) cuando este ServerDb
        String refreshToken = SessionManager.crear(username);

        System.out.println("[LOGIN] Sesion iniciada: " + username);
        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("jwt", jwt)
                .put("refreshToken", refreshToken)
                .put("publicKey", u.getString("publicKey"))
                .put("privateKeyEnc", u.getString("privateKeyEnc"))
                .put("salt", u.getString("salt"))
                .put("iv", u.getString("iv")));
    }

    //Pedir Nuevo JWT de API Servidor (POST)
    private static void handleRefresh(HttpExchange ex) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String username = body.optString("username", "").trim();
        String refreshToken = body.optString("refreshToken", "");

        // TODO: cambiar por RefreshTokenManager.CheckRefreshToken(...) cuando este ServerDb
        String usuarioValido = SessionManager.validar(refreshToken);
        if(usuarioValido == null || !usuarioValido.equals(username))
        {
            responderError(ex, 401, "Refresh token invalido o caducado");
            return;
        }

        String nuevoJwt = JWTManager.GenerateJWT(username, "USR");
        responderJson(ex, 200, new JSONObject().put("ok", true).put("jwt", nuevoJwt));
    }

    //Cerrar Sesion USUARIO (POST)
    private static void handleLogout(HttpExchange ex) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        SessionManager.cerrar(body.optString("refreshToken", null));
        responderJson(ex, 200, new JSONObject().put("ok", true).put("mensaje", "Sesion cerrada"));
    }

    /* USUARIOS */

    //Obtener Clave Publica de Usuario (GET)
    private static void handleUsers(HttpExchange ex) throws IOException
    {
        if(autenticar(ex) == null) return;
        if(!"GET".equals(ex.getRequestMethod()))
        {
            responderError(ex, 405, "Metodo no permitido");
            return;
        }

        String path = ex.getRequestURI().getPath();
        String username = decUrl(path.substring("/api/users/".length()));

        JSONObject u = usuarios.get(username);
        if(u == null)
        {
            responderError(ex, 404, "Usuario no encontrado");
            return;
        }

        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("username", u.getString("username"))
                .put("publicKey", u.getString("publicKey")));
    }

    /* ARCHIVOS */

    //Enrutador de peticiones de archivos (/api/files)
    private static void handleFiles(HttpExchange ex) throws IOException
    {
        String usuario = autenticar(ex);
        if(usuario == null) return;

        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        // Listar archivos: GET /api/files
        if("/api/files".equals(path) || "/api/files/".equals(path))
        {
            if("GET".equals(method)) listarArchivos(ex, usuario);
            else responderError(ex, 405, "Metodo no permitido");
            return;
        }

        // Iniciar subida por bloques: POST /api/files/upload
        if("/api/files/upload".equals(path))
        {
            iniciarSubida(ex, usuario);
            return;
        }

        // Subir bloque o finalizar: POST /api/files/upload/{uploadId}/chunk/{n} | /complete
        if(path.startsWith("/api/files/upload/"))
        {
            if(!"POST".equals(method))
            {
                responderError(ex, 405, "Metodo no permitido");
                return;
            }

            String restoUpload = path.substring("/api/files/upload/".length());
            if(restoUpload.endsWith("/complete"))
            {
                String uploadId = decUrl(restoUpload.substring(0, restoUpload.length() - "/complete".length()));
                completarSubida(ex, usuario, uploadId);
                return;
            }

            int idxChunk = restoUpload.indexOf("/chunk/");
            if(idxChunk != -1)
            {
                String uploadId = decUrl(restoUpload.substring(0, idxChunk));
                int chunkNumber = parseEntero(restoUpload.substring(idxChunk + "/chunk/".length()));
                subirChunk(ex, usuario, uploadId, chunkNumber);
                return;
            }

            responderError(ex, 404, "Ruta de subida no valida");
            return;
        }

        String resto = path.substring("/api/files/".length());

        // Compartir: POST /api/files/{id}/share
        if(resto.endsWith("/share"))
        {
            String fileId = decUrl(resto.substring(0, resto.length() - "/share".length()));
            compartirArchivo(ex, usuario, fileId);
            return;
        }

        // Metadatos: GET /api/files/{id}/metadata
        if(resto.endsWith("/metadata") && "GET".equals(method))
        {
            String fileId = decUrl(resto.substring(0, resto.length() - "/metadata".length()));
            obtenerMetadatos(ex, usuario, fileId);
            return;
        }

        // Estado: GET /api/files/{id}/status
        if(resto.endsWith("/status") && "GET".equals(method))
        {
            String fileId = decUrl(resto.substring(0, resto.length() - "/status".length()));
            verificarEstado(ex, usuario, fileId);
            return;
        }

        // Descargar bloque: GET /api/files/{id}/chunk/{n}
        int idxChunk = resto.indexOf("/chunk/");
        if(idxChunk != -1 && "GET".equals(method))
        {
            String fileId = decUrl(resto.substring(0, idxChunk));
            int chunkNumber = parseEntero(resto.substring(idxChunk + "/chunk/".length()));
            descargarChunk(ex, usuario, fileId, chunkNumber);
            return;
        }

        // Borrar archivo: DELETE /api/files/{id}
        if("DELETE".equals(method))
        {
            borrarArchivo(ex, usuario, decUrl(resto));
            return;
        }

        responderError(ex, 405, "Metodo o ruta no permitidos");
    }

    //Listar Archivos Usuario (GET)
    private static void listarArchivos(HttpExchange ex, String usuario) throws IOException
    {
        JSONArray lista = new JSONArray();
        for (JSONObject a : archivos.values())
        {
            if(a.getJSONObject("claves").has(usuario))
            {
                lista.put(new JSONObject()
                        .put("id", a.getString("id"))
                        .put("fileName", a.getString("fileName"))
                        .put("owner", a.getString("owner")));
            }
        }
        responderJson(ex, 200, new JSONObject().put("ok", true).put("files", lista));
    }

    //Compartir Archivo con Otro Usuario (POST)
    private static void compartirArchivo(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        JSONObject a = archivos.get(fileId);
        if(a == null || !a.getString("owner").equals(usuario))
        {
            responderError(ex, 403, "Sin permiso");
            return;
        }

        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String targetUser = body.optString("targetUser", "");
        String aesKey = body.optString("aesKey", "");

        if(targetUser.isEmpty() || aesKey.isEmpty() || !usuarios.containsKey(targetUser))
        {
            responderError(ex, 400, "Usuario destino no valido");
            return;
        }

        a.getJSONObject("claves").put(targetUser, aesKey);
        System.out.println("[SHARE] " + usuario + " compartio archivo " + fileId + " con " + targetUser);
        responderJson(ex, 200, new JSONObject().put("ok", true).put("mensaje", "Archivo compartido"));
    }

    /* TRANSFERENCIA POR BLOQUES (64MB) */

    //Iniciar subida de archivo por bloques (POST)
    private static void iniciarSubida(HttpExchange ex, String usuario) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String fileName = body.optString("fileName", "").trim();
        long fileSize = body.optLong("fileSize", -1);
        String iv = body.optString("iv", "");
        String aesKey = body.optString("aesKey", "");
        int totalChunks = body.optInt("totalChunks", 0);

        if(fileName.isEmpty() || fileSize < 0 || aesKey.isEmpty() || totalChunks <= 0)
        {
            responderError(ex, 400, "Faltan datos para iniciar la subida");
            return;
        }

        String uploadId = UUID.randomUUID().toString();
        Path uploadDir = STORAGE_DIR.resolve(uploadId);
        Files.createDirectories(uploadDir);

        JSONObject upload = new JSONObject()
                .put("uploadId", uploadId)
                .put("owner", usuario)
                .put("fileName", fileName)
                .put("fileSize", fileSize)
                .put("iv", iv)
                .put("aesKey", aesKey)
                .put("totalChunks", totalChunks)
                .put("storageDir", uploadDir.toString())
                .put("chunkIvs", new JSONObject());

        uploadsActivos.put(uploadId, upload);
        System.out.println("[UPLOAD-INIT] " + usuario + " inicio " + fileName + " (" + totalChunks + " bloques, uploadId=" + uploadId + ")");
        responderJson(ex, 201, new JSONObject().put("ok", true).put("uploadId", uploadId));
    }

    //Subir bloque de archivo (POST)
    private static void subirChunk(HttpExchange ex, String usuario, String uploadId, int chunkNumber) throws IOException
    {
        JSONObject upload = uploadsActivos.get(uploadId);
        if(upload == null || !upload.getString("owner").equals(usuario))
        {
            responderError(ex, 404, "Subida no encontrada o sin permiso");
            return;
        }

        int totalChunks = upload.getInt("totalChunks");
        if(chunkNumber < 0 || chunkNumber >= totalChunks)
        {
            responderError(ex, 400, "Numero de bloque invalido");
            return;
        }

        Path chunkPath = Path.of(upload.getString("storageDir"), "chunk_" + chunkNumber + ".enc");
        try (InputStream in = ex.getRequestBody();
             OutputStream out = Files.newOutputStream(chunkPath))
        {
            in.transferTo(out);
        }

        String chunkIv = ex.getRequestHeaders().getFirst("X-Chunk-IV");
        if(chunkIv != null)
        {
            upload.getJSONObject("chunkIvs").put(String.valueOf(chunkNumber), chunkIv);
        }

        responderJson(ex, 200, new JSONObject().put("ok", true).put("chunkNumber", chunkNumber));
    }

    //Finalizar transferencia de archivo (POST)
    private static void completarSubida(HttpExchange ex, String usuario, String uploadId) throws IOException
    {
        JSONObject upload = uploadsActivos.get(uploadId);
        if(upload == null || !upload.getString("owner").equals(usuario))
        {
            responderError(ex, 404, "Subida no encontrada o sin permiso");
            return;
        }

        int totalChunks = upload.getInt("totalChunks");
        Path dir = Path.of(upload.getString("storageDir"));
        for (int i = 0; i < totalChunks; i++)
        {
            if(!Files.exists(dir.resolve("chunk_" + i + ".enc")))
            {
                responderError(ex, 400, "Falta el bloque " + i);
                return;
            }
        }

        String fileId = String.valueOf(contadorArchivos.getAndIncrement());
        JSONObject archivo = new JSONObject()
                .put("id", fileId)
                .put("fileName", upload.getString("fileName"))
                .put("owner", usuario)
                .put("fileSize", upload.getLong("fileSize"))
                .put("totalChunks", totalChunks)
                .put("iv", upload.getString("iv"))
                .put("storageDir", upload.getString("storageDir"))
                .put("chunkIvs", upload.getJSONObject("chunkIvs"))
                .put("claves", new JSONObject().put(usuario, upload.getString("aesKey")));

        archivos.put(fileId, archivo);
        uploadsActivos.remove(uploadId);

        System.out.println("[UPLOAD-DONE] " + usuario + " completo " + archivo.getString("fileName") + " (fileId=" + fileId + ")");
        responderJson(ex, 201, new JSONObject().put("ok", true).put("fileId", fileId));
    }

    //Obtener metadatos del archivo (GET)
    private static void obtenerMetadatos(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        JSONObject a = archivos.get(fileId);
        if(a == null || !a.getJSONObject("claves").has(usuario))
        {
            responderError(ex, 404, "Archivo no encontrado o sin permiso");
            return;
        }

        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("fileId", a.getString("id"))
                .put("fileName", a.getString("fileName"))
                .put("owner", a.getString("owner"))
                .put("fileSize", a.optLong("fileSize", 0))
                .put("totalChunks", a.optInt("totalChunks", 0))
                .put("iv", a.optString("iv", ""))
                .put("aesKey", a.getJSONObject("claves").getString(usuario))
                .put("chunkIvs", a.optJSONObject("chunkIvs") != null ? a.getJSONObject("chunkIvs") : new JSONObject()));
    }

    //Descargar bloque de archivo (GET)
    private static void descargarChunk(HttpExchange ex, String usuario, String fileId, int chunkNumber) throws IOException
    {
        JSONObject a = archivos.get(fileId);
        if(a == null || !a.getJSONObject("claves").has(usuario))
        {
            responderError(ex, 404, "Archivo no encontrado o sin permiso");
            return;
        }

        String storageDir = a.optString("storageDir", "");
        Path chunkPath = Path.of(storageDir, "chunk_" + chunkNumber + ".enc");
        if(storageDir.isEmpty() || chunkNumber < 0 || !Files.exists(chunkPath))
        {
            responderError(ex, 404, "Bloque no encontrado");
            return;
        }

        JSONObject chunkIvs = a.optJSONObject("chunkIvs");
        if(chunkIvs != null && chunkIvs.has(String.valueOf(chunkNumber)))
        {
            ex.getResponseHeaders().set("X-Chunk-IV", chunkIvs.getString(String.valueOf(chunkNumber)));
        }

        long size = Files.size(chunkPath);
        ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
        ex.sendResponseHeaders(200, size);
        try (InputStream in = Files.newInputStream(chunkPath);
             OutputStream os = ex.getResponseBody())
        {
            in.transferTo(os);
        }
    }

    //Verificar estado de archivo (GET)
    private static void verificarEstado(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        JSONObject a = archivos.get(fileId);
        if(a == null || !a.getJSONObject("claves").has(usuario))
        {
            responderError(ex, 404, "Archivo no encontrado o sin permiso");
            return;
        }

        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("exists", true)
                .put("fileId", a.getString("id"))
                .put("fileSize", a.optLong("fileSize", 0))
                .put("totalChunks", a.optInt("totalChunks", 0)));
    }

    //Borrar Archivo (DELETE)
    private static void borrarArchivo(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        JSONObject a = archivos.get(fileId);
        if(a == null || !a.getString("owner").equals(usuario))
        {
            responderError(ex, 403, "No puedes borrar este archivo");
            return;
        }

        String storageDir = a.optString("storageDir", "");
        if(!storageDir.isEmpty())
        {
            Path dir = Path.of(storageDir);
            if(Files.exists(dir))
            {
                try (var stream = Files.list(dir))
                {
                    for (Path p : stream.toList()) Files.deleteIfExists(p);
                }
                Files.deleteIfExists(dir);
            }
        }

        archivos.remove(fileId);
        System.out.println("[DELETE] " + usuario + " borro archivo " + fileId);
        responderJson(ex, 200, new JSONObject().put("ok", true).put("mensaje", "Archivo eliminado"));
    }

    /* AUXILIARES */

    //Valida el JWT con JWTManager y devuelve el username (sub) o null si no es valido
    private static String autenticar(HttpExchange ex) throws IOException
    {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        String token = (auth != null && auth.startsWith("Bearer ")) ? auth.substring(7).trim() : null;

        if(token == null || !JWTManager.CheckJWT(token))
        {
            responderError(ex, 401, "No autorizado o JWT caducado");
            return null;
        }

        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        return new JSONObject(payload).getString("sub");
    }

    //Comprueba que la peticion sea POST y parsea el cuerpo como JSONObject
    private static JSONObject leerPostJson(HttpExchange ex) throws IOException
    {
        if(!"POST".equals(ex.getRequestMethod()))
        {
            responderError(ex, 405, "Metodo no permitido");
            return null;
        }
        try
        {
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            return new JSONObject(raw);
        }
        catch (Exception e)
        {
            responderError(ex, 400, "JSON invalido");
            return null;
        }
    }

    private static String decUrl(String valor)
    {
        return URLDecoder.decode(valor, StandardCharsets.UTF_8);
    }

    private static int parseEntero(String valor)
    {
        try { return Integer.parseInt(valor); }
        catch (Exception e) { return -1; }
    }

    private static void responderError(HttpExchange ex, int status, String msg) throws IOException
    {
        responderJson(ex, status, new JSONObject().put("ok", false).put("error", msg));
    }

    private static void responderJson(HttpExchange ex, int status, JSONObject json) throws IOException
    {
        byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody())
        {
            os.write(bytes);
        }
    }
}
