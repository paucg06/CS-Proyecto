package ui.components;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import ui.Tema;

public class Sidebar extends JPanel {

    private Consumer<String> alCambiarSeccion;
    private Runnable alCerrarSesion;
    private Runnable alSubir;

    private final Map<String, ItemMenu> items = new LinkedHashMap<>();
    private final Tema.Avatar avatar = new Tema.Avatar(36);
    private final JLabel nombreUsuario = Tema.etiqueta("", Font.BOLD, 13.5f, Tema.TEXTO);
    private final JLabel estadoUsuario = Tema.etiqueta("", Font.PLAIN, 11.5f, Tema.LATERAL_TEXTO);

    public Sidebar(Consumer<String> alCambiarSeccion,
                   Runnable alCerrarSesion) {
        this(alCambiarSeccion, alCerrarSesion, () -> {});
    }

    public Sidebar(Consumer<String> alCambiarSeccion,
                   Runnable alCerrarSesion,
                   Runnable alSubir) {

        this.alCambiarSeccion = alCambiarSeccion;
        this.alCerrarSesion = alCerrarSesion;
        this.alSubir = alSubir;

        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Tema.LATERAL);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, Tema.BORDE),
                new EmptyBorder(24, 16, 20, 16)));
        setPreferredSize(new Dimension(250, 0));

        crearContenido();
    }

    private void crearContenido() {

        // LOGO
        JLabel logo = Tema.etiqueta("  MiCloud", Font.BOLD, 19, Tema.TEXTO);
        logo.setIcon(new Tema.Icono("nube", 24, Tema.TEXTO));
        logo.setBorder(new EmptyBorder(0, 8, 0, 0));
        logo.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(logo);

        JLabel lema = Tema.etiqueta("Almacenamiento cifrado", Font.PLAIN, 11.5f, Tema.LATERAL_TEXTO);
        lema.setBorder(new EmptyBorder(2, 42, 28, 0));
        lema.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(lema);

        // BOTÓN NUEVO
        Tema.Boton botonNuevo = new Tema.Boton("Subir archivos", new Tema.Icono("subir", 17, Color.WHITE), Tema.Estilo.PRIMARIO);
        botonNuevo.setAlignmentX(Component.LEFT_ALIGNMENT);
        botonNuevo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        botonNuevo.setHorizontalAlignment(SwingConstants.CENTER);
        botonNuevo.addActionListener(e -> alSubir.run());
        add(botonNuevo);

        add(Box.createVerticalStrut(26));


        // OPCIONES DEL MENÚ
        add(crearBotonMenu("archivos", "Mis archivos", "MIS_ARCHIVOS"));
        add(Box.createVerticalStrut(4));
        add(crearBotonMenu("compartido", "Compartido conmigo", "COMPARTIDO"));
        add(Box.createVerticalStrut(4));
        add(crearBotonMenu("escudo", "Seguridad", "SEGURIDAD"));

        // ESPACIO FLEXIBLE
        add(Box.createVerticalGlue());

        JPanel usuario = new JPanel(new BorderLayout(10, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Tema.suavizar(g2);
                g2.setColor(Tema.LATERAL_HOVER);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                g2.dispose();
            }
        };
        usuario.setOpaque(false);
        usuario.setBorder(new EmptyBorder(10, 10, 10, 6));
        usuario.setAlignmentX(Component.LEFT_ALIGNMENT);
        usuario.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));

        JPanel textos = new JPanel();
        textos.setOpaque(false);
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));
        textos.add(nombreUsuario);
        textos.add(estadoUsuario);

        JPanel envAvatar = new JPanel(new GridBagLayout());
        envAvatar.setOpaque(false);
        envAvatar.add(avatar);

        // CERRAR SESIÓN
        Tema.Boton cerrarSesion = Tema.botonIcono("salir", Tema.LATERAL_TEXTO, "Cerrar sesión");
        cerrarSesion.addActionListener(e -> alCerrarSesion.run());

        usuario.add(envAvatar, BorderLayout.WEST);
        usuario.add(textos, BorderLayout.CENTER);
        usuario.add(cerrarSesion, BorderLayout.EAST);
        add(usuario);
    }

    public void setUsuario(String nombre, boolean dosFactores) {
        avatar.setNombre(nombre);
        nombreUsuario.setText(nombre);
        estadoUsuario.setText(dosFactores ? "2FA activa" : "2FA inactiva");
        estadoUsuario.setForeground(Tema.TEXTO_SUAVE);
    }

    public void seleccionar(String seccion) {
        for (Map.Entry<String, ItemMenu> e : items.entrySet()) {
            e.getValue().setSeleccionado(e.getKey().equals(seccion));
        }
    }

    private JButton crearBotonMenu(String icono,
                                   String texto,
                                   String seccion) {

        ItemMenu boton = new ItemMenu(icono, texto);
        boton.setAlignmentX(Component.LEFT_ALIGNMENT);
        boton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        if (seccion != null) {
            items.put(seccion, boton);
            boton.addActionListener(e ->
                    alCambiarSeccion.accept(seccion));
        }

        return boton;
    }

    private static class ItemMenu extends Tema.Boton {

        private final String icono;
        private boolean seleccionado = false;

        ItemMenu(String icono, String texto) {
            super("  " + texto, new Tema.Icono(icono, 18, Tema.LATERAL_TEXTO), Tema.Estilo.LATERAL);
            this.icono = icono;
            setFont(Tema.fuente(Font.PLAIN, 14));
            setHorizontalAlignment(SwingConstants.LEFT);
            setBorder(new EmptyBorder(10, 12, 10, 10));
        }

        void setSeleccionado(boolean s) {
            seleccionado = s;
            Color c = s ? Tema.TEXTO : Tema.LATERAL_TEXTO;
            setForeground(c);
            setFont(Tema.fuente(s ? Font.BOLD : Font.PLAIN, 14));
            setIcon(new Tema.Icono(icono, 18, s ? Tema.TEXTO : Tema.LATERAL_TEXTO));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (seleccionado) {
                Graphics2D g2 = (Graphics2D) g.create();
                Tema.suavizar(g2);
                g2.setColor(new Color(240, 240, 240));
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 6, 6));
                g2.setColor(Tema.TEXTO);
                g2.fill(new RoundRectangle2D.Float(0, 9, 3, getHeight() - 18, 3, 3));
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}