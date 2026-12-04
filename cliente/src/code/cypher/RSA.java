package cypher;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.MGF1ParameterSpec;

public class RSA {

    private static final String TRANSFORMACION = "RSA/ECB/OAEPPadding";
    private static final OAEPParameterSpec OAEP = new OAEPParameterSpec(
            "SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    private static final String ALG_FIRMA = "SHA256withRSA";

    //genera y devuelve el par de claves RSA
    public static KeyPair GenerarParDeClaves() {
        try {
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance("RSA");
            keyGen.initialize(2048);
            return keyGen.generateKeyPair();
        } catch (Exception e) {
            throw new RuntimeException("Error al generar claves RSA", e);
        }
    }

    //recibe las claves aes y las cifra
    public static byte[] Encode(byte[] claveAES, PublicKey clavePublica) {
        try {
            Cipher rsaCipher = Cipher.getInstance(TRANSFORMACION);
            rsaCipher.init(Cipher.ENCRYPT_MODE, clavePublica, OAEP);
            return rsaCipher.doFinal(claveAES);
        } catch (Exception e) {
            throw new RuntimeException("Error al cifrar la clave AES con RSA", e);
        }
    }

    public static byte[] Decode(byte[] claveAES, PrivateKey clavePrivada)
    {
        try{
            Cipher rsaCipher = Cipher.getInstance(TRANSFORMACION);
            rsaCipher.init(Cipher.DECRYPT_MODE, clavePrivada, OAEP);
            return rsaCipher.doFinal(claveAES);
        } catch(Exception e){
            throw new RuntimeException("Error al descifrar l clave AES con RSA", e);
        }
    }

    public static Signature IniciarFirma(PrivateKey clavePrivada)
    {
        try {
            Signature firma = Signature.getInstance(ALG_FIRMA);
            firma.initSign(clavePrivada);
            return firma;
        } catch (Exception e) {
            throw new RuntimeException("Error al preparar la firma digital", e);
        }
    }

    public static Signature IniciarVerificacion(PublicKey clavePublica)
    {
        try {
            Signature firma = Signature.getInstance(ALG_FIRMA);
            firma.initVerify(clavePublica);
            return firma;
        } catch (Exception e) {
            throw new RuntimeException("Error al preparar la verificacion de la firma", e);
        }
    }
}
