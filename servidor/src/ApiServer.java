import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

import org.json.JSONArray;
import org.json.JSONObject;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

public class ApiServer
{
    //Subidas en curso
    private static final Map<String, JSONObject> uploadsActivos = new ConcurrentHashMap<>();

    private static final String PATRON_USUARIO = "^[A-Za-z0-9._-]{3,32}$";
    private static final long CADUCIDAD_SUBIDA_MS = 60L * 60 * 1000;

    public static void Iniciar(int puerto) throws IOException
    {
        HttpServer server = HttpServer.create(new InetSocketAddress(puerto), 0);

        server.createContext("/api/auth/register", ApiServer::handleRegister);
        server.createContext("/api/auth/login", ApiServer::handleLogin);
        server.createContext("/api/auth/refresh", ApiServer::handleRefresh);
        server.createContext("/api/auth/logout", ApiServer::handleLogout);
        server.createContext("/api/auth/salt", ApiServer::handleSalt);
        server.createContext("/api/auth/2fa", ApiServer::handle2FA);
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
        String publicKey = body.optString("publicKey", "");
        String privateKeyEnc = body.optString("privateKeyEnc", "");
        String clientSalt = body.optString("clientSalt", "");

        if(username.isEmpty() || authSecret.isEmpty() || publicKey.isEmpty() || privateKeyEnc.isEmpty() || clientSalt.isEmpty())
        {
            responderError(ex, 400, "Faltan campos obligatorios");
            return;
        }
        if(!username.matches(PATRON_USUARIO))
        {
            responderError(ex, 400, "El usuario debe tener entre 3 y 32 caracteres (letras, numeros, '.', '-' o '_')");
            return;
        }
        if(!esBase64(clientSalt, 32) || !esBase64(authSecret, 16))
        {
            responderError(ex, 400, "Formato de credenciales no valido");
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
                publicKey,
                privateKeyEnc,
                saltB64,
                clientSalt);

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

        String[] totp = ServerDb.obtenerTotp(username);
        boolean dosFactores = totp != null && "1".equals(totp[1]);
        if(dosFactores)
        {
            String codigo = body.optString("code", "").trim();
            if(codigo.isEmpty())
            {
                responderJson(ex, 401, new JSONObject()
                        .put("ok", false)
                        .put("need2fa", true)
                        .put("error", "Introduce el codigo de verificacion"));
                return;
            }
            if(!TOTPManager.ComprobarCodigo(username, TOTPManager.DescifrarSecreto(totp[0]), codigo))
            {
                SessionManager.registrarFallo(username);
                responderJson(ex, 401, new JSONObject()
                        .put("ok", false)
                        .put("need2fa", true)
                        .put("error", "Codigo de verificacion incorrecto o caducado"));
                return;
            }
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
                .put("twoFactor", dosFactores));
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

        RefreshTokenManager.RevokeRefreshToken(refreshToken);
        String nuevoRefresh = RefreshTokenManager.GenerateRefreshToken(username);
        String nuevoJwt = JWTManager.GenerateJWT(username, "USR");
        responderJson(ex, 200, new JSONObject().put("ok", true).put("jwt", nuevoJwt).put("refreshToken", nuevoRefresh));
    }

