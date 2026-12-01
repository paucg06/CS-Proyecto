public class Main
{
    public static void main(String[] args)
    {
        try
        {
            ServerDb.inicializar();
            PasswordManager.ComprobarConfiguracion();
            ServerDb.limpiarTokensCaducados();
            ApiServer.Iniciar(8080);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }
}