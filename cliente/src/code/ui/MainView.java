package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import service.ArchivoInfo;
import service.SessionManager;
import ui.components.BarraEstado;
import ui.components.Sidebar;
import ui.components.Topbar;

public class MainView extends JPanel {

    private CardLayout cartas;
    private JPanel contenido;
    private Topbar barraSuperior;
    private Sidebar menu;
    private final BarraEstado barraEstado = new BarraEstado();

    private JPanel listaArchivos;
    private JPanel listaCompartidos;

    // Lo que hay que hacer para volver a pedir la lista al servidor (lo pone Prueba)
    private Runnable alRecargar = () -> {};

    // Descargar / compartir / eliminar. Al cambiar algo, recarga la lista.
    private final AccionesArchivo acciones = new AccionesArchivo(this, () -> alRecargar.run());

    private List<ArchivoInfo> archivos = new ArrayList<>();
    private String usuarioActual = "";
    private String seccionActual = "MIS_ARCHIVOS";
    private String ordenActual = "Más recientes";
    private final List<JComboBox<String>> selectoresOrden = new ArrayList<>();

    private final JLabel contadorMios = Tema.etiqueta("", Font.PLAIN, 12.5f, Tema.TEXTO_SUAVE);
    private final JLabel contadorCompartidos = Tema.etiqueta("", Font.PLAIN, 12.5f, Tema.TEXTO_SUAVE);

    private final JLabel insignia2FA = Tema.insignia("Inactiva", Tema.AVISO_SUAVE, Tema.AVISO);
    private final Tema.Boton boton2FA = new Tema.Boton("Activar", Tema.Estilo.PRIMARIO);
    private final JLabel texto2FA = Tema.etiqueta("", Font.PLAIN, 13, Tema.TEXTO_SUAVE);

    // ANCHO DE LA COLUMNA DE ACCIONES (igual en cabecera y filas para que cuadren)
    private static final int ANCHO_PROPIETARIO = 170;
    private static final int ANCHO_TAMANO = 100;
    private static final int ANCHO_FECHA = 160;
    private static final int ANCHO_ACCIONES = 140;

    private static final DateTimeFormatter FORMATO_FECHA =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es")).withZone(ZoneId.systemDefault());

