import java.time.Instant;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class RefreshTokenManager {
    // Clave de al menos 32 bytes (256 bits)
    private static byte[] SECRET = null;

    //Funcion base de acceso a esta clase.
    //Recibe por parametro un string con el id del usuario
    public static String GenerateRefreshToken(String userId)
    {
        try
        {
            long now = Instant.now().getEpochSecond();
            long exp = now + (60 * 60 * 24 *7); // caduca en 7 días
            byte[] tokenOpaco = RandKeyGenerator.GenKey(32);
            String token64 = Base64.getEncoder().encodeToString(tokenOpaco);
            byte[] tokenCodificado = HmacSha256(tokenOpaco, GetSECURITY());
            return SaveToken(userId, tokenCodificado, exp) ? token64 : null;
        }
        catch (Exception e)
        {
            System.err.println("Error al generar el refresh token. " + e);
            return null;
        }
    }

    public static boolean CheckRefreshToken(String userId, String token64)
    {
        try
        {
            if (userId == null || userId.isBlank() || token64 == null || token64.isBlank()) return false;
            byte[] tokenOpaco = Base64.getDecoder().decode(token64);
            byte[] tokenCodificado = HmacSha256(tokenOpaco, GetSECURITY());
            String tokenHash = Base64.getEncoder().encodeToString(tokenCodificado);
            return ServerDb.obtenerToken(userId, tokenHash) != null;
        }
        catch (Exception e)
        {
            System.err.println("Error al comprobar el refresh token. " + e);
            return false;
        }
    }

    public static void RevokeRefreshToken(String token64)
    {
        try
        {
            if (token64 == null || token64.isBlank()) return;
            byte[] tokenOpaco = Base64.getDecoder().decode(token64);
            byte[] tokenCodificado = HmacSha256(tokenOpaco, GetSECURITY());
            ServerDb.eliminarToken(Base64.getEncoder().encodeToString(tokenCodificado));
        }
        catch (Exception e)
        {
            System.err.println("Error al revocar el refresh token. " + e);
        }
    }

    //Comprueba al arrancar que la clave secreta existe (falla pronto en vez de en el primer login)
    public static void ComprobarConfiguracion() throws Exception
    {
        if(GetSECURITY() == null)
            throw new Exception("No se ha podido leer la clave secreta del entorno");
    }

    private static byte[] HmacSha256(byte[] data, byte[] key) throws Exception //Genera el hash con el algoritmo HmacSha256
    {
        Mac mac = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKeySpec = new SecretKeySpec(key, "HmacSHA256");
        mac.init(secretKeySpec);
        return mac.doFinal(data);
    }

    private static synchronized byte[] GetSECURITY()//Lee la clave secreta del entorno usando la clase EnvConfig
    {
        if (SECRET == null)
        {
            String keyName = "REFRESH_TOKEN_SECURITY_KEY";
            String encodedKey = EnvConfig.get(keyName);
            if (encodedKey == null || encodedKey.isBlank())
            {
                throw new IllegalStateException("Falta o está vacía la variable de configuración: " + keyName);
            }
            byte[] decoded = Base64.getDecoder().decode(encodedKey);
            if (decoded.length < 32)
            {
                throw new IllegalStateException("REFRESH_TOKEN_SECURITY_KEY debe tener al menos 32 bytes decodificados");
            }
            SECRET = decoded;
        }
        return SECRET;
    }

    private static boolean SaveToken(String userId, byte[] tokenCodificado, long exp)
    {
        String tokenHash = Base64.getEncoder().encodeToString(tokenCodificado);
        return ServerDb.guardarToken(userId, tokenHash, exp);
    }
}