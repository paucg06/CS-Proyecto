public class Main
{
    public static void main(String[] args)
    {
        try
        {
            ServerDb.inicializar();
            ApiServer.Iniciar(8080);
            PasswordManager.ComprobarConfiguracion();
            ServerDb.limpiarTokensCaducados();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }
}