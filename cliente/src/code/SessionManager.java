import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;

import org.json.JSONObject;

public class SessionManager
{
    private static String userName;
    private static int userId;

    private static PrivateKey privateKey;
    private static PublicKey publicKey;

    private static String jwtAlmacenado;
    private static String refreshToken;
    private static long exp = -1;

    //Getters
    
    public static String getUserName()
    {
        return userName;
    }

    public static int getUserId()
    {
        return userId;
    }

    public static PrivateKey getPrivateKey()
    {
        return privateKey;
    }

    public static PublicKey getPublicKey()
    {
        return publicKey;
    }

    public static boolean Login(String userName, int userId, PrivateKey privateKey, PublicKey publicKey, String refreshToken)
    {
        //Comprueba las entradas y si se hace logout correctamente.
        if(userName != null && !userName.isBlank() && userId >= 0 && privateKey != null && publicKey != null && refreshToken != null && !refreshToken.isBlank() && Logout())
        {
            SessionManager.userName = userName;
            SessionManager.userId = userId;
            SessionManager.privateKey = privateKey;
            SessionManager.publicKey = publicKey;
            SessionManager.refreshToken = refreshToken;
            AskJWT();
            UpdateExp();
            return true;
        } else
            return false;
    }

    public static boolean Logout()
    {
        try
        {
            userName = null;
            userId = -1;
            exp = -1;
            if(privateKey != null)
                privateKey.destroy();
            privateKey = null;
            publicKey = null;
            jwtAlmacenado = null;
            refreshToken = null;
            return true;
        }
        catch (Exception e)
        {
            System.err.println("Error en la destruccion de informacion del logout" + e);
            return false;
        }
    }

    public static String GetJWT()
    {
        GetExp(jwtAlmacenado);
        long now = Instant.now().getEpochSecond() + 15;//Se suma un margen de 15 segundos para que no se acepte aqui y caduque antes de llegar al servidor.
        //Si no ha expirado se envia, si ha expirado se pide uno nuevo y se envia.
        return now > exp ? AskJWT() : jwtAlmacenado;
    }

    // TODO: Implementar cuando este la comunicacion https
    private static String AskJWT()
    {
        UpdateExp();
        return null;
    }


    private static long GetExp(String jwt)
    {
        if(exp == -1)
        {
            if (jwt == null || jwt.isBlank())
            {
                exp = -1;
                return exp;
            }

            String[] partes = jwt.split("\\.");
            if (partes.length != 3)
                throw new IllegalArgumentException("Formato de JWT inválido");

            JSONObject payload = new JSONObject(partes[1]);
            exp = payload.getLong("exp");
        }
        return exp;
    }

    private static long UpdateExp()
    {
        exp = -1;
        return GetExp(jwtAlmacenado);
    }
}
