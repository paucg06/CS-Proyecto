package ui;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

import org.json.JSONArray;
import org.json.JSONObject;

import cypher.AES;
import cypher.PasswordManager;
import cypher.RSA;
import cypher.RandKeyGenerator;
import service.ApiClient;
import service.ArchivoInfo;
import service.SessionManager;

public class Prueba {

    private static final int IV_LENGTH = 12; // AES-GCM usa IV de 12 bytes

    public static void main(String[] args) {
        SwingUtilities.invokeLater(Prueba::crearVentana);
    }

    private static void crearVentana() {

        Tema.aplicarGlobal();

        JFrame ventana = new JFrame("MiCloud · Servicio seguro de contenidos multimedia");
        ventana.setIconImage(Tema.iconoVentana());

        CardLayout cartas = new CardLayout();
        JPanel contenedor = new JPanel(cartas);

        LoginView[] login = new LoginView[1];
        RegisterView[] registro = new RegisterView[1];
        MainView[] principal = new MainView[1];

        Runnable cerrarSesion = () -> {
            String usuario = SessionManager.getUserName();
            new SwingWorker<Void, Void>() {
                @Override
                protected Void doInBackground() {
                    try {
                        ApiClient.Logout();
                    } catch (Exception ignored) {}
                    SessionManager.Logout();
                    return null;
                }

                @Override
                protected void done() {
                    principal[0].limpiar();
                    login[0].limpiar(usuario);
                    cartas.show(contenedor, "LOGIN");
                }
            }.execute();
        };

        // Se crea antes que el login porque el login necesita pasarle los archivos
        MainView mainView = new MainView(cerrarSesion);
        principal[0] = mainView;

        // Cuando MainView necesite refrescar la lista (p. ej. tras eliminar), vuelve a pedirla
        mainView.setAlRecargar(() -> cargarArchivos(mainView, ventana));

        // ===================== LOGIN =====================
        login[0] = new LoginView(
                () -> cartas.show(contenedor, "REGISTRO"),
                (usuario, contrasena) -> {

                    login[0].setCargando(true);

                    new SwingWorker<String, Void>() {

                        @Override
                        protected String doInBackground() throws Exception {
                            byte[][] partes = PasswordManager.SplitPass(contrasena);
                            Arrays.fill(contrasena, '\0');

                            try {
                                // 1. Login con la primera mitad
                                String authSecret = Base64.getEncoder().encodeToString(partes[0]);
                                JSONObject respuesta = new JSONObject(ApiClient.Login(usuario, authSecret));

                                String error = null;
                                for (int intento = 0; respuesta.optBoolean("need2fa") && intento < 3; intento++) {
                                    String mensaje = intento == 0 ? null : respuesta.optString("error", null);
                                    String codigo = pedirCodigoEnPantalla(ventana, mensaje);
                                    if (codigo == null) return "";
                                    respuesta = new JSONObject(ApiClient.Login(usuario, authSecret, codigo));
                                }

                                if (!respuesta.optBoolean("ok")) {
                                    error = respuesta.optString("error", "Usuario o contraseña incorrectos.");
                                    if (error.startsWith("Usuario o contrasena")) error = "Usuario o contraseña incorrectos.";
                                    if (error.startsWith("Demasiados")) error = "Demasiados intentos fallidos. Espera 5 minutos.";
                                    return error;
                                }

                                // 2. Sacar los datos de la respuesta (vienen en Base64)
                                String jwt = respuesta.getString("jwt");
                                String refreshToken = respuesta.getString("refreshToken");
                                byte[] publicKeyBytes = Base64.getDecoder().decode(respuesta.getString("publicKey"));
                                byte[] paquete = Base64.getDecoder().decode(respuesta.getString("privateKeyEnc"));

                                // El servidor no guarda el IV aparte: en el registro lo pegamos delante
                                // de la clave cifrada -> paquete = [12 bytes IV][clave privada cifrada]
                                byte[] iv = Arrays.copyOfRange(paquete, 0, IV_LENGTH);
                                byte[] privateKeyEnc = Arrays.copyOfRange(paquete, IV_LENGTH, paquete.length);

                                // 3. Descifrar la clave privada con la segunda mitad
                                byte[] privateKeyBytes = AES.Decode(privateKeyEnc, partes[1], iv);

                                // 4. Convertir los bytes en objetos de clave RSA
                                KeyFactory fabrica = KeyFactory.getInstance("RSA");
                                PrivateKey privateKey = fabrica.generatePrivate(new PKCS8EncodedKeySpec(privateKeyBytes));
                                PublicKey publicKey = fabrica.generatePublic(new X509EncodedKeySpec(publicKeyBytes));
                                Arrays.fill(privateKeyBytes, (byte) 0);

                                // 5. Guardar la sesión
                                if (!SessionManager.Login(usuario, privateKey, publicKey, refreshToken, jwt)) {
                                    return "No se pudo iniciar la sesión.";
                                }
                                SessionManager.setDosFactores(respuesta.optBoolean("twoFactor"));
                                return null;
                            } finally {
                                Arrays.fill(partes[0], (byte) 0);
                                Arrays.fill(partes[1], (byte) 0);
                            }
                        }

                        @Override
                        protected void done() {
                            login[0].setCargando(false);
                            try {
                                String error = get();
                                if (error == null) {
                                    login[0].limpiar(null);
                                    cartas.show(contenedor, "MAIN");
                                    cargarArchivos(mainView, ventana);
                                } else if (!error.isEmpty()) {
                                    JOptionPane.showMessageDialog(
                                            ventana,
                                            error,
                                            "Error de acceso",
                                            JOptionPane.ERROR_MESSAGE
                                    );
                                }
                            } catch (Exception ex) {
                                JOptionPane.showMessageDialog(
                                        ventana,
                                        ApiClient.MensajeError(ex),
                                        "Error de conexión",
                                        JOptionPane.ERROR_MESSAGE
                                );
                            }
                        }

                    }.execute();
                }
        );
        contenedor.add(login[0], "LOGIN");

        // ===================== REGISTRO =====================
        registro[0] = new RegisterView(
                () -> cartas.show(contenedor, "LOGIN"),
                (usuario, contrasena) -> {

                    boolean quiere2FA = registro[0].quiereDosFactores();
                    registro[0].setCargando(true);

                    new SwingWorker<String, Void>() {

                        @Override
                        protected String doInBackground() {
                            byte[][] partes = PasswordManager.SplitPass(contrasena);
                            Arrays.fill(contrasena, '\0');

                            // 1. Generar un par de claves RSA nuevo
                            KeyPair claves = RSA.GenerarParDeClaves();

                            // 2. Cifrar la clave privada con la segunda mitad
                            byte[] iv = RandKeyGenerator.GenKey(IV_LENGTH);
                            byte[] privateKeyBytes = claves.getPrivate().getEncoded();
                            byte[] privateKeyEnc = AES.Encode(privateKeyBytes, partes[1], iv);
                            Arrays.fill(privateKeyBytes, (byte) 0);
                            Arrays.fill(partes[1], (byte) 0);

                            // El IV no es secreto pero hace falta para descifrar. Como la API no tiene
                            // campo "iv", lo pegamos delante: paquete = [12 bytes IV][clave privada cifrada]
                            // (es el mismo formato que usa StreamManagerClient con cada bloque)
                            byte[] paquete = new byte[IV_LENGTH + privateKeyEnc.length];
                            System.arraycopy(iv, 0, paquete, 0, IV_LENGTH);
                            System.arraycopy(privateKeyEnc, 0, paquete, IV_LENGTH, privateKeyEnc.length);

                            // 3. Enviarlo todo en Base64 (el salt lo genera el servidor)
                            Base64.Encoder b64 = Base64.getEncoder();
                            String authSecret = b64.encodeToString(partes[0]);
                            Arrays.fill(partes[0], (byte) 0);
                            String respuesta = ApiClient.Register(
                                    usuario,
                                    authSecret,
                                    b64.encodeToString(claves.getPublic().getEncoded()), // clave pública
                                    b64.encodeToString(paquete)
                            );

                            // 4. null si fue bien; si no, el mensaje de error del servidor
                            JSONObject json = new JSONObject(respuesta);
                            if (!json.optBoolean("ok")) {
                                return json.optString("error", "Error desconocido");
                            }

                            if (quiere2FA) {
                                JSONObject login = new JSONObject(ApiClient.Login(usuario, authSecret));
                                if (!login.optBoolean("ok")) {
                                    return "Cuenta creada, pero no se pudo configurar el doble factor. Puedes activarlo desde «Seguridad».";
                                }
                                SessionManager.setTemporalSession(
                                        usuario,
                                        login.getString("refreshToken"),
                                        login.getString("jwt")
                                );
                            }
                            return null;
                        }

                        @Override
                        protected void done() {
                            registro[0].setCargando(false);
                            try {
                                String error = get();
                                if (error == null) {
                                    String usuarioCreado = usuario;
                                    registro[0].limpiar();
                                    Runnable irAlLogin = () -> new SwingWorker<Void, Void>() {
                                        @Override
                                        protected Void doInBackground() {
                                            if (SessionManager.getRefreshToken() != null) {
                                                try { ApiClient.Logout(); } catch (Exception ignored) {}
                                                SessionManager.Logout();
                                            }
                                            return null;
                                        }

                                        @Override
                                        protected void done() {
                                            SessionManager.setDosFactores(false);
                                            login[0].limpiar(usuarioCreado);
                                            cartas.show(contenedor, "LOGIN");
                                        }
                                    }.execute();

                                    if (quiere2FA) {
                                        DialogoDosFactores.configurar(ventana, irAlLogin);
                                    } else {
                                        JOptionPane.showMessageDialog(
                                                ventana,
                                                "Cuenta creada. Ya puedes iniciar sesión.",
                                                "Registro completado",
                                                JOptionPane.INFORMATION_MESSAGE
                                        );
                                        irAlLogin.run();
                                    }
                                } else {
                                    JOptionPane.showMessageDialog(
                                            ventana,
                                            error,
                                            "Error en el registro",
                                            JOptionPane.ERROR_MESSAGE
                                    );
                                }
                            } catch (Exception ex) {
                                JOptionPane.showMessageDialog(
                                        ventana,
                                        ApiClient.MensajeError(ex),
                                        "Error de conexión",
                                        JOptionPane.ERROR_MESSAGE
                                );
                            }
                        }

                    }.execute();
                }
        );
        contenedor.add(registro[0], "REGISTRO");

        // ===================== PRINCIPAL =====================
        contenedor.add(mainView, "MAIN");

        ventana.add(contenedor);
        ventana.setSize(1220, 780);
        ventana.setMinimumSize(new Dimension(1040, 680));
        ventana.setLocationRelativeTo(null);
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        ventana.setVisible(true);
    }

