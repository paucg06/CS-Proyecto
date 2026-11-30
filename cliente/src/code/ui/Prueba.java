package ui;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.Base64;

import cypher.PasswordManager;
import service.ApiClient;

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
                        protected Boolean doInBackground() {
                            byte[][] partes = PasswordManager.SplitPass(new String(contrasena));
                            Arrays.fill(contrasena, '\0');

                            String authSecret = Base64.getEncoder().encodeToString(partes[0]);

                            ApiClient.Login(usuario, authSecret); // esto da el refresh token, se guarda en la BD y dura sesión/7 días

                            return ApiClient.getJwtToken() != null; // se consigue con el refresh, se usa para las peticiones y dura 10 minutos
                        }

                        @Override
                        protected void done() {
                            try {
                                if (get()) {
                                    cartas.show(contenedor, "MAIN");

                                    // 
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