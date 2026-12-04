package service;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import org.json.JSONObject;

public class SessionManager
{
    private static String userName;

    private static PrivateKey privateKey;
    private static PublicKey publicKey;

    private static String jwtAlmacenado;
    private static String refreshToken;
    private static long exp = -1;
    private static boolean dosFactores = false;

    //Getters
    
    public static String getUserName()
    {
        return userName;
    }

    public static PrivateKey getPrivateKey()
    {
        return privateKey;
    }

    public static PublicKey getPublicKey()
    {
        return publicKey;
    }

    public static boolean isDosFactores()
    {
        return dosFactores;
    }

    public static void setDosFactores(boolean activo)
    {
        dosFactores = activo;
    }

    public static boolean Login(String userName, PrivateKey privateKey, PublicKey publicKey, String refreshToken)
    {
        if(userName != null && !userName.isBlank() && privateKey != null && publicKey != null && refreshToken != null && !refreshToken.isBlank() && Logout())
        {
            SessionManager.userName = userName;
            SessionManager.privateKey = privateKey;
            SessionManager.publicKey = publicKey;
            SessionManager.refreshToken = refreshToken;
            jwtAlmacenado = ApiClient.getJwtToken();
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
            exp = -1;
            if(privateKey != null)
            {
                try
                {
                    privateKey.destroy();
                }
                catch (javax.security.auth.DestroyFailedException ignored)
                {
                }
            }
            privateKey = null;
            publicKey = null;
            jwtAlmacenado = null;
            refreshToken = null;
            dosFactores = false;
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

    private static String AskJWT()
    {
        ApiClient.Refresh();
        jwtAlmacenado = ApiClient.getJwtToken();
        refreshToken = ApiClient.getRefreshToken();
        UpdateExp();
        return jwtAlmacenado;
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

            JSONObject payload = new JSONObject(new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8));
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