    private static String pedirCodigoEnPantalla(JFrame ventana, String error) throws Exception {
        String[] codigo = {null};
        SwingUtilities.invokeAndWait(() -> codigo[0] = DialogoDosFactores.pedirCodigo(
                ventana,
                "Verificación en dos pasos",
                "Abre tu app de autenticación e introduce el código de 6 dígitos de MiCloud.",
                error));
        return codigo[0];
    }

    // Pide al servidor los archivos del usuario y se los pasa a MainView
    private static void cargarArchivos(MainView mainView, JFrame ventana) {

        new SwingWorker<List<ArchivoInfo>, Void>() {

            @Override
            protected List<ArchivoInfo> doInBackground() {
                JSONObject json = new JSONObject(ApiClient.ListFiles());

                if (!json.optBoolean("ok")) {
                    throw new IllegalStateException(json.optString("error", "Error desconocido"));
                }

                List<ArchivoInfo> archivos = new ArrayList<>();
                JSONArray files = json.getJSONArray("files");

                for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.getJSONObject(i);
                    archivos.add(new ArchivoInfo(
                            String.valueOf(f.get("id")),
                            f.getString("fileName"),
                            f.getString("owner"),
                            f.optLong("size", 0),
                            f.optString("date", "")
                    ));
                }
                return archivos;
            }

            @Override
            protected void done() {
                try {
                    mainView.mostrarArchivos(get(), SessionManager.getUserName());
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(
                            ventana,
                            "No se pudieron cargar los archivos.\n" + ApiClient.MensajeError(ex),
                            "Error",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }

        }.execute();
    }
}
