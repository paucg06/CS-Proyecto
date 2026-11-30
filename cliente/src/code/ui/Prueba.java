package ui;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.Base64;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

import cypher.AES;
import cypher.PasswordManager;
import service.ApiClient;
import service.SessionManager;

public class Prueba {
    public static void main(String[] args) {

        JFrame ventana = new JFrame("Prueba");

        CardLayout cartas = new CardLayout();
        JPanel contenedor = new JPanel(cartas);

        contenedor.add(new LoginView(
                () -> cartas.show(contenedor, "REGISTRO"),
                (usuario, contrasena) -> {

                    new SwingWorker<Boolean, Void>() {

                        @Override
                        protected Boolean doInBackground() throws Exception {
                            byte[][] partes = PasswordManager.SplitPass(new String(contrasena));
                            Arrays.fill(contrasena, '\0');

                            // Login con la primera mitad
                            String authSecret = Base64.getEncoder().encodeToString(partes[0]);
                            String respuesta = ApiClient.Login(usuario, authSecret);

                            if (ApiClient.getJwtToken() == null) {
                                Arrays.fill(partes[1], (byte) 0);
                                return false; // credenciales incorrectas
                            }

                            // Sacar los datos de la respuesta (vienen en Base64)
                            byte[] publicKeyBytes = Base64.getDecoder().decode(ApiClient.extraerCampo(respuesta, "publicKey"));
                            byte[] privateKeyEnc = Base64.getDecoder().decode(ApiClient.extraerCampo(respuesta, "privateKeyEnc"));
                            byte[] iv = Base64.getDecoder().decode(ApiClient.extraerCampo(respuesta, "iv"));

                            // Descifrar la clave privada con la segunda mitad
                            byte[] privateKeyBytes = AES.Decode(privateKeyEnc, partes[1], iv);
                            Arrays.fill(partes[1], (byte) 0);

                            // Convertir los bytes en objetos de clave RSA
                            KeyFactory fabrica = KeyFactory.getInstance("RSA");
                            PrivateKey privateKey = fabrica.generatePrivate(new PKCS8EncodedKeySpec(privateKeyBytes));
                            PublicKey publicKey = fabrica.generatePublic(new X509EncodedKeySpec(publicKeyBytes));
                            Arrays.fill(privateKeyBytes, (byte) 0);

                            // Guardar la sesión
                            return SessionManager.Login(usuario, privateKey, publicKey, ApiClient.getRefreshToken());
                        }

                        @Override
                        protected void done() {
                            try {
                                if (get()) {
                                    cartas.show(contenedor, "MAIN");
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

        contenedor.add(new RegisterView(
                () -> cartas.show(contenedor, "LOGIN")
        ), "REGISTRO");

        contenedor.add(new MainView(
                () -> cartas.show(contenedor, "LOGIN")
        ), "MAIN");

        ventana.add(contenedor);
        ventana.setSize(700, 450);
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        ventana.setVisible(true);
    }
}