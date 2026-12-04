package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

import service.ArchivoInfo;
import ui.components.Sidebar;
import ui.components.Topbar;

public class MainView extends JPanel {

    private CardLayout cartas;
    private JPanel contenido;
    private Topbar barraSuperior;
    private JPanel listaArchivos; // se rellena con mostrarArchivos()

    // Lo que hay que hacer para volver a pedir la lista al servidor (lo pone Prueba)
    private Runnable alRecargar = () -> {};

    // Descargar / compartir / eliminar. Al cambiar algo, recarga la lista.
    private final AccionesArchivo acciones = new AccionesArchivo(this, () -> alRecargar.run());

    private final Color FONDO = new Color(248, 249, 250);
    private final Color TEXTO = new Color(32, 33, 36);
    private final Color GRIS = new Color(95, 99, 104);
    private final Color BORDE = new Color(218, 220, 224);
    private final Color AZUL = new Color(26, 115, 232);
    private final Color ROJO = new Color(217, 48, 37);

    public MainView(Runnable alCerrarSesion) {

        setLayout(new BorderLayout());
        setBackground(FONDO);

        // BARRA SUPERIOR
        barraSuperior = new Topbar();
        add(barraSuperior, BorderLayout.NORTH);

        // MENÚ LATERAL
        Sidebar menu = new Sidebar(
                this::cambiarSeccion,
                alCerrarSesion
        );

        add(menu, BorderLayout.WEST);

        // CONTENIDO CENTRAL
        cartas = new CardLayout();
        contenido = new JPanel(cartas);
        contenido.setBackground(FONDO);

        contenido.add(crearPanelMisArchivos(), "MIS_ARCHIVOS");
        contenido.add(crearPanelTemporal("Compartido conmigo"), "COMPARTIDO");
        contenido.add(crearPanelTemporal("Papelera"), "PAPELERA");

        add(contenido, BorderLayout.CENTER);

        cambiarSeccion("MIS_ARCHIVOS");
    }

    // MOSTRAR ARCHIVOS REALES (lo llama Prueba con los datos del servidor)
    public void mostrarArchivos(List<ArchivoInfo> archivos, String usuarioActual) {

        listaArchivos.removeAll();
        listaArchivos.add(crearCabecera());

        if (archivos.isEmpty()) {
            JLabel vacio = new JLabel("No tienes archivos todavía.");
            vacio.setBorder(new EmptyBorder(13, 12, 13, 5));
            vacio.setForeground(GRIS);
            listaArchivos.add(vacio);
        }

        for (ArchivoInfo a : archivos) {
            boolean esMio = a.propietario().equals(usuarioActual);
            listaArchivos.add(crearFilaArchivo(a, esMio));
        }

        listaArchivos.revalidate();
        listaArchivos.repaint();
    }

    // Prueba nos dice cómo recargar la lista (p. ej. después de eliminar un archivo)
    public void setAlRecargar(Runnable alRecargar) {
        this.alRecargar = alRecargar;
    }

    // CAMBIAR SECCIÓN
    private void cambiarSeccion(String seccion) {

        cartas.show(contenido, seccion);

        switch (seccion) {

            case "MIS_ARCHIVOS":
                barraSuperior.cambiarTitulo("Mis archivos");
                break;

            case "COMPARTIDO":
                barraSuperior.cambiarTitulo("Compartido conmigo");
                break;

            case "PAPELERA":
                barraSuperior.cambiarTitulo("Papelera");
                break;
        }
    }

