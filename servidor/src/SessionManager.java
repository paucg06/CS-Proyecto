import java.util.HashMap;
import java.util.Map;


public class SessionManager
{
    private static final int MAX_FALLOS = 5;
    private static final long BLOQUEO_MS = 5L * 60 * 1000;   // 5 minutos

    private static class Fallos
    {
        int cuenta = 0;
        long bloqueadoHasta = 0;
    }

    private static final Map<String, Fallos> fallos = new HashMap<>(); // acceso siempre synchronized

    public static synchronized boolean bloqueado(String usuario)
    {
        Fallos f = fallos.get(usuario);
        if (f == null || f.cuenta < MAX_FALLOS)
        {
            return false;
        }
        if (System.currentTimeMillis() >= f.bloqueadoHasta)
        {
            fallos.remove(usuario); // el bloqueo ha terminado
            return false;
        }
        return true;
    }

    public static synchronized void registrarFallo(String usuario)
    {
        Fallos f = fallos.computeIfAbsent(usuario, k -> new Fallos());
        f.cuenta++;
        if (f.cuenta >= MAX_FALLOS)
        {
            f.bloqueadoHasta = System.currentTimeMillis() + BLOQUEO_MS;
        }
    }

    public static synchronized void limpiarFallos(String usuario)
    {
        fallos.remove(usuario);
    }
}
