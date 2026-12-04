package ui.components;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;

import ui.Tema;

public class Topbar extends JPanel {

    private JLabel titulo;
    private JLabel subtitulo;
    private JTextField buscador;
    private Tema.Boton refrescar;

    private Runnable alBuscar = () -> {};
    private Runnable alRefrescar = () -> {};

    public Topbar() {

        setLayout(new BorderLayout(24, 0));
        setBackground(Tema.SUPERFICIE);

        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Tema.BORDE),
                new EmptyBorder(14, 32, 14, 28)
        ));
        setPreferredSize(new Dimension(0, 78));

        crearContenido();
    }

    private void crearContenido() {

        // TÍTULO DE LA SECCIÓN
        JPanel textos = new JPanel();
        textos.setOpaque(false);
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));

        titulo = Tema.etiqueta("Mis archivos", Font.BOLD, 20, Tema.TEXTO);
        subtitulo = Tema.etiqueta("", Font.PLAIN, 12.5f, Tema.TEXTO_SUAVE);
        textos.add(Box.createVerticalGlue());
        textos.add(titulo);
        textos.add(subtitulo);
        textos.add(Box.createVerticalGlue());

        add(textos, BorderLayout.WEST);

        // BUSCADOR
        buscador = Tema.campoTexto("Buscar archivos por nombre o propietario...");
        buscador.setBorder(BorderFactory.createCompoundBorder(new Tema.BordeCampo(), new EmptyBorder(0, 26, 0, 0)));
        buscador.setPreferredSize(new Dimension(380, 44));
        buscador.setToolTipText("Buscar archivos...");
        buscador.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { alBuscar.run(); }
            @Override public void removeUpdate(DocumentEvent e) { alBuscar.run(); }
            @Override public void changedUpdate(DocumentEvent e) { alBuscar.run(); }
        });

        JLayeredPane capa = new JLayeredPane() {
            @Override
            public void doLayout() {
                buscador.setBounds(0, 0, getWidth(), getHeight());
                getComponent(0).setBounds(14, (getHeight() - 18) / 2, 18, 18);
            }

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(420, 44);
            }
        };
        JLabel lupa = new JLabel(new Tema.Icono("buscar", 18, Tema.TEXTO_SUAVE));
        capa.add(lupa, JLayeredPane.PALETTE_LAYER);
        capa.add(buscador, JLayeredPane.DEFAULT_LAYER);

        JPanel panelBuscador = new JPanel(new GridBagLayout());
        panelBuscador.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(0, 0, 0, 0);
        panelBuscador.add(capa, c);

        add(panelBuscador, BorderLayout.CENTER);

        refrescar = Tema.botonIcono("refrescar", Tema.TEXTO_SUAVE, "Actualizar la lista de archivos");
        refrescar.addActionListener(e -> alRefrescar.run());

        JPanel panelDerecha = new JPanel(new GridBagLayout());
        panelDerecha.setOpaque(false);
        panelDerecha.add(refrescar);

        add(panelDerecha, BorderLayout.EAST);
    }

    public void cambiarTitulo(String nuevoTitulo) {
        titulo.setText(nuevoTitulo);
    }

    public void cambiarSubtitulo(String texto) {
        subtitulo.setText(texto);
    }

    public void mostrarBuscador(boolean visible) {
        buscador.getParent().getParent().setVisible(visible);
        refrescar.setVisible(visible);
    }

    public String getTextoBusqueda() {
        return buscador.getText();
    }

    public void limpiarBusqueda() {
        buscador.setText("");
    }

    public void setAlBuscar(Runnable r) {
        alBuscar = r;
    }

    public void setAlRefrescar(Runnable r) {
        alRefrescar = r;
    }
}
