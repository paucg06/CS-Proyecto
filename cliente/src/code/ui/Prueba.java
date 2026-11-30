package ui;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;

public class Prueba {
    public static void main(String[] args) {

        JFrame ventana = new JFrame("Prueba");

        CardLayout cartas = new CardLayout();
        JPanel contenedor = new JPanel(cartas);

        contenedor.add(new LoginView(
                () -> cartas.show(contenedor, "REGISTRO"),
                (usuario, contrasena) -> {
                        System.out.println("Login con usuario: " + usuario);
                        System.out.println("Longitud contraseña " + contrasena.length);

                        Arrays.fill(contrasena, '\0'); // borra la contraseña de memoria

                        cartas.show(contenedor, "MAIN");
                }
        ));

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