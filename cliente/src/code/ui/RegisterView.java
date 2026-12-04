package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.geom.RoundRectangle2D;
import java.util.Arrays;
import java.util.function.BiConsumer;

import cypher.SeguridadContrasena;

public class RegisterView extends JPanel {

    private JTextField campoUsuario;
    private JPasswordField campoContrasena;
    private JPasswordField campoRepetirContrasena;
    private JCheckBox casillaDosFactores;

    private Tema.Boton botonRegistrar;
    private Tema.Boton botonVolverLogin;

    private final MedidorFortaleza medidor = new MedidorFortaleza();
    private final JLabel nivel = Tema.etiqueta(" ", Font.BOLD, 12, Tema.TEXTO_SUAVE);
    private final JLabel sugerencias = Tema.etiqueta(" ", Font.PLAIN, 12, Tema.TEXTO_SUAVE);
    private final JLabel coincidencia = Tema.etiqueta(" ", Font.PLAIN, 12, Tema.TEXTO_SUAVE);

    public RegisterView(Runnable alVolverLogin, BiConsumer<String, char[]> alRegistrar) {

        setLayout(new BorderLayout());
        setBackground(Tema.SUPERFICIE);

        // TARJETA PRINCIPAL
        JPanel tarjeta = new JPanel();
        tarjeta.setLayout(new BoxLayout(tarjeta, BoxLayout.Y_AXIS));
        tarjeta.setOpaque(false);
        tarjeta.setBorder(new EmptyBorder(24, 20, 24, 20));
        tarjeta.setPreferredSize(new Dimension(400, 720));

        JLabel logo = Tema.etiqueta("  MiCloud", Font.BOLD, 17, Tema.TEXTO);
        logo.setIcon(new Tema.Icono("nube", 22, Tema.TEXTO));
        logo.setAlignmentX(Component.LEFT_ALIGNMENT);

        // TÍTULO
        JLabel titulo = Tema.etiqueta("Crear cuenta", Font.BOLD, 24, Tema.TEXTO);
        titulo.setAlignmentX(Component.LEFT_ALIGNMENT);

        // SUBTÍTULO
        JLabel subtitulo = Tema.etiqueta("Elige un nombre de usuario y una contraseña", Font.PLAIN, 13.5f, Tema.TEXTO_SUAVE);
        subtitulo.setAlignmentX(Component.LEFT_ALIGNMENT);

        // USUARIO
        JLabel etiquetaUsuario = crearEtiqueta("Nombre de usuario");
        campoUsuario = Tema.campoTexto("3-32 caracteres: letras, números, . - _");

        // CONTRASEÑA
        JPanel filaEtiquetaContrasena = new JPanel(new BorderLayout());
        filaEtiquetaContrasena.setOpaque(false);
        filaEtiquetaContrasena.setAlignmentX(Component.LEFT_ALIGNMENT);
        filaEtiquetaContrasena.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        filaEtiquetaContrasena.add(crearEtiqueta("Contraseña"), BorderLayout.WEST);
        Tema.Boton generar = new Tema.Boton("Generar contraseña segura", new Tema.Icono("varita", 14, Tema.PRIMARIO), Tema.Estilo.ENLACE);
        generar.setFont(Tema.fuente(Font.BOLD, 12.5f));
        filaEtiquetaContrasena.add(generar, BorderLayout.EAST);

        campoContrasena = Tema.campoPassword("Mínimo " + SeguridadContrasena.LONGITUD_MINIMA + " caracteres");

        JPanel filaMedidor = new JPanel(new BorderLayout(10, 0));
        filaMedidor.setOpaque(false);
        filaMedidor.setAlignmentX(Component.LEFT_ALIGNMENT);
        filaMedidor.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
        filaMedidor.add(medidor, BorderLayout.CENTER);
        nivel.setPreferredSize(new Dimension(80, 16));
        nivel.setHorizontalAlignment(SwingConstants.RIGHT);
        filaMedidor.add(nivel, BorderLayout.EAST);

        sugerencias.setAlignmentX(Component.LEFT_ALIGNMENT);
        sugerencias.setVerticalAlignment(SwingConstants.TOP);
        sugerencias.setPreferredSize(new Dimension(380, 52));
        sugerencias.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

        // REPETIR CONTRASEÑA
        JLabel etiquetaRepetir = crearEtiqueta("Repetir contraseña");
        campoRepetirContrasena = Tema.campoPassword("Vuelve a escribirla");
        coincidencia.setAlignmentX(Component.LEFT_ALIGNMENT);

        casillaDosFactores = new JCheckBox("<html>Activar verificación en dos pasos<br>"
                + "<span style='color:#737373'>Necesitarás una app como Google o Microsoft Authenticator</span></html>", true);
        casillaDosFactores.setFont(Tema.fuente(Font.PLAIN, 12.5f));
        casillaDosFactores.setForeground(Tema.TEXTO);
        casillaDosFactores.setOpaque(false);
        casillaDosFactores.setFocusPainted(false);
        casillaDosFactores.setAlignmentX(Component.LEFT_ALIGNMENT);
        casillaDosFactores.setCursor(new Cursor(Cursor.HAND_CURSOR));

        // BOTÓN REGISTRAR
        botonRegistrar = new Tema.Boton("Crear cuenta", Tema.Estilo.PRIMARIO);
        botonRegistrar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        botonRegistrar.setAlignmentX(Component.LEFT_ALIGNMENT);

        // BOTÓN VOLVER
        JPanel filaVolver = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        filaVolver.setOpaque(false);
        filaVolver.setAlignmentX(Component.LEFT_ALIGNMENT);
        filaVolver.add(Tema.etiqueta("¿Ya tienes cuenta?", Font.PLAIN, 13, Tema.TEXTO_SUAVE));
        botonVolverLogin = new Tema.Boton("Inicia sesión", Tema.Estilo.ENLACE);
        botonVolverLogin.setFont(Tema.fuente(Font.BOLD, 13));
        filaVolver.add(botonVolverLogin);

        // AÑADIR COMPONENTES
        tarjeta.add(logo);
        tarjeta.add(Box.createVerticalStrut(28));
        tarjeta.add(titulo);
        tarjeta.add(Box.createVerticalStrut(6));
        tarjeta.add(subtitulo);
        tarjeta.add(Box.createVerticalStrut(24));

        tarjeta.add(etiquetaUsuario);
        tarjeta.add(Box.createVerticalStrut(6));
        tarjeta.add(campoUsuario);
        tarjeta.add(Box.createVerticalStrut(16));

        tarjeta.add(filaEtiquetaContrasena);
        tarjeta.add(Box.createVerticalStrut(6));
        tarjeta.add(Tema.conOjo(campoContrasena));
        tarjeta.add(Box.createVerticalStrut(10));
        tarjeta.add(filaMedidor);
        tarjeta.add(Box.createVerticalStrut(6));
        tarjeta.add(sugerencias);
        tarjeta.add(Box.createVerticalStrut(8));

        tarjeta.add(etiquetaRepetir);
        tarjeta.add(Box.createVerticalStrut(6));
        tarjeta.add(Tema.conOjo(campoRepetirContrasena));
        tarjeta.add(Box.createVerticalStrut(6));
        tarjeta.add(coincidencia);
        tarjeta.add(Box.createVerticalStrut(14));

        tarjeta.add(casillaDosFactores);
        tarjeta.add(Box.createVerticalStrut(20));

        tarjeta.add(botonRegistrar);
        tarjeta.add(Box.createVerticalStrut(14));

        tarjeta.add(filaVolver);

        JPanel zonaFormulario = new JPanel(new GridBagLayout());
        zonaFormulario.setBackground(Tema.SUPERFICIE);
        zonaFormulario.add(tarjeta);
        JScrollPane scroll = new JScrollPane(zonaFormulario);
        Tema.scrollFino(scroll);
        scroll.getViewport().setBackground(Tema.SUPERFICIE);
        add(scroll, BorderLayout.CENTER);

        actualizarFortaleza();

        // EVENTOS
        DocumentListener cambios = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { actualizarFortaleza(); }
            @Override public void removeUpdate(DocumentEvent e) { actualizarFortaleza(); }
            @Override public void changedUpdate(DocumentEvent e) { actualizarFortaleza(); }
        };
        campoContrasena.getDocument().addDocumentListener(cambios);
        campoRepetirContrasena.getDocument().addDocumentListener(cambios);
        campoUsuario.getDocument().addDocumentListener(cambios);

