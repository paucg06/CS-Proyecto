import java.util.Arrays;

import org.json.JSONObject;

public class TwoFactorService
{
    public record Resultado(int status, JSONObject body) {}

    public static boolean estaActivo(String username)
    {
        String[] totp = ServerDb.obtenerTotp(username);
        return totp != null && "1".equals(totp[1]);
    }

    // Devuelve null si puede continuar el login; o un Resultado 401 si falta/falla el código 2FA
    public static Resultado verificarEnLogin(String username, String codigo)
    {
        String[] totp = ServerDb.obtenerTotp(username);
        boolean activo = totp != null && "1".equals(totp[1]);
        if (!activo)
            return null;

        String limpio = codigo != null ? codigo.trim() : "";
        if (limpio.isEmpty())
        {
            return new Resultado(401, new JSONObject()
                    .put("ok", false)
                    .put("need2fa", true)
                    .put("error", "Introduce el codigo de verificacion"));
        }

        if (!TOTPManager.ComprobarCodigo(username, TOTPManager.DescifrarSecreto(totp[0]), limpio))
        {
            SessionManager.registrarFallo(username);
            return new Resultado(401, new JSONObject()
                    .put("ok", false)
                    .put("need2fa", true)
                    .put("error", "Codigo de verificacion incorrecto o caducado"));
        }

        return null;
    }

    public static Resultado status(String usuario)
    {
        String[] totp = ServerDb.obtenerTotp(usuario);
        if (totp == null)
            return error(404, "Usuario no encontrado");

        return new Resultado(200, new JSONObject()
                .put("ok", true)
                .put("enabled", "1".equals(totp[1])));
    }

    public static Resultado setup(String usuario)
    {
        String[] totp = ServerDb.obtenerTotp(usuario);
        if (totp == null)
            return error(404, "Usuario no encontrado");
        if ("1".equals(totp[1]))
            return error(409, "El doble factor ya esta activado");

        byte[] secreto = TOTPManager.GenerarSecreto();
        ServerDb.guardarTotp(usuario, TOTPManager.CifrarSecreto(secreto), false);
        JSONObject resp = new JSONObject()
                .put("ok", true)
                .put("secret", TOTPManager.Base32(secreto))
                .put("uri", TOTPManager.UriConfiguracion(usuario, secreto));
        Arrays.fill(secreto, (byte) 0);
        return new Resultado(200, resp);
    }

    public static Resultado confirmOrDisable(String usuario, boolean confirmar, String code)
    {
        String[] totp = ServerDb.obtenerTotp(usuario);
        if (totp == null)
            return error(404, "Usuario no encontrado");

        boolean activo = "1".equals(totp[1]);
        if (confirmar == activo)
            return error(409, confirmar ? "El doble factor ya esta activado" : "El doble factor no esta activado");

        byte[] secreto = TOTPManager.DescifrarSecreto(totp[0]);
        if (secreto == null)
            return error(400, "Primero hay que iniciar la configuracion del doble factor");

        if (!TOTPManager.ComprobarCodigo(usuario, secreto, code))
            return error(400, "Codigo de verificacion incorrecto");

        ServerDb.guardarTotp(usuario, confirmar ? totp[0] : null, confirmar);
        System.out.println("[2FA] " + usuario + (confirmar ? " activo" : " desactivo") + " el doble factor");
        return new Resultado(200, new JSONObject().put("ok", true).put("enabled", confirmar));
    }

    private static Resultado error(int status, String msg)
    {
        return new Resultado(status, new JSONObject().put("ok", false).put("error", msg));
    }
}