    public MainView(Runnable alCerrarSesion) {

        setLayout(new BorderLayout());
        setBackground(Tema.FONDO);

        acciones.setBarraEstado(barraEstado);

        // MENÚ LATERAL
        menu = new Sidebar(
                this::cambiarSeccion,
                alCerrarSesion,
                acciones::seleccionarYSubir
        );

        add(menu, BorderLayout.WEST);

        // BARRA SUPERIOR
        barraSuperior = new Topbar();
        barraSuperior.setAlBuscar(this::repintarListas);
        barraSuperior.setAlRefrescar(() -> alRecargar.run());

        // CONTENIDO CENTRAL
        cartas = new CardLayout();
        contenido = new JPanel(cartas);
        contenido.setBackground(Tema.FONDO);

        contenido.add(crearPanelMisArchivos(), "MIS_ARCHIVOS");
        contenido.add(crearPanelCompartidos(), "COMPARTIDO");
        contenido.add(crearPanelSeguridad(), "SEGURIDAD");

        JLayeredPane capas = new JLayeredPane() {
            @Override
            public void doLayout() {
                contenido.setBounds(0, 0, getWidth(), getHeight());
                int ancho = Math.min(560, getWidth() - 48);
                int alto = Math.max(62, barraEstado.getPreferredSize().height);
                barraEstado.setBounds(getWidth() - ancho - 24, getHeight() - alto - 20, ancho, alto);
            }
        };
        capas.add(contenido, JLayeredPane.DEFAULT_LAYER);
        capas.add(barraEstado, JLayeredPane.POPUP_LAYER);
        barraEstado.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentShown(java.awt.event.ComponentEvent e) { capas.doLayout(); }
        });

        JPanel columna = new JPanel(new BorderLayout());
        columna.add(barraSuperior, BorderLayout.NORTH);
        columna.add(capas, BorderLayout.CENTER);
        add(columna, BorderLayout.CENTER);

        instalarArrastrar(this);

        cambiarSeccion("MIS_ARCHIVOS");
    }

    // MOSTRAR ARCHIVOS REALES (lo llama Prueba con los datos del servidor)
    public void mostrarArchivos(List<ArchivoInfo> archivos, String usuarioActual) {

        this.archivos = new ArrayList<>(archivos);
        this.usuarioActual = usuarioActual == null ? "" : usuarioActual;
        menu.setUsuario(this.usuarioActual, SessionManager.isDosFactores());
        actualizarSeguridad();
        repintarListas();
    }

    // Prueba nos dice cómo recargar la lista (p. ej. después de eliminar un archivo)
    public void setAlRecargar(Runnable alRecargar) {
        this.alRecargar = alRecargar;
    }

    public void limpiar() {
        archivos = new ArrayList<>();
        usuarioActual = "";
        barraSuperior.limpiarBusqueda();
        barraEstado.ocultar();
        repintarListas();
        cambiarSeccion("MIS_ARCHIVOS");
    }

    public BarraEstado getBarraEstado() {
        return barraEstado;
    }

    // CAMBIAR SECCIÓN
    private void cambiarSeccion(String seccion) {

        seccionActual = seccion;
        cartas.show(contenido, seccion);
        menu.seleccionar(seccion);
        barraSuperior.mostrarBuscador(!"SEGURIDAD".equals(seccion));

        switch (seccion) {

            case "MIS_ARCHIVOS":
                barraSuperior.cambiarTitulo("Mis archivos");
                barraSuperior.cambiarSubtitulo("Cifrados en tu equipo antes de subirse al servidor");
                break;

            case "COMPARTIDO":
                barraSuperior.cambiarTitulo("Compartido conmigo");
                barraSuperior.cambiarSubtitulo("Archivos que otros usuarios han compartido contigo");
                break;

            case "SEGURIDAD":
                barraSuperior.cambiarTitulo("Seguridad");
                barraSuperior.cambiarSubtitulo("Tu cuenta, tus claves y cómo se protegen tus datos");
                actualizarSeguridad();
                break;
        }
    }


    // PANEL PRINCIPAL DE ARCHIVOS
    private JPanel crearPanelMisArchivos() {

        JPanel contenidoArchivos = new JPanel();
        contenidoArchivos.setLayout(new BoxLayout(contenidoArchivos, BoxLayout.Y_AXIS));
        contenidoArchivos.setBackground(Tema.FONDO);
        contenidoArchivos.setBorder(new EmptyBorder(26, 30, 90, 30));

        listaArchivos = new JPanel();
        contenidoArchivos.add(crearTarjetaLista("Todos tus archivos", contadorMios, listaArchivos));

        return envolverEnScroll(contenidoArchivos);
    }


    private JPanel crearPanelCompartidos() {

        JPanel cont = new JPanel();
        cont.setLayout(new BoxLayout(cont, BoxLayout.Y_AXIS));
        cont.setBackground(Tema.FONDO);
        cont.setBorder(new EmptyBorder(26, 30, 90, 30));

        JLabel aviso = Tema.etiqueta("<html><div style='width:600px'>Archivos que otros usuarios han compartido contigo. "
                + "Al descargarlos se descifran con tu clave privada y se comprueba la firma del propietario.</div></html>",
                Font.PLAIN, 13, Tema.TEXTO_SUAVE);
        aviso.setAlignmentX(LEFT_ALIGNMENT);
        cont.add(aviso);
        cont.add(Box.createVerticalStrut(18));

        listaCompartidos = new JPanel();
        cont.add(crearTarjetaLista("Compartidos contigo", contadorCompartidos, listaCompartidos));

        return envolverEnScroll(cont);
    }


    private JPanel crearPanelSeguridad() {

        JPanel cont = new JPanel();
        cont.setLayout(new BoxLayout(cont, BoxLayout.Y_AXIS));
        cont.setBackground(Tema.FONDO);
        cont.setBorder(new EmptyBorder(26, 30, 90, 30));

        Tema.Tarjeta tarjeta2FA = new Tema.Tarjeta(new BorderLayout(18, 0));
        tarjeta2FA.setAlignmentX(LEFT_ALIGNMENT);
        tarjeta2FA.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
        tarjeta2FA.setBorder(new EmptyBorder(24, 26, 24, 26));

        JLabel icono = new JLabel(new Tema.Icono("huella", 34, Tema.PRIMARIO));
        icono.setVerticalAlignment(SwingConstants.TOP);

        JPanel textos = new JPanel();
        textos.setOpaque(false);
        textos.setLayout(new BoxLayout(textos, BoxLayout.Y_AXIS));
        JPanel filaTitulo = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        filaTitulo.setOpaque(false);
        filaTitulo.setAlignmentX(LEFT_ALIGNMENT);
        filaTitulo.add(Tema.etiqueta("Verificación en dos pasos (2FA)   ", Font.BOLD, 16, Tema.TEXTO));
        filaTitulo.add(insignia2FA);
        texto2FA.setAlignmentX(LEFT_ALIGNMENT);
        textos.add(filaTitulo);
        textos.add(Box.createVerticalStrut(8));
        textos.add(texto2FA);

        JPanel envBoton = new JPanel(new GridBagLayout());
        envBoton.setOpaque(false);
        envBoton.add(boton2FA);
        boton2FA.addActionListener(e -> {
            Runnable refrescar = () -> {
                actualizarSeguridad();
                menu.setUsuario(usuarioActual, SessionManager.isDosFactores());
            };
            if (SessionManager.isDosFactores()) DialogoDosFactores.desactivar(this, refrescar);
            else DialogoDosFactores.configurar(this, refrescar);
        });

        tarjeta2FA.add(icono, BorderLayout.WEST);
        tarjeta2FA.add(textos, BorderLayout.CENTER);
        tarjeta2FA.add(envBoton, BorderLayout.EAST);

        cont.add(tarjeta2FA);
        cont.add(Box.createVerticalStrut(22));

        Tema.Tarjeta proteccion = new Tema.Tarjeta(null);
        proteccion.setLayout(new BoxLayout(proteccion, BoxLayout.Y_AXIS));
        proteccion.setAlignmentX(LEFT_ALIGNMENT);
        proteccion.setBorder(new EmptyBorder(24, 26, 18, 26));

        JLabel tituloProt = Tema.etiqueta("Cómo se protegen tus archivos", Font.BOLD, 16, Tema.TEXTO);
        tituloProt.setAlignmentX(LEFT_ALIGNMENT);
        proteccion.add(tituloProt);
        proteccion.add(Box.createVerticalStrut(14));
        proteccion.add(filaProteccion("candado", "Cifrado de archivos",
                "AES-128-GCM con una clave aleatoria distinta para cada archivo. Cada bloque de 64 MB lleva su IV y queda ligado a su posición (AAD)."));
        proteccion.add(filaProteccion("llave", "Protección de las claves",
                "La clave AES de cada archivo se cifra con tu clave pública RSA-2048 (OAEP con SHA-256)."));
        proteccion.add(filaProteccion("escudo", "Contraseña",
                "PBKDF2-HMAC-SHA256 (310.000 iteraciones + sal). La mitad del resultado te autentica; la otra mitad cifra tu clave privada y nunca sale de tu equipo."));
        proteccion.add(filaProteccion("firma", "Integridad y autoría",
                "Cada archivo se firma con SHA256withRSA. Al descargarlo se verifica la firma del propietario."));
        proteccion.add(filaProteccion("reloj", "Sesión",
                "Token JWT de 10 minutos que se renueva solo con un refresh token rotatorio de 7 días. Bloqueo tras 5 intentos fallidos."));

        cont.add(proteccion);

        return envolverEnScroll(cont);
    }

    private static class PanelAjustado extends JPanel implements Scrollable {
        PanelAjustado(JComponent interior) {
            super(new BorderLayout());
            setBackground(Tema.FONDO);
            add(interior, BorderLayout.CENTER);
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 40; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private JPanel filaProteccion(String icono, String titulo, String texto) {
        JPanel fila = new JPanel(new BorderLayout(16, 0));
        fila.setOpaque(false);
        fila.setAlignmentX(LEFT_ALIGNMENT);
        fila.setBorder(new EmptyBorder(10, 0, 10, 0));

        JLabel ic = new JLabel(new Tema.Icono(icono, 20, Tema.PRIMARIO));
        ic.setVerticalAlignment(SwingConstants.TOP);
        ic.setBorder(new EmptyBorder(2, 0, 0, 0));

        JPanel t = new JPanel();
        t.setOpaque(false);
        t.setLayout(new BoxLayout(t, BoxLayout.Y_AXIS));
        t.add(Tema.etiqueta(titulo, Font.BOLD, 13.5f, Tema.TEXTO));
        t.add(Box.createVerticalStrut(3));
        t.add(Tema.etiqueta("<html><div style='width:540px'>" + texto + "</div></html>", Font.PLAIN, 12.5f, Tema.TEXTO_SUAVE));

        fila.add(ic, BorderLayout.WEST);
        fila.add(t, BorderLayout.CENTER);
        return fila;
    }

    private void actualizarSeguridad() {
        boolean activo = SessionManager.isDosFactores();
        if (activo) {
            Tema.cambiarInsignia(insignia2FA, "Activa", Tema.EXITO_SUAVE, Tema.EXITO);
            texto2FA.setText("<html><div style='width:480px'>Además de tu contraseña, al iniciar sesión se pide un código de 6 dígitos de tu app de autenticación.</div></html>");
            boton2FA.setText("Desactivar");
        } else {
            Tema.cambiarInsignia(insignia2FA, "Inactiva", Tema.AVISO_SUAVE, Tema.AVISO);
            texto2FA.setText("<html><div style='width:480px'>Recomendado: aunque alguien robe tu contraseña no podrá entrar sin el código de tu móvil.</div></html>");
            boton2FA.setText("Activar");
        }
    }


    private JPanel envolverEnScroll(JPanel interior) {
        JPanel envoltorio = new JPanel(new BorderLayout());
        envoltorio.setBackground(Tema.FONDO);
        JScrollPane scroll = new JScrollPane(new PanelAjustado(interior));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Tema.scrollFino(scroll);
        scroll.getViewport().setBackground(Tema.FONDO);
        envoltorio.add(scroll, BorderLayout.CENTER);
        return envoltorio;
    }

    private Tema.Tarjeta crearTarjetaLista(String titulo, JLabel contador, JPanel lista) {

        Tema.Tarjeta tarjeta = new Tema.Tarjeta(new BorderLayout(), 8);
        tarjeta.setAlignmentX(LEFT_ALIGNMENT);
        tarjeta.setBorder(new EmptyBorder(8, 8, 12, 8));

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setOpaque(false);
        cabecera.setBorder(new EmptyBorder(14, 16, 14, 12));

        JPanel izq = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        izq.setOpaque(false);
        izq.add(Tema.etiqueta(titulo + "   ", Font.BOLD, 15.5f, Tema.TEXTO));
        izq.add(contador);

        // BOTÓN ORDENAR
        JComboBox<String> ordenar = new JComboBox<>(new String[]{"Más recientes", "Nombre (A-Z)", "Tamaño"});
        ordenar.setFont(Tema.fuente(Font.PLAIN, 13));
        ordenar.setFocusable(false);
        ordenar.setCursor(new Cursor(Cursor.HAND_CURSOR));
        ordenar.addActionListener(e -> {
            String elegido = (String) ordenar.getSelectedItem();
            if (elegido != null && !elegido.equals(ordenActual)) {
                ordenActual = elegido;
                for (JComboBox<String> otro : selectoresOrden) otro.setSelectedItem(elegido);
                repintarListas();
            }
        });
        selectoresOrden.add(ordenar);
        JPanel der = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        der.setOpaque(false);
        der.add(Tema.etiqueta("Ordenar por", Font.PLAIN, 12.5f, Tema.TEXTO_SUAVE));
        der.add(ordenar);

        cabecera.add(izq, BorderLayout.WEST);
        cabecera.add(der, BorderLayout.EAST);

        lista.setLayout(new BoxLayout(lista, BoxLayout.Y_AXIS));
        lista.setOpaque(false);

        tarjeta.add(cabecera, BorderLayout.NORTH);
        tarjeta.add(lista, BorderLayout.CENTER);
        return tarjeta;
    }

    private void repintarListas() {

        String filtro = barraSuperior.getTextoBusqueda().trim().toLowerCase(Locale.ROOT);
        List<ArchivoInfo> mios = new ArrayList<>();
        List<ArchivoInfo> compartidos = new ArrayList<>();

        for (ArchivoInfo a : archivos) {
            boolean esMio = a.propietario().equals(usuarioActual);
            boolean coincide = filtro.isEmpty()
                    || a.nombre().toLowerCase(Locale.ROOT).contains(filtro)
                    || a.propietario().toLowerCase(Locale.ROOT).contains(filtro);
            if (!coincide) continue;
            (esMio ? mios : compartidos).add(a);
        }

        Comparator<ArchivoInfo> comp;
        switch (ordenActual) {
            case "Nombre (A-Z)": comp = Comparator.comparing(a -> a.nombre().toLowerCase(Locale.ROOT)); break;
            case "Tamaño": comp = Comparator.comparingLong(ArchivoInfo::tamano).reversed(); break;
            default: comp = Comparator.comparing((ArchivoInfo a) -> a.fecha() == null ? "" : a.fecha()).reversed()
                    .thenComparing(a -> -parseId(a.id()));
        }
        mios.sort(comp);
        compartidos.sort(comp);

        long totalMios = archivos.stream().filter(a -> a.propietario().equals(usuarioActual)).count();
        contadorMios.setText(mios.size() + (mios.size() == 1 ? " archivo" : " archivos"));
        contadorCompartidos.setText(compartidos.size() + (compartidos.size() == 1 ? " archivo" : " archivos"));

        rellenarLista(listaArchivos, mios, true, filtro.isEmpty());
        rellenarLista(listaCompartidos, compartidos, false, filtro.isEmpty());
    }

    private static long parseId(String id) {
        try { return Long.parseLong(id); } catch (Exception e) { return 0; }
    }

    private void rellenarLista(JPanel lista, List<ArchivoInfo> datos, boolean propios, boolean sinFiltro) {

        lista.removeAll();
        lista.add(crearCabecera());

        if (datos.isEmpty()) {
            lista.add(crearVacio(propios, sinFiltro));
        }

        for (ArchivoInfo a : datos) {
            lista.add(crearFilaArchivo(a, propios));
        }

        lista.revalidate();
        lista.repaint();
    }

    private JPanel crearVacio(boolean propios, boolean sinFiltro) {
        JPanel vacio = new JPanel();
        vacio.setOpaque(false);
        vacio.setLayout(new BoxLayout(vacio, BoxLayout.Y_AXIS));
        vacio.setBorder(new EmptyBorder(40, 0, 40, 0));
        vacio.setAlignmentX(LEFT_ALIGNMENT);

        String titulo, texto;
        if (!sinFiltro) {
            titulo = "No hay resultados";
            texto = "Ningún archivo coincide con la búsqueda.";
        } else if (propios) {
            titulo = "Aún no tienes archivos";
            texto = "Arrastra archivos aquí o pulsa «Subir archivos». Se cifran en tu equipo antes de enviarse.";
        } else {
            titulo = "Nadie ha compartido archivos contigo todavía";
            texto = "Cuando otro usuario comparta un archivo contigo aparecerá aquí.";
        }

        JLabel ic = new JLabel(new Tema.Icono(propios && sinFiltro ? "subir" : "archivos", 40, new Color(163, 163, 163)));
        JLabel t1 = Tema.etiqueta(titulo, Font.BOLD, 15, Tema.TEXTO);
        JLabel t2 = Tema.etiqueta(texto, Font.PLAIN, 13, Tema.TEXTO_SUAVE);
        for (JComponent c : new JComponent[]{ic, t1, t2}) c.setAlignmentX(CENTER_ALIGNMENT);
        vacio.add(ic);
        vacio.add(Box.createVerticalStrut(12));
        vacio.add(t1);
        vacio.add(Box.createVerticalStrut(6));
        vacio.add(t2);

        if (propios && sinFiltro) {
            Tema.Boton subir = new Tema.Boton("Seleccionar archivos", new Tema.Icono("subir", 16, Tema.PRIMARIO), Tema.Estilo.SECUNDARIO);
            subir.setForeground(Tema.PRIMARIO);
            subir.setAlignmentX(CENTER_ALIGNMENT);
            subir.addActionListener(e -> acciones.seleccionarYSubir());
            vacio.add(Box.createVerticalStrut(16));
            vacio.add(subir);
        }
        return vacio;
    }

    // CABECERA DE LA LISTA
    private JPanel crearCabecera() {

        JPanel fila = new JPanel(new GridBagLayout());
        fila.setBackground(Tema.FONDO);
        fila.setBorder(new EmptyBorder(0, 16, 0, 12));
        fila.setAlignmentX(LEFT_ALIGNMENT);
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        fila.setPreferredSize(new Dimension(600, 38));

        anyadirColumnas(fila,
                crearCelda("NOMBRE"),
                crearCelda("PROPIETARIO"),
                crearCelda("TAMAÑO"),
                crearCelda("SUBIDO"),
                crearCelda("ACCIONES"));
        return fila;
    }

    // FILA DE UN ARCHIVO:  [ nombre | propietario ]  [Descargar] [Compartir] [Eliminar]
    private JPanel crearFilaArchivo(ArchivoInfo archivo, boolean esMio) {

        JPanel fila = new JPanel(new GridBagLayout());
        fila.setBackground(Tema.SUPERFICIE);
        fila.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(240, 240, 240)),
                new EmptyBorder(0, 16, 0, 12)));
        fila.setAlignmentX(LEFT_ALIGNMENT);
        fila.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        fila.setPreferredSize(new Dimension(600, 64));

        JLabel nombre = Tema.etiqueta(archivo.nombre(), Font.BOLD, 13.5f, Tema.TEXTO);
        nombre.setToolTipText(archivo.nombre());
        JLabel detalle = Tema.etiqueta(" AES-128-GCM · firmado", Font.PLAIN, 11.5f, Tema.TEXTO_SUAVE);
        detalle.setIcon(new Tema.Icono("candado", 11, Tema.TEXTO_SUAVE));
        JPanel textosNombre = new JPanel();
        textosNombre.setOpaque(false);
        textosNombre.setLayout(new BoxLayout(textosNombre, BoxLayout.Y_AXIS));
        textosNombre.add(nombre);
        textosNombre.add(Box.createVerticalStrut(2));
        textosNombre.add(detalle);
        JPanel celdaNombre = new JPanel(new BorderLayout(12, 0));
        celdaNombre.setOpaque(false);
        JPanel envIcono = new JPanel(new GridBagLayout());
        envIcono.setOpaque(false);
        envIcono.add(new JLabel(new Tema.IconoArchivo(archivo.nombre(), 38)));
        celdaNombre.add(envIcono, BorderLayout.WEST);
        celdaNombre.add(textosNombre, BorderLayout.CENTER);

        JPanel celdaProp = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        celdaProp.setOpaque(false);
        Tema.Avatar av = new Tema.Avatar(24);
        av.setNombre(archivo.propietario());
        celdaProp.add(av);
        celdaProp.add(Tema.etiqueta(esMio ? "Tú" : archivo.propietario(), Font.PLAIN, 13, Tema.TEXTO));

        JLabel tam = Tema.etiqueta(Tema.tamano(archivo.tamano()), Font.PLAIN, 13, Tema.TEXTO_SUAVE);
        JLabel fecha = Tema.etiqueta(formatearFecha(archivo.fecha()), Font.PLAIN, 13, Tema.TEXTO_SUAVE);

        // Botones de acción
        Tema.Boton descargar = Tema.botonIcono("descargar", Tema.PRIMARIO, "Descargar y descifrar");
        Tema.Boton compartir = Tema.botonIcono("compartir", Tema.PRIMARIO, "Compartir con otro usuario");
        Tema.Boton eliminar  = Tema.botonIcono("eliminar", Tema.PELIGRO, "Eliminar");

        descargar.addActionListener(e -> acciones.descargar(archivo));
        compartir.addActionListener(e -> acciones.compartir(archivo));
        eliminar.addActionListener(e -> acciones.eliminar(archivo));

        JPanel panelBotones = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        panelBotones.setOpaque(false);
        panelBotones.add(descargar);

        // Solo el propietario puede compartir o borrar (el servidor también lo comprueba,
        // pero así el usuario lo ve antes de intentarlo).
        if (esMio) {
            panelBotones.add(compartir);
            panelBotones.add(eliminar);
        }

        anyadirColumnas(fila, celdaNombre, celdaProp, tam, fecha, panelBotones);

        // Efecto hover + menú con clic derecho (mismas acciones que los botones)
        MouseAdapter raton = new MouseAdapter() {

            @Override
            public void mouseEntered(MouseEvent e) {
                fila.setBackground(Tema.HOVER_FILA);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), fila);
                if (!fila.contains(p)) fila.setBackground(Tema.SUPERFICIE);
            }

            @Override
            public void mouseClicked(MouseEvent e) {

                if (SwingUtilities.isRightMouseButton(e)) {

                    JPopupMenu menuContextual = new JPopupMenu();

                    JMenuItem itemDescargar = new JMenuItem("Descargar", new Tema.Icono("descargar", 15, Tema.TEXTO_SUAVE));
                    JMenuItem itemCompartir = new JMenuItem("Compartir", new Tema.Icono("compartir", 15, Tema.TEXTO_SUAVE));
                    JMenuItem itemEliminar  = new JMenuItem("Eliminar", new Tema.Icono("eliminar", 15, Tema.PELIGRO));

                    itemDescargar.addActionListener(ev -> acciones.descargar(archivo));
                    itemCompartir.addActionListener(ev -> acciones.compartir(archivo));
                    itemEliminar.addActionListener(ev -> acciones.eliminar(archivo));

                    itemCompartir.setEnabled(esMio);
                    itemEliminar.setEnabled(esMio);

                    menuContextual.add(itemDescargar);
                    menuContextual.add(itemCompartir);
                    menuContextual.addSeparator();
                    menuContextual.add(itemEliminar);

                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), fila);
                    menuContextual.show(fila, p.x, p.y);
                } else if (e.getClickCount() == 2) {
                    acciones.descargar(archivo);
                }
            }
        };
        fila.addMouseListener(raton);
        for (Component c : new Component[]{celdaNombre, nombre, detalle, celdaProp, tam, fecha}) {
            c.addMouseListener(raton);
        }

        return fila;
    }

    private void anyadirColumnas(JPanel fila, JComponent nombre, JComponent propietario, JComponent tamano, JComponent fecha, JComponent acciones) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.WEST;

        c.gridx = 0; c.weightx = 1;
        fila.add(nombre, c);

        c.weightx = 0;
        c.gridx = 1; fila.add(fijo(propietario, ANCHO_PROPIETARIO), c);
        c.gridx = 2; fila.add(fijo(tamano, ANCHO_TAMANO), c);
        c.gridx = 3; fila.add(fijo(fecha, ANCHO_FECHA), c);
        c.gridx = 4; fila.add(fijo(acciones, ANCHO_ACCIONES), c);
    }

    private JComponent fijo(JComponent comp, int ancho) {
        Dimension d = new Dimension(ancho, Math.max(comp.getPreferredSize().height, 20));
        comp.setPreferredSize(d);
        comp.setMinimumSize(d);
        return comp;
    }

    // CELDA DE TEXTO (cabecera o fila normal)
    private JLabel crearCelda(String texto) {

        JLabel etiqueta = Tema.etiqueta(texto, Font.BOLD, 11, Tema.TEXTO_SUAVE);
        etiqueta.setBorder(new EmptyBorder(0, 0, 0, 0));

        return etiqueta;
    }

    private static String formatearFecha(String iso) {
        if (iso == null || iso.isBlank()) return "—";
        try {
            return FORMATO_FECHA.format(Instant.parse(iso));
        } catch (Exception e) {
            return iso;
        }
    }

    private void instalarArrastrar(JComponent raiz) {
        TransferHandler manejador = new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport soporte) {
                return soporte.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            @SuppressWarnings("unchecked")
            public boolean importData(TransferSupport soporte) {
                if (!canImport(soporte)) return false;
                try {
                    List<File> lista = (List<File>) soporte.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    acciones.subir(lista);
                    return true;
                } catch (Exception ex) {
                    return false;
                }
            }
        };
        aplicarManejador(raiz, manejador);
    }

    private void aplicarManejador(Component c, TransferHandler manejador) {
        if (c instanceof JPanel || c instanceof JScrollPane || c instanceof JViewport || c instanceof JLayeredPane) {
            ((JComponent) c).setTransferHandler(manejador);
        }
        if (c instanceof Container) {
            for (Component hijo : ((Container) c).getComponents()) {
                aplicarManejador(hijo, manejador);
            }
        }
    }
}