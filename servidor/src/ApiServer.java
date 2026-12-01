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

public class ApiServer
{
    //Carpeta de almacenamiento de bloques (64MB) y subidas en curso
    private static final Path STORAGE_DIR = Path.of("servidor", "storage");
    private static final Map<String, JSONObject> uploadsActivos = new ConcurrentHashMap<>();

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
        if(ServerDb.existeUsuario(username))
        {
            responderError(ex, 409, "El usuario ya existe");
            return;
        }

        byte[][] reg = PasswordManager.Registro(authSecret.getBytes(StandardCharsets.UTF_8));
        String saltB64 = Base64.getEncoder().encodeToString(reg[0]);
        String hashB64 = Base64.getEncoder().encodeToString(reg[1]);

        boolean guardado = ServerDb.registrarUsuario(
                username,
                hashB64,
                body.optString("publicKey", ""),
                body.optString("privateKeyEnc", ""),
                saltB64,
                body.optString("iv", ""));

        if(!guardado)
        {
            responderError(ex, 500, "No se pudo registrar el usuario");
            return;
        }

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

        if(!PasswordManager.ComprobarPass(authSecret.getBytes(StandardCharsets.UTF_8), username))
        {
            SessionManager.registrarFallo(username);
            responderError(ex, 401, "Usuario o contrasena incorrectos");
            return;
        }

        SessionManager.limpiarFallos(username);

        String[] datos = ServerDb.obtenerDatosUsuario(username);
        if(datos == null)
        {
            responderError(ex, 500, "Error al leer los datos del usuario");
            return;
        }

        String jwt = JWTManager.GenerateJWT(username, "USR");
        String refreshToken = RefreshTokenManager.GenerateRefreshToken(username);