    //Cerrar Sesion USUARIO (POST)
    private static void handleLogout(HttpExchange ex) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        RefreshTokenManager.RevokeRefreshToken(body.optString("refreshToken", null));
        responderJson(ex, 200, new JSONObject().put("ok", true).put("mensaje", "Sesion cerrada"));
    }

    private static void handleSalt(HttpExchange ex) throws IOException
    {
        if(!"GET".equals(ex.getRequestMethod()))
        {
            responderError(ex, 405, "Metodo no permitido");
            return;
        }
        String username = parametro(ex, "username").trim();
        if(username.isEmpty())
        {
            responderError(ex, 400, "Falta el usuario");
            return;
        }
        String salt = ServerDb.obtenerSaltCliente(username);
        if(salt == null || salt.isBlank())
            salt = PasswordManager.SaltPublica(username);

        responderJson(ex, 200, new JSONObject().put("ok", true).put("salt", salt));
    }

    private static void handle2FA(HttpExchange ex) throws IOException
    {
        String usuario = autenticar(ex);
        if(usuario == null) return;

        String accion = ex.getRequestURI().getPath().substring("/api/auth/2fa".length());
        String[] totp = ServerDb.obtenerTotp(usuario);
        if(totp == null)
        {
            responderError(ex, 404, "Usuario no encontrado");
            return;
        }
        boolean activo = "1".equals(totp[1]);

        switch(accion)
        {
            case "/status":
                responderJson(ex, 200, new JSONObject().put("ok", true).put("enabled", activo));
                return;

            case "/setup":
            {
                if(leerPostJson(ex) == null) return;
                if(activo)
                {
                    responderError(ex, 409, "El doble factor ya esta activado");
                    return;
                }
                byte[] secreto = TOTPManager.GenerarSecreto();
                ServerDb.guardarTotp(usuario, TOTPManager.CifrarSecreto(secreto), false);
                JSONObject resp = new JSONObject()
                        .put("ok", true)
                        .put("secret", TOTPManager.Base32(secreto))
                        .put("uri", TOTPManager.UriConfiguracion(usuario, secreto));
                Arrays.fill(secreto, (byte) 0);
                responderJson(ex, 200, resp);
                return;
            }

            case "/confirm":
            case "/disable":
            {
                JSONObject body = leerPostJson(ex);
                if(body == null) return;
                boolean confirmar = "/confirm".equals(accion);
                if(confirmar == activo)
                {
                    responderError(ex, 409, confirmar ? "El doble factor ya esta activado" : "El doble factor no esta activado");
                    return;
                }
                byte[] secreto = TOTPManager.DescifrarSecreto(totp[0]);
                if(secreto == null)
                {
                    responderError(ex, 400, "Primero hay que iniciar la configuracion del doble factor");
                    return;
                }
                if(!TOTPManager.ComprobarCodigo(usuario, secreto, body.optString("code", "")))
                {
                    responderError(ex, 400, "Codigo de verificacion incorrecto");
                    return;
                }
                ServerDb.guardarTotp(usuario, confirmar ? totp[0] : null, confirmar);
                System.out.println("[2FA] " + usuario + (confirmar ? " activo" : " desactivo") + " el doble factor");
                responderJson(ex, 200, new JSONObject().put("ok", true).put("enabled", confirmar));
                return;
            }

            default:
                responderError(ex, 404, "Ruta no encontrada");
        }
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
                    .put("owner", fila[2])
                    .put("size", Long.parseLong(fila[3]))
                    .put("date", fila[4] == null ? "" : fila[4]));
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

    /* TRANSFERENCIA POR BLOQUES */

    //Iniciar subida de archivo por bloques (POST)
    private static void iniciarSubida(HttpExchange ex, String usuario) throws IOException
    {
        JSONObject body = leerPostJson(ex);
        if(body == null) return;

        String fileName = limpiarNombre(body.optString("fileName", ""));
        long fileSize = body.optLong("fileSize", -1);
        String aesKey = body.optString("aesKey", "");
        int totalChunks = body.optInt("totalChunks", 0);

        if(fileName.isEmpty() || fileSize < 0 || aesKey.isEmpty() || totalChunks <= 0)
        {
            responderError(ex, 400, "Faltan datos para iniciar la subida");
            return;
        }
        long esperados = Math.max(1, (fileSize + StreamManagerServer.PLAIN_CHUNK_BYTES - 1) / StreamManagerServer.PLAIN_CHUNK_BYTES);
        if(totalChunks != esperados)
        {
            responderError(ex, 400, "El numero de bloques no corresponde con el tamanyo del archivo");
            return;
        }

        limpiarSubidasCaducadas();

        String uploadId = UUID.randomUUID().toString();
        Path rutaArchivo = StreamManagerServer.ReciveStart(uploadId);
        if(rutaArchivo == null)
        {
            responderError(ex, 500, "No se pudo iniciar la subida");
            return;
        }

        JSONObject upload = new JSONObject()
                .put("uploadId", uploadId)
                .put("owner", usuario)
                .put("fileName", fileName)
                .put("fileSize", fileSize)
                .put("aesKey", aesKey)
                .put("totalChunks", totalChunks)
                .put("storagePath", rutaArchivo.toString())
                .put("expectedChunk", 0)
                .put("createdAt", System.currentTimeMillis());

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
        int expectedChunk = upload.getInt("expectedChunk");
        if(chunkNumber < 0 || chunkNumber >= totalChunks || chunkNumber != expectedChunk)
        {
            responderError(ex, 400, "Numero de bloque invalido o fuera de orden");
            return;
        }

        if(!StreamManagerServer.ReciveChunk(uploadId, ex.getRequestBody(), StreamManagerServer.ENCRYPTED_CHUNK_BYTES))
        {
            StreamManagerServer.AbortarSubida(uploadId);
            uploadsActivos.remove(uploadId);
            responderError(ex, 500, "Error al guardar el bloque");
            return;
        }

        upload.put("expectedChunk", chunkNumber + 1);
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

        JSONObject body = leerPostJson(ex);
        if(body == null) return;
        String firma = body.optString("signature", "");

        int totalChunks = upload.getInt("totalChunks");
        if(upload.getInt("expectedChunk") != totalChunks)
        {
            responderError(ex, 400, "Faltan bloques por subir");
            return;
        }

        if(!StreamManagerServer.ReciveEnd(uploadId))
        {
            responderError(ex, 500, "No se pudo finalizar el archivo");
            return;
        }

        String fileId = ServerDb.guardarArchivo(
                usuario,
                upload.getString("fileName"),
                upload.getString("aesKey"),
                upload.getString("storagePath"),
                firma.isEmpty() ? null : firma,
                upload.getLong("fileSize"));

        if(fileId == null)
        {
            StreamManagerServer.AbortarSubida(uploadId);
            uploadsActivos.remove(uploadId);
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

        StreamManagerServer.FileMeta meta = StreamManagerServer.SendStart(Path.of(a[4]));
        if(meta == null)
        {
            responderError(ex, 404, "Archivo no encontrado en almacenamiento");
            return;
        }

        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("fileId", a[0])
                .put("fileName", a[1])
                .put("owner", a[2])
                .put("fileSize", meta.plainFileSize())
                .put("totalChunks", meta.totalChunks())
                .put("aesKey", a[3])
                .put("signature", a[5] == null ? "" : a[5]));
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

        Path archivoEnc = Path.of(a[4]);
        long size = StreamManagerServer.GetChunkSize(archivoEnc, chunkNumber);
        if(size <= 0)
        {
            responderError(ex, 404, "Bloque no encontrado");
            return;
        }

        ex.getResponseHeaders().set("Content-Type", "application/octet-stream");
        ex.sendResponseHeaders(200, size);
        try (OutputStream os = ex.getResponseBody())
        {
            StreamManagerServer.SendChunk(archivoEnc, chunkNumber, os);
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

        StreamManagerServer.FileMeta meta = StreamManagerServer.SendEnd(Path.of(a[4]));
        if(meta == null)
        {
            responderError(ex, 404, "Archivo no disponible");
            return;
        }

        responderJson(ex, 200, new JSONObject()
                .put("ok", true)
                .put("exists", true)
                .put("fileId", a[0])
                .put("fileSize", meta.plainFileSize())
                .put("totalChunks", meta.totalChunks()));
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

        String rutaArchivo = a[4];
        if(!ServerDb.borrarArchivo(fileId, usuario))
        {
            responderError(ex, 500, "No se pudo borrar el archivo");
            return;
        }

        StreamManagerServer.BorrarArchivo(rutaArchivo);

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

    private static String parametro(HttpExchange ex, String clave)
    {
        String query = ex.getRequestURI().getRawQuery();
        if(query == null) return "";
        for(String par : query.split("&"))
        {
            int i = par.indexOf('=');
            if(i > 0 && clave.equals(decUrl(par.substring(0, i))))
                return decUrl(par.substring(i + 1));
        }
        return "";
    }

    private static String limpiarNombre(String nombre)
    {
        String limpio = nombre.replace('\\', '/');
        limpio = limpio.substring(limpio.lastIndexOf('/') + 1);
        limpio = limpio.replaceAll("[\\p{Cntrl}]", "").trim();
        if(limpio.equals(".") || limpio.equals("..")) return "";
        return limpio.length() > 255 ? limpio.substring(0, 255) : limpio;
    }

    private static boolean esBase64(String valor, int bytesEsperados)
    {
        try { return Base64.getDecoder().decode(valor).length == bytesEsperados; }
        catch (Exception e) { return false; }
    }

    private static void limpiarSubidasCaducadas()
    {
        long ahora = System.currentTimeMillis();
        uploadsActivos.entrySet().removeIf(e -> {
            if(ahora - e.getValue().optLong("createdAt", ahora) > CADUCIDAD_SUBIDA_MS)
            {
                StreamManagerServer.AbortarSubida(e.getKey());
                return true;
            }
            return false;
        });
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
