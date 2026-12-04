package cypher;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class SeguridadContrasena
{
    public static final int LONGITUD_MINIMA = 10;

    private static final String MAYUSCULAS = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String MINUSCULAS = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITOS = "23456789";
    private static final String SIMBOLOS = "!@#$%&*?-_+=.";

    private static final Set<String> COMUNES = Set.of(
            "123456", "123456789", "12345678", "password", "qwerty", "abc123", "111111", "123123",
            "contrasena", "contraseña", "admin", "iloveyou", "000000", "qwerty123", "password1",
            "1q2w3e4r", "654321", "superman", "dragon", "monkey", "letmein", "football", "welcome",
            "hola123", "barcelona", "madrid", "realmadrid", "alicante", "españa", "espana", "usuario");

    private static final SecureRandom random = new SecureRandom();

    public record Resultado(int puntuacion, String nivel, List<String> sugerencias, double entropiaBits, boolean aceptable) {}

    public static Resultado Evaluar(char[] password, String usuario)
    {
        List<String> sugerencias = new ArrayList<>();
        int len = password.length;
        boolean mayus = false, minus = false, digito = false, simbolo = false;
        int repeticiones = 0, secuencias = 0;

        for (int i = 0; i < len; i++)
        {
            char c = password[i];
            if (Character.isUpperCase(c)) mayus = true;
            else if (Character.isLowerCase(c)) minus = true;
            else if (Character.isDigit(c)) digito = true;
            else simbolo = true;

            if (i >= 2 && password[i] == password[i - 1] && password[i] == password[i - 2])
                repeticiones++;
            if (i >= 2 && password[i] - password[i - 1] == 1 && password[i - 1] - password[i - 2] == 1)
                secuencias++;
        }

        int alfabeto = (mayus ? 26 : 0) + (minus ? 26 : 0) + (digito ? 10 : 0) + (simbolo ? 33 : 0);
        double entropia = alfabeto == 0 ? 0 : len * (Math.log(alfabeto) / Math.log(2));
        entropia -= (repeticiones + secuencias) * 4;

        String texto = new String(password).toLowerCase(Locale.ROOT);
        boolean comun = COMUNES.contains(texto);
        for (String c : COMUNES)
        {
            if (c.length() >= 6 && texto.contains(c))
                comun = true;
        }
        boolean contieneUsuario = usuario != null && usuario.length() >= 3 && texto.contains(usuario.toLowerCase(Locale.ROOT));
        if (comun || contieneUsuario)
            entropia = Math.min(entropia, 20);

        int clases = (mayus ? 1 : 0) + (minus ? 1 : 0) + (digito ? 1 : 0) + (simbolo ? 1 : 0);

        if (len < LONGITUD_MINIMA) sugerencias.add("Usa al menos " + LONGITUD_MINIMA + " caracteres (mejor 14 o más)");
        if (!mayus) sugerencias.add("Añade alguna letra mayúscula");
        if (!minus) sugerencias.add("Añade alguna letra minúscula");
        if (!digito) sugerencias.add("Incluye algún número");
        if (!simbolo) sugerencias.add("Incluye algún símbolo (!@#$%&*?)");
        if (repeticiones > 0) sugerencias.add("Evita repetir el mismo carácter (aaa, 111...)");
        if (secuencias > 0) sugerencias.add("Evita secuencias como abc o 123");
        if (comun) sugerencias.add("Es una contraseña muy común: elige otra");
        if (contieneUsuario) sugerencias.add("No incluyas tu nombre de usuario");
        if (sugerencias.isEmpty() && len < 14) sugerencias.add("Bien. Una frase larga es todavía más segura");

        entropia = Math.max(0, entropia);
        int puntuacion;
        if (entropia < 28) puntuacion = 0;
        else if (entropia < 40) puntuacion = 1;
        else if (entropia < 60) puntuacion = 2;
        else if (entropia < 80) puntuacion = 3;
        else puntuacion = 4;

        boolean aceptable = len >= LONGITUD_MINIMA && clases >= 3 && !comun && !contieneUsuario && puntuacion >= 2;
        if (!aceptable && puntuacion > 1) puntuacion = 1;

        String[] niveles = {"Muy débil", "Débil", "Aceptable", "Fuerte", "Muy fuerte"};
        return new Resultado(puntuacion, niveles[puntuacion], sugerencias, entropia, aceptable);
    }

    public static char[] Generar(int longitud)
    {
        longitud = Math.max(longitud, 12);
        String todos = MAYUSCULAS + MINUSCULAS + DIGITOS + SIMBOLOS;
        char[] result = new char[longitud];
        result[0] = MAYUSCULAS.charAt(random.nextInt(MAYUSCULAS.length()));
        result[1] = MINUSCULAS.charAt(random.nextInt(MINUSCULAS.length()));
        result[2] = DIGITOS.charAt(random.nextInt(DIGITOS.length()));
        result[3] = SIMBOLOS.charAt(random.nextInt(SIMBOLOS.length()));
        for (int i = 4; i < longitud; i++)
            result[i] = todos.charAt(random.nextInt(todos.length()));

        for (int i = longitud - 1; i > 0; i--)
        {
            int j = random.nextInt(i + 1);
            char t = result[i];
            result[i] = result[j];
            result[j] = t;
        }
        return result;
    }
}