        System.out.println("[LOGIN] Sesion iniciada: " + username);
        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("jwt", jwt)
                .put("refreshToken", refreshToken)
                .put("publicKey", datos[1])
                .put("privateKeyEnc", datos[2])
                .put("salt", datos[3])
                .put("iv", datos[4]));
    }

    //Pedir Nuevo JWT de API Servidor (POST)
    private static void handleRefresh(HttpExchange ex) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String username = body.optString("username", "").trim();
        String refreshToken = body.optString("refreshToken", "");

        boolean valido = false;
        try
        {
            byte[] tokenBytes = Base64.getDecoder().decode(refreshToken);
            valido = RefreshTokenManager.CheckRefreshToken(username, tokenBytes);
        }
        catch (Exception ignored) {}

        if(!valido)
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

        RefreshTokenManager.RevokeRefreshToken(body.optString("refreshToken", null));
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

        String publicKey = ServerDb.obtenerClavePublica(username);
        if(publicKey == null)
        {
            responderError(ex, 404, "Usuario no encontrado");
            return;
        }

        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("username", username)
                .put("publicKey", publicKey));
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
        for (String[] fila : ServerDb.listarArchivos(usuario))
        {
            lista.put(new JSONObject()
                    .put("id", fila[0])
                    .put("fileName", fila[1])
                    .put("owner", fila[2]));
        }
        responderJson(ex, 200, new JSONObject().put("ok", true).put("files", lista));
    }

    //Compartir Archivo con Otro Usuario (POST)
    private static void compartirArchivo(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        if(!ServerDb.esPropietario(fileId, usuario))
        {
            responderError(ex, 403, "Sin permiso");
            return;
        }

        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String targetUser = body.optString("targetUser", "").trim();
        String aesKey = body.optString("aesKey", "");

        if(targetUser.isEmpty() || aesKey.isEmpty() || !ServerDb.existeUsuario(targetUser))
        {
            responderError(ex, 400, "Usuario destino no valido");
            return;
        }

        if(!ServerDb.compartirArchivo(fileId, targetUser, aesKey))
        {
            responderError(ex, 400, "No se pudo compartir el archivo");
            return;
        }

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

        //Guardar metadatos de bloques junto a los chunks para persistencia tras reinicio
        JSONObject meta = new JSONObject()
                .put("fileSize", upload.getLong("fileSize"))
                .put("totalChunks", totalChunks)
                .put("iv", upload.getString("iv"))
                .put("chunkIvs", upload.getJSONObject("chunkIvs"));
        Files.writeString(dir.resolve("meta.json"), meta.toString(), StandardCharsets.UTF_8);

        String fileId = ServerDb.guardarArchivo(
                usuario,
                upload.getString("fileName"),
                upload.getString("aesKey"),
                upload.getString("storageDir"));

        if(fileId == null)
        {
            responderError(ex, 500, "No se pudo guardar el archivo en la base de datos");
            return;
        }

        uploadsActivos.remove(uploadId);
        System.out.println("[UPLOAD-DONE] " + usuario + " completo " + upload.getString("fileName") + " (fileId=" + fileId + ")");
        responderJson(ex, 201, new JSONObject().put("ok", true).put("fileId", fileId));
    }

    //Obtener metadatos del archivo (GET)
    private static void obtenerMetadatos(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        String[] a = ServerDb.obtenerArchivo(fileId, usuario);
        if(a == null)
        {
            responderError(ex, 404, "Archivo no encontrado o sin permiso");
            return;
        }

        JSONObject meta = leerMeta(a[4]);
        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("fileId", a[0])
                .put("fileName", a[1])
                .put("owner", a[2])
                .put("fileSize", meta.optLong("fileSize", 0))
                .put("totalChunks", meta.optInt("totalChunks", 0))
                .put("iv", meta.optString("iv", ""))
                .put("aesKey", a[3])
                .put("chunkIvs", meta.optJSONObject("chunkIvs") != null ? meta.getJSONObject("chunkIvs") : new JSONObject()));
    }

    //Descargar bloque de archivo (GET)
    private static void descargarChunk(HttpExchange ex, String usuario, String fileId, int chunkNumber) throws IOException
    {
        String[] a = ServerDb.obtenerArchivo(fileId, usuario);
        if(a == null)
        {
            responderError(ex, 404, "Archivo no encontrado o sin permiso");
            return;
        }

        String storageDir = a[4];
        Path chunkPath = Path.of(storageDir, "chunk_" + chunkNumber + ".enc");
        if(storageDir == null || storageDir.isEmpty() || chunkNumber < 0 || !Files.exists(chunkPath))
        {
            responderError(ex, 404, "Bloque no encontrado");
            return;
        }

        JSONObject meta = leerMeta(storageDir);
        JSONObject chunkIvs = meta.optJSONObject("chunkIvs");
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
        String[] a = ServerDb.obtenerArchivo(fileId, usuario);
        if(a == null)
        {
            responderError(ex, 404, "Archivo no encontrado o sin permiso");
            return;
        }

        JSONObject meta = leerMeta(a[4]);
        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("exists", true)
                .put("fileId", a[0])
                .put("fileSize", meta.optLong("fileSize", 0))
                .put("totalChunks", meta.optInt("totalChunks", 0)));
    }

    //Borrar Archivo (DELETE)
    private static void borrarArchivo(HttpExchange ex, String usuario, String fileId) throws IOException
    {
        String[] a = ServerDb.obtenerArchivo(fileId, usuario);
        if(a == null || !ServerDb.esPropietario(fileId, usuario))
        {
            responderError(ex, 403, "No puedes borrar este archivo");
            return;
        }

        String storageDir = a[4];
        if(!ServerDb.borrarArchivo(fileId, usuario))
        {
            responderError(ex, 500, "No se pudo borrar el archivo");
            return;
        }

        if(storageDir != null && !storageDir.isEmpty())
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

    private static JSONObject leerMeta(String storageDir)
    {
        try
        {
            if(storageDir == null || storageDir.isEmpty()) return new JSONObject();
            Path metaPath = Path.of(storageDir, "meta.json");
            if(!Files.exists(metaPath)) return new JSONObject();
            return new JSONObject(Files.readString(metaPath, StandardCharsets.UTF_8));
        }
        catch (Exception e)
        {
            return new JSONObject();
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