    // PANEL PRINCIPAL DE ARCHIVOS
    private JPanel crearPanelMisArchivos() {

        JPanel panel = new JPanel(new BorderLayout(0, 25));
        panel.setBackground(FONDO);
        panel.setBorder(new EmptyBorder(30, 35, 30, 35));

        JPanel zonaSuperior = new JPanel(new BorderLayout());
        zonaSuperior.setBackground(FONDO);

        JLabel titulo = new JLabel("Mi unidad");
        titulo.setFont(new Font("SansSerif", Font.BOLD, 23));
        titulo.setForeground(TEXTO);

        JLabel descripcion = new JLabel("Gestiona todos tus archivos y carpetas");
        descripcion.setFont(new Font("SansSerif", Font.PLAIN, 13));
        descripcion.setForeground(GRIS);

        JPanel textos = new JPanel();
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));
        textos.setBackground(FONDO);

        textos.add(titulo);
        textos.add(Box.createVerticalStrut(6));
        textos.add(descripcion);

        // BOTÓN ORDENAR
        JButton ordenar = new JButton("Ordenar por nombre");
        ordenar.setBackground(Color.WHITE);
        ordenar.setForeground(GRIS);
        ordenar.setFocusPainted(false);
        ordenar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        ordenar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDE),
                new EmptyBorder(8, 12, 8, 12)
        ));

        zonaSuperior.add(textos, BorderLayout.WEST);
        zonaSuperior.add(ordenar, BorderLayout.EAST);

        // CONTENIDO DESPLAZABLE
        JPanel contenidoArchivos = new JPanel();
        contenidoArchivos.setLayout(new BoxLayout(
                contenidoArchivos,
                BoxLayout.Y_AXIS
        ));
        contenidoArchivos.setBackground(FONDO);

        // CARPETAS
        JLabel tituloCarpetas = crearTituloApartado("Carpetas");

        contenidoArchivos.add(tituloCarpetas);
        contenidoArchivos.add(Box.createVerticalStrut(15));

        JPanel gridCarpetas = new JPanel(new GridLayout(0, 3, 15, 15));
        gridCarpetas.setBackground(FONDO);

        gridCarpetas.add(crearTarjetaCarpeta("Documentos", "12 elementos"));
        gridCarpetas.add(crearTarjetaCarpeta("Imágenes", "28 elementos"));
        gridCarpetas.add(crearTarjetaCarpeta("Proyectos", "5 elementos"));
        gridCarpetas.add(crearTarjetaCarpeta("Universidad", "16 elementos"));

        contenidoArchivos.add(gridCarpetas);
        contenidoArchivos.add(Box.createVerticalStrut(35));

        // ARCHIVOS
        JLabel tituloArchivos = crearTituloApartado("Archivos recientes");

        contenidoArchivos.add(tituloArchivos);
        contenidoArchivos.add(Box.createVerticalStrut(15));

        contenidoArchivos.add(crearListaArchivos());

        JScrollPane scroll = new JScrollPane(contenidoArchivos);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(FONDO);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        panel.add(zonaSuperior, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);

        return panel;
    }

    // TÍTULOS DE APARTADOS
    private JLabel crearTituloApartado(String texto) {

        JLabel titulo = new JLabel(texto);
        titulo.setFont(new Font("SansSerif", Font.BOLD, 16));
        titulo.setForeground(TEXTO);

        return titulo;
    }

    // TARJETAS DE CARPETAS
    private JPanel crearTarjetaCarpeta(String nombre, String elementos) {

        JPanel tarjeta = new JPanel(new BorderLayout(10, 5));
        tarjeta.setBackground(Color.WHITE);

        tarjeta.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDE),
                new EmptyBorder(15, 15, 15, 15)
        ));

        JLabel icono = new JLabel("📁");
        icono.setFont(new Font("SansSerif", Font.PLAIN, 27));

        JLabel nombreCarpeta = new JLabel(nombre);
        nombreCarpeta.setFont(new Font("SansSerif", Font.BOLD, 13));
        nombreCarpeta.setForeground(TEXTO);

        JLabel cantidad = new JLabel(elementos);
        cantidad.setFont(new Font("SansSerif", Font.PLAIN, 11));
        cantidad.setForeground(GRIS);

        JPanel informacion = new JPanel();
        informacion.setLayout(new BoxLayout(informacion, BoxLayout.Y_AXIS));
        informacion.setBackground(Color.WHITE);

        informacion.add(nombreCarpeta);
        informacion.add(Box.createVerticalStrut(5));
        informacion.add(cantidad);

        tarjeta.add(icono, BorderLayout.WEST);
        tarjeta.add(informacion, BorderLayout.CENTER);

        tarjeta.setCursor(new Cursor(Cursor.HAND_CURSOR));

        tarjeta.addMouseListener(new MouseAdapter() {

            @Override
            public void mouseEntered(MouseEvent e) {
                tarjeta.setBackground(new Color(245, 248, 252));
                informacion.setBackground(new Color(245, 248, 252));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                tarjeta.setBackground(Color.WHITE);
                informacion.setBackground(Color.WHITE);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                System.out.println("Abrir carpeta: " + nombre);
            }
        });

        return tarjeta;
    }

    // LISTA DE ARCHIVOS (vacía al principio, solo con la cabecera)
    private JPanel crearListaArchivos() {

        listaArchivos = new JPanel(new GridLayout(0, 1, 0, 0));
        listaArchivos.setBackground(Color.WHITE);
        listaArchivos.setBorder(BorderFactory.createLineBorder(BORDE));

        listaArchivos.add(crearCabecera());

        return listaArchivos;
    }

    // ANCHO DE LA COLUMNA DE ACCIONES (igual en cabecera y filas para que cuadren)
    private static final int ANCHO_ACCIONES = 330;

    // CABECERA DE LA LISTA
    private JPanel crearCabecera() {

        JPanel fila = new JPanel(new BorderLayout());
        fila.setBackground(FONDO);
        fila.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDE));
        fila.setPreferredSize(new Dimension(0, 45));

        JPanel columnas = new JPanel(new GridLayout(1, 2));
        columnas.setOpaque(false);
        columnas.add(crearCelda("Nombre", true));
        columnas.add(crearCelda("Propietario", true));

        JLabel acciones = crearCelda("Acciones", true);
        acciones.setPreferredSize(new Dimension(ANCHO_ACCIONES, 0));

        fila.add(columnas, BorderLayout.CENTER);
        fila.add(acciones, BorderLayout.EAST);

        return fila;
    }

    // FILA DE UN ARCHIVO:  [ nombre | propietario ]  [Descargar] [Compartir] [Eliminar]
    private JPanel crearFilaArchivo(ArchivoInfo archivo, boolean esMio) {

        JPanel fila = new JPanel(new BorderLayout());
        fila.setBackground(Color.WHITE);
        fila.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDE));
        fila.setPreferredSize(new Dimension(0, 45));

        // Columnas de texto
        JPanel columnas = new JPanel(new GridLayout(1, 2));
        columnas.setOpaque(false);
        columnas.add(crearCelda("📄  " + archivo.nombre(), false));
        columnas.add(crearCelda(esMio ? "Yo" : archivo.propietario(), false));

        // Botones de acción
        JButton descargar = crearBotonAccion("Descargar", AZUL);
        JButton compartir = crearBotonAccion("Compartir", AZUL);
        JButton eliminar  = crearBotonAccion("Eliminar", ROJO);

        descargar.addActionListener(e -> acciones.descargar(archivo));
        compartir.addActionListener(e -> acciones.compartir(archivo));
        eliminar.addActionListener(e -> acciones.eliminar(archivo));

        // Solo el propietario puede compartir o borrar (el servidor también lo comprueba,
        // pero así el usuario lo ve antes de intentarlo).
        if (!esMio) {
            compartir.setEnabled(false);
            eliminar.setEnabled(false);
            compartir.setToolTipText("Solo el propietario puede compartir este archivo");
            eliminar.setToolTipText("Solo el propietario puede eliminar este archivo");
        }

        JPanel panelBotones = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 8));
        panelBotones.setOpaque(false);
        panelBotones.setPreferredSize(new Dimension(ANCHO_ACCIONES, 45));
        panelBotones.add(descargar);
        panelBotones.add(compartir);
        panelBotones.add(eliminar);

        fila.add(columnas, BorderLayout.CENTER);
        fila.add(panelBotones, BorderLayout.EAST);

        // Efecto hover + menú con clic derecho (mismas acciones que los botones)
        fila.addMouseListener(new MouseAdapter() {

            @Override
            public void mouseEntered(MouseEvent e) {
                fila.setBackground(new Color(245, 248, 252));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                fila.setBackground(Color.WHITE);
            }

            @Override
            public void mouseClicked(MouseEvent e) {

                if (SwingUtilities.isRightMouseButton(e)) {

                    JPopupMenu menu = new JPopupMenu();

                    JMenuItem itemDescargar = new JMenuItem("Descargar");
                    JMenuItem itemCompartir = new JMenuItem("Compartir");
                    JMenuItem itemEliminar  = new JMenuItem("Eliminar");

                    itemDescargar.addActionListener(ev -> acciones.descargar(archivo));
                    itemCompartir.addActionListener(ev -> acciones.compartir(archivo));
                    itemEliminar.addActionListener(ev -> acciones.eliminar(archivo));

                    itemCompartir.setEnabled(esMio);
                    itemEliminar.setEnabled(esMio);

                    menu.add(itemDescargar);
                    menu.add(itemCompartir);
                    menu.addSeparator();
                    menu.add(itemEliminar);

                    menu.show(fila, e.getX(), e.getY());
                }
            }
        });

        return fila;
    }

    // CELDA DE TEXTO (cabecera o fila normal)
    private JLabel crearCelda(String texto, boolean cabecera) {

        JLabel etiqueta = new JLabel(texto);
        etiqueta.setFont(new Font("SansSerif", cabecera ? Font.BOLD : Font.PLAIN, 12));
        etiqueta.setForeground(cabecera ? GRIS : TEXTO);
        etiqueta.setBorder(new EmptyBorder(13, 12, 13, 5));

        return etiqueta;
    }

    // BOTÓN PEQUEÑO DE ACCIÓN
    private JButton crearBotonAccion(String texto, Color color) {

        JButton boton = new JButton(texto);
        boton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        boton.setForeground(color);
        boton.setBackground(Color.WHITE);
        boton.setFocusPainted(false);
        boton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        boton.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDE),
                new EmptyBorder(4, 10, 4, 10)
        ));

        return boton;
    }

    // PANELES TEMPORALES
    private JPanel crearPanelTemporal(String titulo) {

        JPanel panel = new JPanel(new BorderLayout());

        panel.setBackground(FONDO);
        panel.setBorder(new EmptyBorder(30, 35, 30, 35));

        JLabel mensaje = new JLabel(titulo);
        mensaje.setFont(new Font("SansSerif", Font.PLAIN, 16));
        mensaje.setForeground(GRIS);

        panel.add(mensaje, BorderLayout.NORTH);

        return panel;
    }
}