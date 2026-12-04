public class Main
{
    public static void main(String[] args)
    {
        try
        {
            ServerDb.inicializar();
            ServerDb.limpiarTokensCaducados();
            ComprobarConfig();
            ApiServer.Iniciar(8080);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }

    private static void ComprobarConfig() throws Exception
    {
        PasswordManager.ComprobarConfiguracion();
        JWTManager.ComprobarConfiguracion();
        RefreshTokenManager.ComprobarConfiguracion();
        TOTPManager.ComprobarConfiguracion();
    }
}
