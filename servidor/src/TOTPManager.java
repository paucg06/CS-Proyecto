import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class TOTPManager
{
    private static final int DIGITOS = 6;
    private static final int PERIODO = 30;
    private static final int VENTANA = 1;
    private static final String EMISOR = "MiCloud";
    private static final char[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

    private static byte[] SECRET = null;

    private static final Map<String, Long> ultimoPaso = new ConcurrentHashMap<>();

    public static byte[] GenerarSecreto()
    {
        return RandKeyGenerator.GenKey(20);
    }

    public static boolean ComprobarCodigo(String usuario, byte[] secreto, String codigo)
    {
        if (secreto == null || codigo == null)
            return false;
        codigo = codigo.replace(" ", "").trim();
        if (!codigo.matches("\\d{" + DIGITOS + "}"))
            return false;

        long pasoActual = Instant.now().getEpochSecond() / PERIODO;
        for (int i = -VENTANA; i <= VENTANA; i++)
        {
            long paso = pasoActual + i;
            String esperado = CalcularCodigo(secreto, paso);
            if (java.security.MessageDigest.isEqual(esperado.getBytes(StandardCharsets.US_ASCII), codigo.getBytes(StandardCharsets.US_ASCII)))
            {
                Long anterior = ultimoPaso.get(usuario);
                if (anterior != null && paso <= anterior)
                    return false;
                ultimoPaso.put(usuario, paso);
                return true;
            }
        }
        return false;
    }

    public static String CalcularCodigo(byte[] secreto, long paso)
    {
        try
        {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secreto, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(paso).array());
            int offset = h[h.length - 1] & 0x0F;
            int binario = ((h[offset] & 0x7F) << 24) | ((h[offset + 1] & 0xFF) << 16)
                        | ((h[offset + 2] & 0xFF) << 8) | (h[offset + 3] & 0xFF);
            int codigo = binario % 1_000_000;
            return String.format("%06d", codigo);
        }
        catch (Exception e)
        {
            throw new IllegalStateException("No se pudo calcular el codigo TOTP", e);
        }
    }

    public static String Base32(byte[] datos)
    {
        StringBuilder sb = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : datos)
        {
            buffer = (buffer << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5)
            {
                sb.append(BASE32[(buffer >>> (bits - 5)) & 31]);
                bits -= 5;
            }
        }
        if (bits > 0)
            sb.append(BASE32[(buffer << (5 - bits)) & 31]);
        return sb.toString();
    }

    public static String UriConfiguracion(String usuario, byte[] secreto)
    {
        String etiqueta = URLEncoder.encode(EMISOR + ":" + usuario, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + etiqueta + "?secret=" + Base32(secreto) + "&issuer=" + EMISOR
                + "&algorithm=SHA1&digits=" + DIGITOS + "&period=" + PERIODO;
    }

    public static String CifrarSecreto(byte[] secreto)
    {
        try
        {
            byte[] iv = RandKeyGenerator.GenKey(12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(GetSECURITY(), "AES"), new GCMParameterSpec(128, iv));
            byte[] cifrado = c.doFinal(secreto);
            byte[] paquete = new byte[iv.length + cifrado.length];
            System.arraycopy(iv, 0, paquete, 0, iv.length);
            System.arraycopy(cifrado, 0, paquete, iv.length, cifrado.length);
            return Base64.getEncoder().encodeToString(paquete);
        }
        catch (Exception e)
        {
            throw new IllegalStateException("No se pudo cifrar el secreto 2FA", e);
        }
    }

    public static byte[] DescifrarSecreto(String paqueteB64)
    {
        try
        {
            if (paqueteB64 == null || paqueteB64.isBlank())
                return null;
            byte[] paquete = Base64.getDecoder().decode(paqueteB64);
            byte[] iv = Arrays.copyOfRange(paquete, 0, 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(GetSECURITY(), "AES"), new GCMParameterSpec(128, iv));
            return c.doFinal(paquete, 12, paquete.length - 12);
        }
        catch (Exception e)
        {
            System.err.println("[TOTPManager] No se pudo descifrar el secreto 2FA: " + e.getMessage());
            return null;
        }
    }

    public static void ComprobarConfiguracion() throws Exception
    {
        if (GetSECURITY() == null)
            throw new Exception("No se ha podido leer la clave TOTP del entorno");
    }

    private static synchronized byte[] GetSECURITY()
    {
        if (SECRET == null)
        {
            byte[] decoded = Base64.getDecoder().decode(EnvConfig.get("TOTP_SECURITY_KEY"));
            if (decoded.length < 16)
                throw new IllegalStateException("TOTP_SECURITY_KEY debe tener al menos 16 bytes decodificados");
            SECRET = Arrays.copyOf(decoded, 16);
        }
        return SECRET;
    }
}