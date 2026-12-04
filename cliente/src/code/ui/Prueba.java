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

        JFrame ventana = new JFrame("Prueba");

        CardLayout cartas = new CardLayout();
        JPanel contenedor = new JPanel(cartas);

        // Se crea antes que el login porque el login necesita pasarle los archivos
        MainView mainView = new MainView(() -> cartas.show(contenedor, "LOGIN"));

        // Cuando MainView necesite refrescar la lista (p. ej. tras eliminar), vuelve a pedirla
        mainView.setAlRecargar(() -> cargarArchivos(mainView, ventana));

        // ===================== LOGIN =====================
        contenedor.add(new LoginView(
                () -> cartas.show(contenedor, "REGISTRO"),
                (usuario, contrasena) -> {

                    new SwingWorker<Boolean, Void>() {

                        @Override
                        protected Boolean doInBackground() throws Exception {
                            byte[][] partes = PasswordManager.SplitPass(new String(contrasena));
                            Arrays.fill(contrasena, '\0');

                            // 1. Login con la primera mitad
                            String authSecret = Base64.getEncoder().encodeToString(partes[0]);
                            String respuesta = ApiClient.Login(usuario, authSecret);

                            if (ApiClient.getJwtToken() == null) {
                                Arrays.fill(partes[1], (byte) 0);
                                return false; // credenciales incorrectas
                            }

                            // 2. Sacar los datos de la respuesta (vienen en Base64)
                            byte[] publicKeyBytes = Base64.getDecoder().decode(ApiClient.extraerCampo(respuesta, "publicKey"));
                            byte[] paquete = Base64.getDecoder().decode(ApiClient.extraerCampo(respuesta, "privateKeyEnc"));

                            // El servidor no guarda el IV aparte: en el registro lo pegamos delante
                            // de la clave cifrada -> paquete = [12 bytes IV][clave privada cifrada]
                            byte[] iv = Arrays.copyOfRange(paquete, 0, IV_LENGTH);
                            byte[] privateKeyEnc = Arrays.copyOfRange(paquete, IV_LENGTH, paquete.length);

                            // 3. Descifrar la clave privada con la segunda mitad
                            byte[] privateKeyBytes = AES.Decode(privateKeyEnc, partes[1], iv);
                            Arrays.fill(partes[1], (byte) 0);

                            // 4. Convertir los bytes en objetos de clave RSA
                            KeyFactory fabrica = KeyFactory.getInstance("RSA");
                            PrivateKey privateKey = fabrica.generatePrivate(new PKCS8EncodedKeySpec(privateKeyBytes));
                            PublicKey publicKey = fabrica.generatePublic(new X509EncodedKeySpec(publicKeyBytes));
                            Arrays.fill(privateKeyBytes, (byte) 0);

                            // 5. Guardar la sesión
                            return SessionManager.Login(usuario, privateKey, publicKey, ApiClient.getRefreshToken());
                        }

                        @Override
                        protected void done() {
                            try {
                                if (get()) {
                                    cartas.show(contenedor, "MAIN");
                                    cargarArchivos(mainView, ventana);
                                } else {
                                    JOptionPane.showMessageDialog(
                                            ventana,
                                            "Usuario o contraseña incorrectos.",
                                            "Error de acceso",
                                            JOptionPane.ERROR_MESSAGE
                                    );
                                }
                            } catch (Exception ex) {
                                JOptionPane.showMessageDialog(
                                        ventana,
                                        "No se pudo conectar con el servidor.\n¿Está arrancado?",
                                        "Error de conexión",
                                        JOptionPane.ERROR_MESSAGE
                                );
                            }
                        }

                    }.execute();
                }
        ), "LOGIN");

        // ===================== REGISTRO =====================
        contenedor.add(new RegisterView(
                () -> cartas.show(contenedor, "LOGIN"),
                (usuario, contrasena) -> {

                    new SwingWorker<String, Void>() {

                        @Override
                        protected String doInBackground() {
                            byte[][] partes = PasswordManager.SplitPass(new String(contrasena));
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
                            String respuesta = ApiClient.Register(
                                    usuario,
                                    b64.encodeToString(partes[0]),                       // authSecret
                                    b64.encodeToString(claves.getPublic().getEncoded()), // clave pública
                                    b64.encodeToString(paquete)                          // IV + clave privada cifrada
                            );

                            // 4. null si fue bien; si no, el mensaje de error del servidor
                            JSONObject json = new JSONObject(respuesta);
                            return json.optBoolean("ok") ? null : json.optString("error", "Error desconocido");
                        }

                        @Override
                        protected void done() {
                            try {
                                String error = get();
                                if (error == null) {
                                    JOptionPane.showMessageDialog(
                                            ventana,
                                            "Cuenta creada. Ya puedes iniciar sesión.",
                                            "Registro completado",
                                            JOptionPane.INFORMATION_MESSAGE
                                    );
                                    cartas.show(contenedor, "LOGIN");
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
                                        "No se pudo conectar con el servidor.\n¿Está arrancado?",
                                        "Error de conexión",
                                        JOptionPane.ERROR_MESSAGE
                                );
                            }
                        }

                    }.execute();
                }
        ), "REGISTRO");

        // ===================== PRINCIPAL =====================
        contenedor.add(mainView, "MAIN");

        ventana.add(contenedor);
        ventana.setSize(700, 450);
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        ventana.setVisible(true);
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
                            f.getString("owner")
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
                            "No se pudieron cargar los archivos.",
                            "Error",
                            JOptionPane.ERROR_MESSAGE
                    );
                }
            }

        }.execute();
    }
}