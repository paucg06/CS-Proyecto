package service;

// Datos de un archivo tal y como los devuelve el servidor
public record ArchivoInfo(String id, String nombre, String propietario, long tamano, String fecha)
{
    public ArchivoInfo(String id, String nombre, String propietario)
    {
        this(id, nombre, propietario, 0, "");
    }
}
