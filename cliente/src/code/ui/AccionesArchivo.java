package ui;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

import org.json.JSONObject;

import cypher.RSA;
import service.ApiClient;
import service.ArchivoInfo;
import service.SessionManager;
import service.StreamManagerClient;

/**
 * Acciones que se pueden hacer sobre un archivo desde la interfaz:
 * descargar, compartir y eliminar.
 *
 * Esta clase NO implementa la comunicación ni el cifrado: solo llama a lo que
 * ya existe en service/ (ApiClient, StreamManagerClient) y en cypher/ (RSA).
 *
 * Todas las operaciones de red van dentro de un SwingWorker para que la
 * ventana no se quede congelada mientras se habla con el servidor:
 *   - doInBackground() -> se ejecuta en otro hilo (aquí va la red / el cifrado)
 *   - done()           -> vuelve al hilo de Swing (aquí se muestran los diálogos)
 */
public class AccionesArchivo {

    private final Component padre;     // ventana sobre la que se centran los diálogos
    private final Runnable alCambiar;  // se llama cuando la lista cambia (p. ej. tras borrar)

    // StreamManagerClient solo admite una descarga a la vez (usa un único outputStream)
    private boolean descargaEnCurso = false;

    public AccionesArchivo(Component padre, Runnable alCambiar) {
        this.padre = padre;
        this.alCambiar = alCambiar;
    }

    /* ============================ DESCARGAR ============================ */

    public void descargar(ArchivoInfo archivo) {

        if (descargaEnCurso) {
            mostrarInfo("Ya hay una descarga en curso. Espera a que termine.", "Descargar");
            return;
        }

        // 1. El usuario elige la carpeta donde guardar el archivo
        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle("¿Dónde quieres guardar \"" + archivo.nombre() + "\"?");
        selector.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        selector.setApproveButtonText("Guardar aquí");

        if (selector.showSaveDialog(padre) != JFileChooser.APPROVE_OPTION) {
            return; // ha cancelado
        }

        Path carpeta = selector.getSelectedFile().toPath();

        // 2. Si ya existe un archivo con ese nombre, preguntamos antes de sobrescribirlo
        if (Files.exists(carpeta.resolve(archivo.nombre()))) {
            int r = JOptionPane.showConfirmDialog(
                    padre,
                    "Ya existe \"" + archivo.nombre() + "\" en esa carpeta.\n¿Quieres sobrescribirlo?",
                    "Archivo existente",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (r != JOptionPane.YES_OPTION) return;
        }

        descargaEnCurso = true;

        // 3. Descarga + descifrado en segundo plano.
        //    StreamManagerClient.Download pide los metadatos, descifra la clave AES
        //    con nuestra clave privada RSA y va descifrando bloque a bloque.
        new SwingWorker<Path, Void>() {

            @Override
            protected Path doInBackground() {
                return StreamManagerClient.Download(archivo.id(), carpeta);
            }

            @Override
            protected void done() {
                descargaEnCurso = false;
                try {
                    Path destino = get();

                    if (destino == null) { // Download devuelve null si algo falla
                        mostrarError("No se pudo descargar \"" + archivo.nombre() + "\".", "Error al descargar");
                        return;
                    }

                    Object[] opciones = {"Abrir", "Cerrar"};
                    int r = JOptionPane.showOptionDialog(
                            padre,
                            "Archivo descargado en:\n" + destino.toAbsolutePath(),
                            "Descarga completada",
                            JOptionPane.DEFAULT_OPTION,
                            JOptionPane.INFORMATION_MESSAGE,
                            null, opciones, opciones[0]
                    );

                    if (r == 0) abrirArchivo(destino);

                } catch (Exception ex) {
                    mostrarError(mensajeDeError(ex), "Error al descargar");
                }
            }

        }.execute();
    }

    /* ============================ COMPARTIR ============================ */

    public void compartir(ArchivoInfo archivo) {

        String destino = JOptionPane.showInputDialog(
                padre,
                "¿Con qué usuario quieres compartir \"" + archivo.nombre() + "\"?",
                "Compartir archivo",
                JOptionPane.QUESTION_MESSAGE
        );

        if (destino == null) return; // ha cancelado
        destino = destino.trim();

        if (destino.isEmpty()) {
            mostrarError("Escribe un nombre de usuario.", "Compartir archivo");
            return;
        }
        if (destino.equals(SessionManager.getUserName())) {
            mostrarError("No puedes compartir un archivo contigo mismo.", "Compartir archivo");
            return;
        }

        final String usuarioDestino = destino;

        new SwingWorker<Void, Void>() {

            @Override
            protected Void doInBackground() throws Exception {
                Base64.Decoder b64dec = Base64.getDecoder();

                // 1. Pedimos los metadatos: traen la clave AES del archivo
                //    cifrada con NUESTRA clave pública RSA.
                JSONObject meta = new JSONObject(ApiClient.GetFileMetadata(archivo.id()));
                byte[] aesCifradaParaMi = b64dec.decode(meta.getString("aesKey"));

                // 2. La desciframos con nuestra clave privada -> clave AES en claro (solo en memoria)
                byte[] claveAES = RSA.Decode(aesCifradaParaMi, SessionManager.getPrivateKey());

                try {
                    // 3. Pedimos la clave pública del destinatario y la convertimos a objeto PublicKey
                    JSONObject usuario = new JSONObject(ApiClient.GetPublicKey(usuarioDestino));
                    byte[] pubBytes = b64dec.decode(usuario.getString("publicKey"));
                    PublicKey pubDestino = KeyFactory.getInstance("RSA")
                            .generatePublic(new X509EncodedKeySpec(pubBytes));

                    // 4. Volvemos a cifrar la MISMA clave AES, ahora con la clave pública del destinatario.
                    //    Así el archivo no se vuelve a cifrar ni se sube otra vez: solo se
                    //    añade una "copia" de la clave que únicamente él puede abrir.
                    byte[] aesParaDestino = RSA.Encode(claveAES, pubDestino);

                    // 5. Se la mandamos al servidor
                    ApiClient.ShareFile(archivo.id(), usuarioDestino,
                            Base64.getEncoder().encodeToString(aesParaDestino));

                } finally {
                    Arrays.fill(claveAES, (byte) 0); // borramos la clave AES de memoria
                }
                return null;
            }

            @Override
            protected void done() {
                try {
                    get(); // si hubo una excepción en doInBackground, salta aquí
                    mostrarInfo("\"" + archivo.nombre() + "\" se ha compartido con " + usuarioDestino + ".",
                            "Archivo compartido");
                } catch (Exception ex) {
                    mostrarError(mensajeDeError(ex), "Error al compartir");
                }
            }

        }.execute();
    }

    /* ============================ ELIMINAR ============================ */

    public void eliminar(ArchivoInfo archivo) {

        int r = JOptionPane.showConfirmDialog(
                padre,
                "¿Seguro que quieres eliminar \"" + archivo.nombre() + "\"?\nEsta acción no se puede deshacer.",
                "Eliminar archivo",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );

        if (r != JOptionPane.YES_OPTION) return;

        new SwingWorker<Void, Void>() {

            @Override
            protected Void doInBackground() {
                ApiClient.DeleteFile(archivo.id());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    alCambiar.run(); // recargamos la lista para que desaparezca
                } catch (Exception ex) {
                    mostrarError(mensajeDeError(ex), "Error al eliminar");
                }
            }

        }.execute();
    }

