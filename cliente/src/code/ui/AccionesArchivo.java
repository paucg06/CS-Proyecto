package ui;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import org.json.JSONObject;

import cypher.RSA;
import service.ApiClient;
import service.ArchivoInfo;
import service.SessionManager;
import service.StreamManagerClient;
import ui.components.BarraEstado;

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
    private BarraEstado barra;

    // StreamManagerClient solo admite una descarga a la vez (usa un único outputStream)
    private boolean descargaEnCurso = false;
    private boolean subidaEnCurso = false;

    public AccionesArchivo(Component padre, Runnable alCambiar) {
        this.padre = padre;
        this.alCambiar = alCambiar;
    }

    public void setBarraEstado(BarraEstado barra) {
        this.barra = barra;
    }


    public void seleccionarYSubir() {

        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle("Selecciona los archivos que quieres cifrar y subir");
        selector.setMultiSelectionEnabled(true);
        selector.setFileSelectionMode(JFileChooser.FILES_ONLY);
        selector.setApproveButtonText("Cifrar y subir");

        if (selector.showOpenDialog(padre) != JFileChooser.APPROVE_OPTION) {
            return; // ha cancelado
        }
        subir(Arrays.asList(selector.getSelectedFiles()));
    }

    public void subir(List<File> seleccion) {

        if (subidaEnCurso || descargaEnCurso) {
            mostrarInfo("Espera a que termine la transferencia en curso.", "Subir");
            return;
        }

        List<Path> archivos = new ArrayList<>();
        int carpetas = 0;
        for (File f : seleccion) {
            if (f.isFile()) archivos.add(f.toPath());
            else carpetas++;
        }
        if (archivos.isEmpty()) {
            mostrarError("Las carpetas no se pueden subir: selecciona archivos.", "Subir");
            return;
        }

        subidaEnCurso = true;

        new SwingWorker<List<String>, Object[]>() {

            private int correctos = 0;

            @Override
            protected List<String> doInBackground() {
                List<String> fallidos = new ArrayList<>();
                for (int i = 0; i < archivos.size(); i++) {
                    Path ruta = archivos.get(i);
                    String nombre = ruta.getFileName().toString();
                    String prefijo = archivos.size() > 1 ? "(" + (i + 1) + "/" + archivos.size() + ") " : "";
                    publish(new Object[]{prefijo + "Cifrando y subiendo «" + nombre + "»...", 0});

                    String fileId = StreamManagerClient.Upload(ruta, nombre, (hechos, total) ->
                            publish(new Object[]{prefijo + "Cifrando y subiendo «" + nombre + "»...",
                                    total == 0 ? 100 : (int) (hechos * 100 / total)}));

                    if (fileId == null) fallidos.add(nombre);
                    else correctos++;
                }
                return fallidos;
            }

            @Override
            protected void process(List<Object[]> avisos) {
                Object[] ultimo = avisos.get(avisos.size() - 1);
                progreso((String) ultimo[0], (Integer) ultimo[1]);
            }

            @Override
            protected void done() {
                subidaEnCurso = false;
                try {
                    List<String> fallidos = get();
                    alCambiar.run();
                    if (fallidos.isEmpty()) {
                        exito(correctos == 1
                                ? "Archivo cifrado, firmado y subido correctamente."
                                : correctos + " archivos cifrados, firmados y subidos correctamente.", null, null);
                    } else {
                        mostrarError("No se pudo subir: " + String.join(", ", fallidos)
                                + ".\nComprueba la conexión con el servidor.", "Error al subir");
                    }
                } catch (Exception ex) {
                    mostrarError(mensajeDeError(ex), "Error al subir");
                }
            }

        }.execute();

        if (carpetas > 0) {
            mostrarInfo("Se han ignorado " + carpetas + " carpeta(s): solo se pueden subir archivos.", "Subir");
        }
    }

    /* ============================ DESCARGAR ============================ */

    public void descargar(ArchivoInfo archivo) {

        if (descargaEnCurso || subidaEnCurso) {
            mostrarInfo("Ya hay una transferencia en curso. Espera a que termine.", "Descargar");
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
        new SwingWorker<Path, Integer>() {

            @Override
            protected Path doInBackground() {
                return StreamManagerClient.Download(archivo.id(), carpeta, (hechos, total) ->
                        publish(total == 0 ? 100 : (int) (hechos * 100 / total)));
            }

            @Override
            protected void process(List<Integer> avisos) {
                progreso("Descargando y descifrando «" + archivo.nombre() + "»...", avisos.get(avisos.size() - 1));
            }

            @Override
            protected void done() {
                descargaEnCurso = false;
                try {
                    Path destino = get();

                    if (destino == null) { // Download devuelve null si algo falla
                        String motivo = StreamManagerClient.getUltimoError();
                        mostrarError("No se pudo descargar \"" + archivo.nombre() + "\"."
                                + (motivo != null ? "\n" + motivo : ""), "Error al descargar");
                        return;
                    }

                    String firma = StreamManagerClient.isUltimaFirmaVerificada()
                            ? "Firma digital de " + (archivo.propietario().equals(SessionManager.getUserName()) ? "tu cuenta" : archivo.propietario()) + " verificada."
                            : "El archivo no tiene firma digital.";
                    exito("Descargado en " + destino.toAbsolutePath() + "\n" + firma, "Abrir", () -> abrirArchivo(destino));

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
        progreso("Compartiendo «" + archivo.nombre() + "» con " + usuarioDestino + "...", -1);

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
                    exito("«" + archivo.nombre() + "» se ha compartido con " + usuarioDestino + ".", null, null);
                } catch (Exception ex) {
                    String msg = mensajeDeError(ex);
                    if (msg.contains("Usuario no encontrado")) msg = "El usuario «" + usuarioDestino + "» no existe.";
                    else if (msg.contains("No se pudo compartir")) msg = usuarioDestino + " ya tiene acceso a este archivo.";
                    mostrarError(msg, "Error al compartir");
                }
            }

        }.execute();
    }

    /* ============================ ELIMINAR ============================ */

    public void eliminar(ArchivoInfo archivo) {

        int r = JOptionPane.showConfirmDialog(
                padre,
                "¿Seguro que quieres eliminar \"" + archivo.nombre() + "\"?\n"
                        + "También dejará de estar disponible para los usuarios con los que lo compartiste.\n"
                        + "Esta acción no se puede deshacer.",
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
                    exito("«" + archivo.nombre() + "» eliminado.", null, null);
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
        return ApiClient.MensajeError(ex);
    }

    private void progreso(String mensaje, int porcentaje) {
        if (barra != null) barra.progreso(mensaje, porcentaje);
    }

    private void exito(String mensaje, String accion, Runnable alAccion) {
        if (barra != null) barra.exito(mensaje, accion, alAccion);
        else mostrarInfo(mensaje, "Hecho");
    }

    private void mostrarError(String mensaje, String titulo) {
        if (barra != null) barra.ocultar();
        JOptionPane.showMessageDialog(padre, mensaje, titulo, JOptionPane.ERROR_MESSAGE);
    }

    private void mostrarInfo(String mensaje, String titulo) {
        JOptionPane.showMessageDialog(padre, mensaje, titulo, JOptionPane.INFORMATION_MESSAGE);
    }
}
