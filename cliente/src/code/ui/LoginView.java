package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.function.BiConsumer;


public class LoginView extends JPanel {

    private JTextField campoUsuario;
    private JPasswordField campoContrasena;
    private Tema.Boton botonEntrar;
    private Tema.Boton botonIrAlRegistro;

    public LoginView(Runnable alIrAlRegistro, BiConsumer<String, char[]> alEntrar) {

        setLayout(new BorderLayout());
        setBackground(Tema.SUPERFICIE);

        JPanel zonaFormulario = new JPanel(new GridBagLayout());
        zonaFormulario.setBackground(Tema.SUPERFICIE);

        // TARJETA PRINCIPAL
        JPanel tarjeta = new JPanel();
        tarjeta.setLayout(new BoxLayout(tarjeta, BoxLayout.Y_AXIS));
        tarjeta.setOpaque(false);
        tarjeta.setBorder(new EmptyBorder(20, 20, 20, 20));
        tarjeta.setPreferredSize(new Dimension(380, 560));

        JLabel logo = Tema.etiqueta("  MiCloud", Font.BOLD, 17, Tema.TEXTO);
        logo.setIcon(new Tema.Icono("nube", 22, Tema.TEXTO));
        logo.setAlignmentX(Component.LEFT_ALIGNMENT);

        // TÍTULO
        JLabel titulo = Tema.etiqueta("Iniciar sesión", Font.BOLD, 24, Tema.TEXTO);
        titulo.setAlignmentX(Component.LEFT_ALIGNMENT);

        // SUBTÍTULO
        JLabel subtitulo = Tema.etiqueta("Introduce tu usuario y contraseña", Font.PLAIN, 13.5f, Tema.TEXTO_SUAVE);
        subtitulo.setAlignmentX(Component.LEFT_ALIGNMENT);

        // CAMPO USUARIO
        JLabel etiquetaUsuario = new JLabel("Usuario");
        configurarEtiqueta(etiquetaUsuario);

        campoUsuario = Tema.campoTexto("Tu nombre de usuario");

        // CAMPO CONTRASEÑA
        JLabel etiquetaContrasena = new JLabel("Contraseña");
        configurarEtiqueta(etiquetaContrasena);

        campoContrasena = Tema.campoPassword("Tu contraseña");

        // BOTÓN ENTRAR
        botonEntrar = new Tema.Boton("Iniciar sesión", Tema.Estilo.PRIMARIO);
        botonEntrar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        botonEntrar.setAlignmentX(Component.LEFT_ALIGNMENT);

        // BOTÓN REGISTRO
        JPanel filaRegistro = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        filaRegistro.setOpaque(false);
        filaRegistro.setAlignmentX(Component.LEFT_ALIGNMENT);
        filaRegistro.add(Tema.etiqueta("¿No tienes cuenta?", Font.PLAIN, 13, Tema.TEXTO_SUAVE));
        botonIrAlRegistro = new Tema.Boton("Crear una cuenta", Tema.Estilo.ENLACE);
        botonIrAlRegistro.setFont(Tema.fuente(Font.BOLD, 13));
        filaRegistro.add(botonIrAlRegistro);

        JLabel nota = Tema.etiqueta("<html><div style='width:260px'>Si tienes la verificación en dos pasos activada, se te pedirá el código.</div></html>", Font.PLAIN, 12, Tema.TEXTO_SUAVE);
        nota.setAlignmentX(Component.LEFT_ALIGNMENT);

        // AÑADIR COMPONENTES
        tarjeta.add(logo);
        tarjeta.add(Box.createVerticalStrut(36));
        tarjeta.add(titulo);
        tarjeta.add(Box.createVerticalStrut(8));
        tarjeta.add(subtitulo);
        tarjeta.add(Box.createVerticalStrut(34));

        tarjeta.add(etiquetaUsuario);
        tarjeta.add(Box.createVerticalStrut(7));
        tarjeta.add(campoUsuario);
        tarjeta.add(Box.createVerticalStrut(18));

        tarjeta.add(etiquetaContrasena);
        tarjeta.add(Box.createVerticalStrut(7));
        tarjeta.add(Tema.conOjo(campoContrasena));
        tarjeta.add(Box.createVerticalStrut(28));

        tarjeta.add(botonEntrar);
        tarjeta.add(Box.createVerticalStrut(18));
        tarjeta.add(filaRegistro);
        tarjeta.add(Box.createVerticalStrut(28));
        tarjeta.add(nota);

        zonaFormulario.add(tarjeta);
        add(zonaFormulario, BorderLayout.CENTER);

        // EVENTOS
        botonEntrar.addActionListener(e -> {

            String usuario = campoUsuario.getText().trim();
            char[] contrasena = campoContrasena.getPassword();

            if (usuario.isEmpty() || contrasena.length == 0) {
                JOptionPane.showMessageDialog(
                    this,
                    "Por favor, completa todos los campos.",
                    "Campos incompletos",
                    JOptionPane.WARNING_MESSAGE
                );
                return; // corta aquí: no se intenta entrar
            }

            alEntrar.accept(usuario, contrasena); // "avisa" a quien creó la vista
        });

        campoUsuario.addActionListener(e -> campoContrasena.requestFocusInWindow());
        campoContrasena.addActionListener(e -> botonEntrar.doClick());

        botonIrAlRegistro.addActionListener(e -> alIrAlRegistro.run());
    }

    public void setCargando(boolean cargando) {
        botonEntrar.setEnabled(!cargando);
        botonEntrar.setText(cargando ? "Verificando..." : "Iniciar sesión");
        campoUsuario.setEnabled(!cargando);
        campoContrasena.setEnabled(!cargando);
    }

    public void limpiar(String usuario) {
        campoUsuario.setText(usuario == null ? "" : usuario);
        campoContrasena.setText("");
        (usuario == null || usuario.isEmpty() ? campoUsuario : campoContrasena).requestFocusInWindow();
    }

    private void configurarEtiqueta(JLabel etiqueta) {

        etiqueta.setFont(Tema.fuente(Font.BOLD, 13));
        etiqueta.setForeground(Tema.TEXTO);
        etiqueta.setAlignmentX(Component.LEFT_ALIGNMENT);
    }
}