    /* ============================ AUXILIARES ============================ */

    private void abrirArchivo(Path ruta) {
        try {
            Desktop.getDesktop().open(ruta.toFile());
        } catch (Exception ex) {
            mostrarError("No se pudo abrir el archivo con el programa predeterminado.", "Abrir");
        }
    }

    /**
     * ApiClient lanza excepciones con textos del estilo:
     *   "Error en ShareFile: ... Error HTTP 400: {"ok":false,"error":"Usuario destino no valido"}"
     * Aquí buscamos ese JSON para enseñar al usuario solo el mensaje del servidor.
     */
    private String mensajeDeError(Exception ex) {
        Throwable t = ex;
        while (t != null) {
            String msg = t.getMessage();
            if (msg != null) {
                int i = msg.indexOf('{');
                if (i >= 0) {
                    try {
                        String error = new JSONObject(msg.substring(i)).optString("error", null);
                        if (error != null) return error;
                    } catch (Exception ignored) {}
                }
                if (msg.contains("ConnectException")) {
                    return "No se pudo conectar con el servidor.\n¿Está arrancado?";
                }
            }
            t = t.getCause();
        }
        return "Ha ocurrido un error inesperado.";
    }

    private void mostrarError(String mensaje, String titulo) {
        JOptionPane.showMessageDialog(padre, mensaje, titulo, JOptionPane.ERROR_MESSAGE);
    }

    private void mostrarInfo(String mensaje, String titulo) {
        JOptionPane.showMessageDialog(padre, mensaje, titulo, JOptionPane.INFORMATION_MESSAGE);
    }
}