        generar.addActionListener(e -> generarContrasena());

        botonRegistrar.addActionListener(e -> {

            String usuario = campoUsuario.getText().trim();

            char[] contrasena = campoContrasena.getPassword();
            char[] repetir = campoRepetirContrasena.getPassword();

            if (usuario.isEmpty() ||
                contrasena.length == 0 || repetir.length == 0) {

                JOptionPane.showMessageDialog(
                        this,
                        "Por favor, completa todos los campos.",
                        "Campos incompletos",
                        JOptionPane.WARNING_MESSAGE
                );
                return;
            }

            if (!usuario.matches("^[A-Za-z0-9._-]{3,32}$")) {
                JOptionPane.showMessageDialog(
                        this,
                        "El usuario debe tener entre 3 y 32 caracteres:\nletras, números, punto, guion o guion bajo.",
                        "Usuario no válido",
                        JOptionPane.WARNING_MESSAGE
                );
                return;
            }

            SeguridadContrasena.Resultado r = SeguridadContrasena.Evaluar(contrasena, usuario);
            if (!r.aceptable()) {
                Arrays.fill(contrasena, '\0');
                Arrays.fill(repetir, '\0');
                JOptionPane.showMessageDialog(
                        this,
                        "La contraseña es demasiado débil:\n• " + String.join("\n• ", r.sugerencias())
                                + "\n\nPuedes pulsar \"Generar contraseña segura\".",
                        "Contraseña poco segura",
                        JOptionPane.WARNING_MESSAGE
                );
                return;
            }

            boolean coinciden = Arrays.equals(contrasena, repetir);
            Arrays.fill(repetir, '\0'); // ya no la necesitamos

            if (!coinciden) {
                Arrays.fill(contrasena, '\0');
                JOptionPane.showMessageDialog(
                        this,
                        "Las contraseñas no coinciden.",
                        "Error",
                        JOptionPane.ERROR_MESSAGE
                );
                return;
            }

            alRegistrar.accept(usuario, contrasena); // Prueba se encarga del resto
        });

