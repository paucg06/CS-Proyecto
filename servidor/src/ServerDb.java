import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;

public class ServerDb
{
    private static final String DB_PATH = "servidor/database/database.db";
    private static final String URL_CONEXION = "jdbc:sqlite:" + DB_PATH;

    static {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            System.err.println("Advertencia: Driver SQLite no encontrado en el classpath.");
        }
    }

    /**
     * Obtiene una conexión a la base de datos SQLite y habilita claves foráneas.
     */
    private static Connection getConnection() throws SQLException
    {
        File dbFile = new File(DB_PATH);
        if (dbFile.getParentFile() != null)
        {
            dbFile.getParentFile().mkdirs();
        }
        Connection conn = DriverManager.getConnection(URL_CONEXION);
        try (Statement stmt = conn.createStatement())
        {
            stmt.execute("PRAGMA foreign_keys = ON;");
        }
        return conn;
    }

    //Ahora lee el archivo .sql
    public static void inicializar()
    {
        try (Connection conn = getConnection();
             Statement stmt  = conn.createStatement())
        {
            String sqlScript = Files.readString(Path.of("servidor/database/database.sql"), StandardCharsets.UTF_8);
            for (String sentencia : sqlScript.split(";"))
            {
                String limpia = sentencia.trim();
                if (!limpia.isEmpty())
                    stmt.execute(limpia);
            }
            // Migracion segura si database.db ya existia sin estas columnas
            try { stmt.execute("ALTER TABLE USUARIO ADD COLUMN IV TEXT"); } catch (SQLException ignored) {}
            try { stmt.execute("ALTER TABLE ARCHIVO ADD COLUMN Propietario TEXT NOT NULL DEFAULT ''"); } catch (SQLException ignored) {}
            System.out.println("[ServerDb] Tablas verificadas/creadas correctamente.");
        }
        catch (Exception e)
        {
            System.err.println("[ServerDb] Error al inicializar la base de datos: " + e.getMessage());
        }
    }


    public static boolean registrarUsuario(String username, String passwordHash,
                                           String publicKey, String privateKeyEnc,
                                           String salt)
    {
        return registrarUsuario(username, passwordHash, publicKey, privateKeyEnc, salt, "");
    }

    public static boolean registrarUsuario(String username, String passwordHash,
                                           String publicKey, String privateKeyEnc,
                                           String salt, String iv)
    {
        if(existeUsuario(username))
            return false;
        String sql = "INSERT INTO USUARIO (Username, Password, Public_Key, Private_Key, Salt_de_Login, IV)" +
                     " VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.setString(3, publicKey);
            ps.setString(4, privateKeyEnc);
            ps.setString(5, salt);
            ps.setString(6, iv != null ? iv : "");
            ps.executeUpdate();
            return true;
        }
        catch (SQLException e)
        {
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE"))
            {
                System.err.println("[ServerDb] Usuario ya existe: " + username);
            }
            else
            {
                System.err.println("[ServerDb] Error al registrar usuario: " + e.getMessage());
            }
            return false;
        }
    }

    /**
     * Comprueba si un nombre de usuario ya existe en la base de datos.
     */
    public static boolean existeUsuario(String username)
    {
        String sql = "SELECT 1 FROM USUARIO WHERE Username = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery())
            {
                return rs.next();
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al comprobar existencia de usuario: " + e.getMessage());
            return false;
        }
    }

    
    public static String[] obtenerAuth(String username)
    {
        String sql = "SELECT Salt_de_Login, Password FROM USUARIO WHERE Username = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    return new String[]{ rs.getString("Salt_de_Login"), rs.getString("Password") };
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al obtener auth del usuario: " + e.getMessage());
        }
        return null;
    }

    /**
     * Devuelve los datos del usuario: {username, publicKey, privateKeyEnc, salt, iv}.
     * Usado en el login para devolver las claves al cliente.
     */
    public static String[] obtenerDatosUsuario(String username)
    {
        String sql = "SELECT Username, Public_Key, Private_Key, Salt_de_Login, IV FROM USUARIO WHERE Username = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    return new String[]{
                        rs.getString("Username"),
                        rs.getString("Public_Key"),
                        rs.getString("Private_Key"),
                        rs.getString("Salt_de_Login"),
                        rs.getString("IV") != null ? rs.getString("IV") : ""
                    };
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al obtener datos del usuario: " + e.getMessage());
        }
        return null;
    }

    /**
     * Devuelve la clave pública de un usuario.
     */
    public static String obtenerClavePublica(String username)
    {
        String sql = "SELECT Public_Key FROM USUARIO WHERE Username = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    return rs.getString("Public_Key");
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al obtener clave pública: " + e.getMessage());
        }
        return null;
    }

    

    /**
     * Guarda un nuevo archivo en la base de datos.
     * El contenido cifrado se almacena en Ruta_Archivo y la clave AES cifrada en AES_key.
     */
    public static String guardarArchivo(String usuario, String nombre, String aesKey, String contenidoCifrado)
    {
        String sql = "INSERT INTO ARCHIVO (Usuario, Propietario, Nombre, AES_key, Ruta_Archivo) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS))
        {
            ps.setString(1, usuario);
            ps.setString(2, usuario);
            ps.setString(3, nombre);
            ps.setString(4, aesKey);
            ps.setString(5, contenidoCifrado);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys())
            {
                if (rs.next())
                {
                    return String.valueOf(rs.getLong(1));
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al guardar archivo: " + e.getMessage());
        }
        return null;
    }

    /**
     * Lista todos los archivos a los que el usuario tiene acceso (propios y compartidos).
     */
    public static String[][] listarArchivos(String usuario)
    {
        String sql = "SELECT id, Nombre, Propietario FROM ARCHIVO WHERE Usuario = ? ORDER BY id";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, usuario);
            try (ResultSet rs = ps.executeQuery())
            {
                java.util.List<String[]> lista = new java.util.ArrayList<>();
                while (rs.next())
                {
                    lista.add(new String[]{
                        String.valueOf(rs.getLong("id")),
                        rs.getString("Nombre"),
                        rs.getString("Propietario")
                    });
                }
                return lista.toArray(new String[0][]);
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al listar archivos: " + e.getMessage());
        }
        return new String[0][];
    }

    /**
     * Obtiene un archivo completo por su id, solo si el usuario tiene acceso.
     */
    public static String[] obtenerArchivo(String fileId, String usuario)
    {
        String sql = "SELECT id, Nombre, Propietario, AES_key, Ruta_Archivo FROM ARCHIVO WHERE id = ? AND Usuario = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, fileId);
            ps.setString(2, usuario);
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    return new String[]{
                        String.valueOf(rs.getLong("id")),
                        rs.getString("Nombre"),
                        rs.getString("Propietario"),
                        rs.getString("AES_key"),
                        rs.getString("Ruta_Archivo")
                    };
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al obtener archivo: " + e.getMessage());
        }
        return null;
    }

    /**
     * Comprueba si el usuario es propietario del archivo (fue quien lo subió).
     * El propietario es el Usuario de la fila cuyo id coincide con fileId.
     */
    public static boolean esPropietario(String fileId, String usuario)
    {
        String sql = "SELECT Propietario FROM ARCHIVO WHERE id = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, fileId);
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    return usuario.equals(rs.getString("Propietario"));
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al verificar propietario: " + e.getMessage());
        }
        return false;
    }

    
    public static boolean compartirArchivo(String fileId, String targetUser, String aesKeyCifrada)
    {
        String sqlSelect = "SELECT Propietario, Nombre, Ruta_Archivo FROM ARCHIVO WHERE id = ?";
        try (Connection conn = getConnection();
             PreparedStatement psSelect = conn.prepareStatement(sqlSelect))
        {
            psSelect.setString(1, fileId);
            try (ResultSet rs = psSelect.executeQuery())
            {
                if (!rs.next())
                {
                    System.err.println("[ServerDb] Archivo no encontrado para compartir: " + fileId);
                    return false;
                }
                String propietario      = rs.getString("Propietario");
                String nombre           = rs.getString("Nombre");
                String contenidoCifrado = rs.getString("Ruta_Archivo");

                // Verificar que el usuario destino no tenga ya acceso
                String sqlCheck = "SELECT 1 FROM ARCHIVO WHERE Ruta_Archivo = ? AND Usuario = ?";
                try (PreparedStatement psCheck = conn.prepareStatement(sqlCheck))
                {
                    psCheck.setString(1, contenidoCifrado);
                    psCheck.setString(2, targetUser);
                    try (ResultSet rsCheck = psCheck.executeQuery())
                    {
                        if (rsCheck.next())
                        {
                            System.err.println("[ServerDb] El usuario ya tiene acceso al archivo.");
                            return false;
                        }
                    }
                }

                // Insertar nueva fila de acceso compartido
                String sqlInsert = "INSERT INTO ARCHIVO (Usuario, Propietario, Nombre, AES_key, Ruta_Archivo) VALUES (?, ?, ?, ?, ?)";
                try (PreparedStatement psInsert = conn.prepareStatement(sqlInsert))
                {
                    psInsert.setString(1, targetUser);
                    psInsert.setString(2, propietario);
                    psInsert.setString(3, nombre);
                    psInsert.setString(4, aesKeyCifrada);
                    psInsert.setString(5, contenidoCifrado);
                    psInsert.executeUpdate();
                    return true;
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al compartir archivo: " + e.getMessage());
        }
        return false;
    }

    /**
     * Elimina un archivo y todos sus accesos compartidos.
     * Solo el propietario puede borrar.
     */
    public static boolean borrarArchivo(String fileId, String usuario)
    {
        if (!esPropietario(fileId, usuario))
        {
            return false;
        }

        String sqlSelect = "SELECT Ruta_Archivo FROM ARCHIVO WHERE id = ?";
        try (Connection conn = getConnection();
             PreparedStatement psSelect = conn.prepareStatement(sqlSelect))
        {
            psSelect.setString(1, fileId);
            try (ResultSet rs = psSelect.executeQuery())
            {
                if (!rs.next()) return false;
                String contenido = rs.getString("Ruta_Archivo");

                // Borrar todas las filas con el mismo contenido (original + compartidos)
                String sqlDelete = "DELETE FROM ARCHIVO WHERE Ruta_Archivo = ?";
                try (PreparedStatement psDelete = conn.prepareStatement(sqlDelete))
                {
                    psDelete.setString(1, contenido);
                    psDelete.executeUpdate();
                    return true;
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al borrar archivo: " + e.getMessage());
        }
        return false;
    }

    public static boolean guardarToken(String usuario, String token, long caducidad)
    {
        String sql = "INSERT INTO TOKEN (Usuario, Token, Caducidad) VALUES (?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, usuario);
            ps.setString(2, token);
            ps.setString(3, String.valueOf(caducidad));
            ps.executeUpdate();
            return true;
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al guardar token: " + e.getMessage());
        }
        return false;
    }

    public static String obtenerToken(String usuario, String token)
    {
        String sql = "SELECT Token, Caducidad FROM TOKEN WHERE Usuario = ? AND Token = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, usuario);
            ps.setString(2, token);
            try (ResultSet rs = ps.executeQuery())
            {
                if (rs.next())
                {
                    long caducidad = Long.parseLong(rs.getString("Caducidad"));
                    if (Instant.now().getEpochSecond() <= caducidad)
                    {
                        return rs.getString("Token");
                    }
                    else
                    {
                        // Token caducado, se elimina
                        eliminarToken(token);
                    }
                }
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al obtener token: " + e.getMessage());
        }
        return null;
    }

    public static void eliminarToken(String token)
    {
        String sql = "DELETE FROM TOKEN WHERE Token = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, token);
            ps.executeUpdate();
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al eliminar token: " + e.getMessage());
        }
    }


    public static void limpiarTokensCaducados()
    {
        String sql = "DELETE FROM TOKEN WHERE CAST(Caducidad AS INTEGER) < ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setLong(1, Instant.now().getEpochSecond());
            int eliminados = ps.executeUpdate();
            if (eliminados > 0)
            {
                System.out.println("[ServerDb] Tokens caducados eliminados: " + eliminados);
            }
        }
        catch (SQLException e)
        {
            System.err.println("[ServerDb] Error al limpiar tokens caducados: " + e.getMessage());
        }
    }
}