        botonVolverLogin.addActionListener(e -> alVolverLogin.run());
    }

    public boolean quiereDosFactores() {
        return casillaDosFactores.isSelected();
    }

    public String getUsuario() {
        return campoUsuario.getText().trim();
    }

    public void setCargando(boolean cargando) {
        botonRegistrar.setEnabled(!cargando);
        botonRegistrar.setText(cargando ? "Generando claves y registrando..." : "Crear cuenta");
    }

    public void limpiar() {
        campoUsuario.setText("");
        campoContrasena.setText("");
        campoRepetirContrasena.setText("");
        casillaDosFactores.setSelected(true);
    }

    private void actualizarFortaleza() {
        char[] pass = campoContrasena.getPassword();
        char[] rep = campoRepetirContrasena.getPassword();
        try {
            if (pass.length == 0) {
                medidor.setPuntuacion(-1);
                nivel.setText(" ");
                sugerencias.setText("<html>Usa al menos " + SeguridadContrasena.LONGITUD_MINIMA
                        + " caracteres combinando mayúsculas, minúsculas, números y símbolos.</html>");
                sugerencias.setForeground(Tema.TEXTO_SUAVE);
            } else {
                SeguridadContrasena.Resultado r = SeguridadContrasena.Evaluar(pass, campoUsuario.getText().trim());
                medidor.setPuntuacion(r.puntuacion());
                nivel.setText(r.nivel());
                nivel.setForeground(MedidorFortaleza.color(r.puntuacion()));
                if (r.sugerencias().isEmpty()) {
                    sugerencias.setText("<html>Contraseña segura (≈" + Math.round(r.entropiaBits()) + " bits de entropía).</html>");
                    sugerencias.setForeground(Tema.EXITO);
                } else {
                    sugerencias.setText("<html>" + String.join(" · ", r.sugerencias().subList(0, Math.min(3, r.sugerencias().size()))) + "</html>");
                    sugerencias.setForeground(r.aceptable() ? Tema.TEXTO_SUAVE : Tema.AVISO);
                }
            }

            if (rep.length == 0) {
                coincidencia.setText(" ");
                coincidencia.setIcon(null);
            } else if (Arrays.equals(pass, rep)) {
                coincidencia.setText("  Las contraseñas coinciden");
                coincidencia.setIcon(new Tema.Icono("check", 13, Tema.EXITO));
                coincidencia.setForeground(Tema.EXITO);
            } else {
                coincidencia.setText("  Las contraseñas no coinciden");
                coincidencia.setIcon(new Tema.Icono("cruz", 13, Tema.PELIGRO));
                coincidencia.setForeground(Tema.PELIGRO);
            }
        } finally {
            Arrays.fill(pass, '\0');
            Arrays.fill(rep, '\0');
        }
    }

    private void generarContrasena() {
        char[] nueva = SeguridadContrasena.Generar(16);
        campoContrasena.setText(new String(nueva));
        campoRepetirContrasena.setText(new String(nueva));
        campoContrasena.setEchoChar((char) 0);
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(new String(nueva)), null);
        } catch (Exception ignored) {}
        Arrays.fill(nueva, '\0');
        JOptionPane.showMessageDialog(
                this,
                "Se ha generado una contraseña aleatoria de 16 caracteres y se ha copiado al portapapeles.\n"
                        + "Guárdala en un gestor de contraseñas: si la pierdes no se pueden recuperar tus archivos.",
                "Contraseña segura generada",
                JOptionPane.INFORMATION_MESSAGE
        );
    }

    private JLabel crearEtiqueta(String texto) {

        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(Tema.fuente(Font.BOLD, 13));
        etiqueta.setForeground(Tema.TEXTO);
        etiqueta.setAlignmentX(Component.LEFT_ALIGNMENT);

        return etiqueta;
    }

    private static class MedidorFortaleza extends JComponent {

        private int puntuacion = -1;

        MedidorFortaleza() {
            setPreferredSize(new Dimension(200, 6));
        }

        static Color color(int p) {
            switch (p) {
                case 0: return Tema.PELIGRO;
                case 1: return new Color(115, 115, 115);
                case 2: return new Color(82, 82, 82);
                case 3: return new Color(38, 38, 38);
                default: return Tema.EXITO;
            }
        }

        void setPuntuacion(int p) {
            puntuacion = p;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Tema.suavizar(g2);
            int segmentos = 4, hueco = 6;
            float ancho = (getWidth() - hueco * (segmentos - 1)) / (float) segmentos;
            int y = (getHeight() - 6) / 2;
            int llenos = puntuacion < 0 ? 0 : Math.max(1, puntuacion);
            for (int i = 0; i < segmentos; i++) {
                g2.setColor(i < llenos ? color(puntuacion) : Tema.BORDE);
                g2.fill(new RoundRectangle2D.Float(i * (ancho + hueco), y, ancho, 6, 6, 6));
            }
            g2.dispose();
        }
    }
}