package ui;

import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Locale;

public final class Tema
{
    private Tema() {}

    public static final Color FONDO = new Color(250, 250, 250);
    public static final Color SUPERFICIE = Color.WHITE;
    public static final Color BORDE = new Color(229, 229, 229);
    public static final Color TEXTO = new Color(17, 17, 17);
    public static final Color TEXTO_SUAVE = new Color(115, 115, 115);
    public static final Color PRIMARIO = new Color(17, 17, 17);
    public static final Color PRIMARIO_HOVER = new Color(55, 55, 55);
    public static final Color PRIMARIO_SUAVE = new Color(243, 243, 243);
    public static final Color SECUNDARIO = new Color(64, 64, 64);
    public static final Color EXITO = new Color(17, 17, 17);
    public static final Color EXITO_SUAVE = new Color(240, 240, 240);
    public static final Color AVISO = new Color(115, 115, 115);
    public static final Color AVISO_SUAVE = new Color(245, 245, 245);
    public static final Color PELIGRO = new Color(185, 28, 28);
    public static final Color PELIGRO_SUAVE = new Color(254, 242, 242);
    public static final Color HOVER_FILA = new Color(247, 247, 247);

    public static final Color LATERAL = Color.WHITE;
    public static final Color LATERAL_HOVER = new Color(243, 243, 243);
    public static final Color LATERAL_TEXTO = new Color(82, 82, 82);

    private static final String FAMILIA = elegirFamilia();

    private static String elegirFamilia()
    {
        String[] preferidas = {"Segoe UI", "Inter", "Helvetica Neue", "Ubuntu", "DejaVu Sans"};
        String[] disponibles = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT);
        for (String p : preferidas)
            for (String d : disponibles)
                if (d.equalsIgnoreCase(p)) return d;
        return Font.SANS_SERIF;
    }

    public static Font fuente(int estilo, float tamano)
    {
        return new Font(FAMILIA, estilo, Math.round(tamano));
    }

    public static void aplicarGlobal()
    {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) {}
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        UIManager.put("OptionPane.messageFont", fuente(Font.PLAIN, 13));
        UIManager.put("OptionPane.buttonFont", fuente(Font.PLAIN, 13));
        UIManager.put("ToolTip.font", fuente(Font.PLAIN, 12));
        UIManager.put("ToolTip.background", TEXTO);
        UIManager.put("ToolTip.foreground", Color.WHITE);
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(6, 9, 6, 9));
        UIManager.put("PopupMenu.border", BorderFactory.createLineBorder(BORDE));
        UIManager.put("MenuItem.font", fuente(Font.PLAIN, 13));
    }

    public static JLabel etiqueta(String texto, int estilo, float tamano, Color color)
    {
        JLabel l = new JLabel(texto);
        l.setFont(fuente(estilo, tamano));
        l.setForeground(color);
        return l;
    }

    public static void suavizar(Graphics2D g)
    {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }


    public enum Estilo { PRIMARIO, SECUNDARIO, PELIGRO, FANTASMA, ENLACE, LATERAL }

    public static class Boton extends JButton
    {
        private final Estilo estilo;
        private boolean encima = false;
        private int radio = 6;

        public Boton(String texto, Estilo estilo)
        {
            this(texto, null, estilo);
        }

        public Boton(String texto, Icon icono, Estilo estilo)
        {
            super(texto, icono);
            this.estilo = estilo;
            setFont(fuente(estilo == Estilo.ENLACE ? Font.PLAIN : Font.BOLD, 13.5f));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setIconTextGap(8);
            setBorder(BorderFactory.createEmptyBorder(10, 18, 10, 18));
            switch (estilo)
            {
                case PRIMARIO: case PELIGRO: setForeground(Color.WHITE); break;
                case ENLACE: setForeground(PRIMARIO); setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2)); break;
                case LATERAL: setForeground(LATERAL_TEXTO); break;
                default: setForeground(TEXTO);
            }
            addMouseListener(new MouseAdapter()
            {
                @Override public void mouseEntered(MouseEvent e) { encima = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { encima = false; repaint(); }
            });
        }

        public void setRadio(int radio) { this.radio = radio; }

        @Override
        protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            suavizar(g2);
            boolean activo = isEnabled();
            boolean pulsado = getModel().isPressed();
            Color fondo = null, borde = null;
            switch (estilo)
            {
                case PRIMARIO:
                    fondo = pulsado ? PRIMARIO_HOVER.darker() : (encima ? PRIMARIO_HOVER : PRIMARIO);
                    break;
                case PELIGRO:
                    fondo = encima ? PELIGRO.darker() : PELIGRO;
                    break;
                case SECUNDARIO:
                    fondo = encima ? HOVER_FILA : SUPERFICIE;
                    borde = encima ? new Color(163, 163, 163) : new Color(212, 212, 212);
                    break;
                case FANTASMA:
                    fondo = encima ? PRIMARIO_SUAVE : null;
                    break;
                case LATERAL:
                    fondo = encima ? LATERAL_HOVER : null;
                    break;
                case ENLACE:
                    break;
            }
            if (!activo) g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f));
            if (fondo != null)
            {
                g2.setColor(fondo);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), radio, radio));
            }
            if (borde != null)
            {
                g2.setColor(borde);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, radio, radio));
            }
            if (estilo == Estilo.ENLACE && encima)
            {
                setForeground(PRIMARIO_HOVER);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static Boton botonIcono(String icono, Color color, String ayuda)
    {
        Boton b = new Boton(null, new Icono(icono, 16, color), Estilo.FANTASMA);
        b.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        b.setToolTipText(ayuda);
        b.setRadio(8);
        return b;
    }


    public static class BordeCampo extends AbstractBorder
    {
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int w, int h)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            suavizar(g2);
            boolean foco = c.hasFocus();
            g2.setStroke(new BasicStroke(foco ? 1.5f : 1f));
            g2.setColor(foco ? PRIMARIO : new Color(212, 212, 212));
            g2.draw(new RoundRectangle2D.Float(x + 1, y + 1, w - 2, h - 2, 6, 6));
            g2.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) { return new Insets(10, 14, 10, 14); }

        @Override
        public Insets getBorderInsets(Component c, Insets i)
        {
            i.top = 10; i.left = 14; i.bottom = 10; i.right = 14;
            return i;
        }
    }

    private static void configurarCampo(JTextField campo, String placeholder)
    {
        campo.setFont(fuente(Font.PLAIN, 14));
        campo.setForeground(TEXTO);
        campo.setBackground(SUPERFICIE);
        campo.setCaretColor(PRIMARIO);
        campo.setBorder(new BordeCampo());
        campo.setOpaque(false);
        campo.putClientProperty("placeholder", placeholder);
        campo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        campo.setPreferredSize(new Dimension(320, 46));
        campo.setAlignmentX(Component.LEFT_ALIGNMENT);
        campo.addFocusListener(new FocusAdapter()
        {
            @Override public void focusGained(FocusEvent e) { campo.repaint(); }
            @Override public void focusLost(FocusEvent e) { campo.repaint(); }
        });
    }

    private static void pintarFondoYPlaceholder(JTextField campo, Graphics g, boolean vacio)
    {
        Graphics2D g2 = (Graphics2D) g.create();
        suavizar(g2);
        g2.setColor(campo.isEnabled() ? SUPERFICIE : FONDO);
        g2.fill(new RoundRectangle2D.Float(1, 1, campo.getWidth() - 2, campo.getHeight() - 2, 6, 6));
        g2.dispose();
    }

    private static void pintarPlaceholder(JTextField campo, Graphics g)
    {
        Object ph = campo.getClientProperty("placeholder");
        if (ph == null || campo.getDocument().getLength() > 0) return;
        Graphics2D g2 = (Graphics2D) g.create();
        suavizar(g2);
        g2.setColor(new Color(163, 163, 163));
        g2.setFont(fuente(Font.PLAIN, 14));
        Insets in = campo.getInsets();
        FontMetrics fm = g2.getFontMetrics();
        int y = (campo.getHeight() - fm.getHeight()) / 2 + fm.getAscent();
        g2.drawString(ph.toString(), in.left, y);
        g2.dispose();
    }

    public static JTextField campoTexto(String placeholder)
    {
        JTextField campo = new JTextField()
        {
            @Override
            protected void paintComponent(Graphics g)
            {
                pintarFondoYPlaceholder(this, g, getDocument().getLength() == 0);
                super.paintComponent(g);
                pintarPlaceholder(this, g);
            }
        };
        configurarCampo(campo, placeholder);
        return campo;
    }

    public static JPasswordField campoPassword(String placeholder)
    {
        JPasswordField campo = new JPasswordField()
        {
            @Override
            protected void paintComponent(Graphics g)
            {
                pintarFondoYPlaceholder(this, g, getDocument().getLength() == 0);
                super.paintComponent(g);
                pintarPlaceholder(this, g);
            }
        };
        configurarCampo(campo, placeholder);
        campo.setEchoChar('•');
        return campo;
    }

    public static JComponent conOjo(JPasswordField campo)
    {
        JPanel envoltorio = new JPanel(new BorderLayout());
        envoltorio.setOpaque(false);
        envoltorio.setAlignmentX(Component.LEFT_ALIGNMENT);
        envoltorio.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        JLayeredPane capas = new JLayeredPane()
        {
            @Override
            public void doLayout()
            {
                campo.setBounds(0, 0, getWidth(), getHeight());
                Component ojo = getComponent(0) == campo ? getComponent(1) : getComponent(0);
                ojo.setBounds(getWidth() - 42, (getHeight() - 32) / 2, 32, 32);
            }

            @Override
            public Dimension getPreferredSize() { return campo.getPreferredSize(); }
        };
        Boton ojo = botonIcono("ojo", TEXTO_SUAVE, "Mostrar / ocultar contraseña");
        ojo.addActionListener(e -> {
            boolean oculta = campo.getEchoChar() != 0;
            campo.setEchoChar(oculta ? (char) 0 : '•');
            ojo.setIcon(new Icono(oculta ? "ojo-tachado" : "ojo", 16, TEXTO_SUAVE));
        });
        campo.setBorder(BorderFactory.createCompoundBorder(new BordeCampo(), BorderFactory.createEmptyBorder(0, 0, 0, 30)));
        capas.add(campo, JLayeredPane.DEFAULT_LAYER);
        capas.add(ojo, JLayeredPane.PALETTE_LAYER);
        envoltorio.add(capas);
        return envoltorio;
    }


    public static class Tarjeta extends JPanel
    {
        private final int radio;
        private Color fondo = SUPERFICIE;

        public Tarjeta(LayoutManager layout)
        {
            this(layout, 8);
        }

        public Tarjeta(LayoutManager layout, int radio)
        {
            super(layout);
            this.radio = radio;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        }

        public void setFondo(Color c) { fondo = c; repaint(); }

        @Override
        protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            suavizar(g2);
            int w = getWidth(), h = getHeight();
            g2.setColor(fondo);
            g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, radio, radio));
            g2.setColor(BORDE);
            g2.draw(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, radio, radio));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static JLabel insignia(String texto, Color fondo, Color color)
    {
        JLabel l = new JLabel(texto)
        {
            @Override
            protected void paintComponent(Graphics g)
            {
                Graphics2D g2 = (Graphics2D) g.create();
                suavizar(g2);
                g2.setColor((Color) getClientProperty("fondo"));
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        l.putClientProperty("fondo", fondo);
        l.setFont(fuente(Font.BOLD, 11.5f));
        l.setForeground(color);
        l.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        return l;
    }

    public static void cambiarInsignia(JLabel l, String texto, Color fondo, Color color)
    {
        l.setText(texto);
        l.putClientProperty("fondo", fondo);
        l.setForeground(color);
        l.repaint();
    }

    public static void scrollFino(JScrollPane scroll)
    {
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        scroll.getVerticalScrollBar().setUI(new BasicScrollBarUI()
        {
            @Override protected void configureScrollBarColors() { thumbColor = new Color(212, 212, 212); trackColor = FONDO; }
            @Override protected JButton createDecreaseButton(int o) { return botonVacio(); }
            @Override protected JButton createIncreaseButton(int o) { return botonVacio(); }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {}
            @Override
            protected void paintThumb(Graphics g, JComponent c, Rectangle r)
            {
                Graphics2D g2 = (Graphics2D) g.create();
                suavizar(g2);
                g2.setColor(thumbColor);
                g2.fill(new RoundRectangle2D.Float(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 6, 6));
                g2.dispose();
            }
            private JButton botonVacio()
            {
                JButton b = new JButton();
                b.setPreferredSize(new Dimension(0, 0));
                return b;
            }
        });
    }


    public static class Icono implements Icon
    {
        private final String nombre;
        private final int tam;
        private final Color color;

        public Icono(String nombre, int tam, Color color)
        {
            this.nombre = nombre;
            this.tam = tam;
            this.color = color;
        }

        @Override public int getIconWidth() { return tam; }
        @Override public int getIconHeight() { return tam; }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            suavizar(g2);
            g2.translate(x, y);
            float s = tam / 24f;
            g2.scale(s, s);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D p = new Path2D.Float();
            switch (nombre)
            {
                case "nube":
                    p.moveTo(7, 19); p.lineTo(17.5, 19);
                    p.curveTo(20.5, 19, 22.5, 16.8, 22.5, 14.3);
                    p.curveTo(22.5, 11.8, 20.6, 9.8, 18.2, 9.6);
                    p.curveTo(17.4, 6.4, 14.6, 4.2, 11.5, 4.2);
                    p.curveTo(7.9, 4.2, 5, 6.9, 4.7, 10.4);
                    p.curveTo(2.8, 11.1, 1.5, 12.9, 1.5, 14.9);
                    p.curveTo(1.5, 17.2, 3.6, 19, 7, 19);
                    g2.draw(p);
                    break;
                case "archivos":
                    p.moveTo(3, 7); p.lineTo(3, 18); p.quadTo(3, 20, 5, 20); p.lineTo(19, 20); p.quadTo(21, 20, 21, 18);
                    p.lineTo(21, 9); p.quadTo(21, 7, 19, 7); p.lineTo(12, 7); p.lineTo(10, 4.5); p.lineTo(5, 4.5); p.quadTo(3, 4.5, 3, 7);
                    g2.draw(p);
                    break;
                case "compartido":
                    g2.draw(new Ellipse2D.Float(5.5f, 4, 6, 6));
                    p.moveTo(2.5, 20); p.curveTo(2.5, 15.5, 5.5, 13, 8.5, 13); p.curveTo(11.5, 13, 14.5, 15.5, 14.5, 20);
                    p.moveTo(15, 4.5); p.curveTo(18.5, 4.5, 18.5, 10, 15, 10);
                    p.moveTo(17, 13.3); p.curveTo(19.5, 14, 21.5, 16, 21.5, 20);
                    g2.draw(p);
                    break;
                case "escudo":
                    p.moveTo(12, 2.5); p.lineTo(20, 5.5); p.lineTo(20, 11.5); p.curveTo(20, 16.5, 16.5, 20, 12, 21.5);
                    p.curveTo(7.5, 20, 4, 16.5, 4, 11.5); p.lineTo(4, 5.5); p.closePath();
                    p.moveTo(8.5, 12); p.lineTo(11, 14.5); p.lineTo(15.5, 9.5);
                    g2.draw(p);
                    break;
                case "salir":
                    p.moveTo(10, 4); p.lineTo(5, 4); p.quadTo(3, 4, 3, 6); p.lineTo(3, 18); p.quadTo(3, 20, 5, 20); p.lineTo(10, 20);
                    p.moveTo(15, 7.5); p.lineTo(20, 12); p.lineTo(15, 16.5); p.moveTo(20, 12); p.lineTo(9, 12);
                    g2.draw(p);
                    break;
                case "subir":
                    p.moveTo(12, 16); p.lineTo(12, 4); p.moveTo(7, 9); p.lineTo(12, 4); p.lineTo(17, 9);
                    p.moveTo(4, 15); p.lineTo(4, 18); p.quadTo(4, 20, 6, 20); p.lineTo(18, 20); p.quadTo(20, 20, 20, 18); p.lineTo(20, 15);
                    g2.draw(p);
                    break;
                case "descargar":
                    p.moveTo(12, 4); p.lineTo(12, 15); p.moveTo(7, 10); p.lineTo(12, 15); p.lineTo(17, 10);
                    p.moveTo(4, 15); p.lineTo(4, 18); p.quadTo(4, 20, 6, 20); p.lineTo(18, 20); p.quadTo(20, 20, 20, 18); p.lineTo(20, 15);
                    g2.draw(p);
                    break;
                case "compartir":
                    g2.draw(new Ellipse2D.Float(15, 2.5f, 6, 6));
                    g2.draw(new Ellipse2D.Float(3, 9, 6, 6));
                    g2.draw(new Ellipse2D.Float(15, 15.5f, 6, 6));
                    p.moveTo(8.6, 10.6); p.lineTo(15.4, 7); p.moveTo(8.6, 13.4); p.lineTo(15.4, 17);
                    g2.draw(p);
                    break;
                case "eliminar":
                    p.moveTo(4, 6.5); p.lineTo(20, 6.5); p.moveTo(9, 6.5); p.lineTo(9, 4); p.lineTo(15, 4); p.lineTo(15, 6.5);
                    p.moveTo(6, 6.5); p.lineTo(7, 19); p.quadTo(7.2, 20.5, 8.7, 20.5); p.lineTo(15.3, 20.5); p.quadTo(16.8, 20.5, 17, 19); p.lineTo(18, 6.5);
                    p.moveTo(10, 10.5); p.lineTo(10, 16.5); p.moveTo(14, 10.5); p.lineTo(14, 16.5);
                    g2.draw(p);
                    break;
                case "buscar":
                    g2.draw(new Ellipse2D.Float(3.5f, 3.5f, 13, 13));
                    p.moveTo(14.5, 14.5); p.lineTo(20.5, 20.5);
                    g2.draw(p);
                    break;
                case "refrescar":
                    p.moveTo(20, 12); p.curveTo(20, 16.4, 16.4, 20, 12, 20); p.curveTo(7.6, 20, 4, 16.4, 4, 12);
                    p.curveTo(4, 7.6, 7.6, 4, 12, 4); p.curveTo(14.6, 4, 16.9, 5.3, 18.4, 7.2);
                    p.moveTo(19, 3); p.lineTo(19, 7.5); p.lineTo(14.5, 7.5);
                    g2.draw(p);
                    break;
                case "candado":
                    g2.draw(new RoundRectangle2D.Float(4.5f, 10.5f, 15, 10.5f, 3, 3));
                    p.moveTo(8, 10.5); p.lineTo(8, 7.5); p.curveTo(8, 2.5, 16, 2.5, 16, 7.5); p.lineTo(16, 10.5);
                    p.moveTo(12, 14.5); p.lineTo(12, 17);
                    g2.draw(p);
                    break;
                case "llave":
                    g2.draw(new Ellipse2D.Float(2.5f, 11, 8, 8));
                    p.moveTo(9.5, 13); p.lineTo(20.5, 3.5); p.moveTo(16.5, 7); p.lineTo(19.5, 10); p.moveTo(14, 9.2); p.lineTo(16, 11.2);
                    g2.draw(p);
                    break;
                case "huella":
                    p.moveTo(5, 8); p.curveTo(8, 2, 16, 2, 19, 8);
                    p.moveTo(6, 19); p.curveTo(3.5, 14, 5.5, 8.5, 12, 8.5); p.curveTo(18.5, 8.5, 20, 14, 19, 17);
                    p.moveTo(9.5, 21); p.curveTo(8, 17, 8.5, 12, 12, 12); p.curveTo(15.5, 12, 15.5, 16, 15, 20);
                    p.moveTo(12, 15.5); p.lineTo(12.5, 21);
                    g2.draw(p);
                    break;
                case "firma":
                    p.moveTo(3, 17); p.curveTo(6, 9, 8, 7, 9.5, 9); p.curveTo(11, 11, 7, 17, 9.5, 17.5);
                    p.curveTo(12, 18, 13, 13, 15, 14); p.curveTo(16.5, 14.8, 16, 17, 18, 17); p.lineTo(21, 17);
                    p.moveTo(3, 21); p.lineTo(21, 21);
                    g2.draw(p);
                    break;
                case "reloj":
                    g2.draw(new Ellipse2D.Float(3, 3, 18, 18));
                    p.moveTo(12, 7); p.lineTo(12, 12); p.lineTo(15.5, 14);
                    g2.draw(p);
                    break;
                case "check":
                    p.moveTo(5, 12.5); p.lineTo(10, 17.5); p.lineTo(19.5, 7);
                    g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(p);
                    break;
                case "aviso":
                    p.moveTo(12, 3); p.lineTo(22, 20.5); p.lineTo(2, 20.5); p.closePath();
                    p.moveTo(12, 9.5); p.lineTo(12, 14); p.moveTo(12, 17.3); p.lineTo(12, 17.4);
                    g2.draw(p);
                    break;
                case "cruz":
                    p.moveTo(6, 6); p.lineTo(18, 18); p.moveTo(18, 6); p.lineTo(6, 18);
                    g2.draw(p);
                    break;
                case "ojo":
                case "ojo-tachado":
                    p.moveTo(2, 12); p.curveTo(5, 6, 9, 5, 12, 5); p.curveTo(15, 5, 19, 6, 22, 12);
                    p.curveTo(19, 18, 15, 19, 12, 19); p.curveTo(9, 19, 5, 18, 2, 12);
                    g2.draw(p);
                    g2.draw(new Ellipse2D.Float(9, 9, 6, 6));
                    if (nombre.equals("ojo-tachado"))
                        g2.draw(new java.awt.geom.Line2D.Float(4, 20, 20, 4));
                    break;
                case "varita":
                    p.moveTo(4, 20); p.lineTo(15, 9); p.moveTo(17, 3); p.lineTo(17, 6); p.moveTo(15.5, 4.5); p.lineTo(18.5, 4.5);
                    p.moveTo(20.5, 9); p.lineTo(20.5, 11); p.moveTo(19.5, 10); p.lineTo(21.5, 10);
                    p.moveTo(10, 3.5); p.lineTo(10, 5.5); p.moveTo(9, 4.5); p.lineTo(11, 4.5);
                    g2.draw(p);
                    break;
                case "copiar":
                    g2.draw(new RoundRectangle2D.Float(8, 8, 12.5f, 12.5f, 3, 3));
                    p.moveTo(16, 8); p.lineTo(16, 5.5); p.quadTo(16, 3.5, 14, 3.5); p.lineTo(5.5, 3.5); p.quadTo(3.5, 3.5, 3.5, 5.5);
                    p.lineTo(3.5, 14); p.quadTo(3.5, 16, 5.5, 16); p.lineTo(8, 16);
                    g2.draw(p);
                    break;
                default:
                    g2.draw(new Ellipse2D.Float(4, 4, 16, 16));
            }
            g2.dispose();
        }
    }

    public static class IconoArchivo implements Icon
    {
        private final String ext;
        private final int tam;

        public IconoArchivo(String nombre, int tam)
        {
            this.tam = tam;
            int i = nombre.lastIndexOf('.');
            String e = (i >= 0 && i < nombre.length() - 1) ? nombre.substring(i + 1).toUpperCase(Locale.ROOT) : "FILE";
            this.ext = e.length() > 4 ? e.substring(0, 4) : e;
        }

        @Override public int getIconWidth() { return tam; }
        @Override public int getIconHeight() { return tam; }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            suavizar(g2);
            g2.setColor(new Color(245, 245, 245));
            g2.fill(new RoundRectangle2D.Float(x, y, tam, tam, 6, 6));
            g2.setColor(BORDE);
            g2.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, tam - 1, tam - 1, 6, 6));
            g2.setColor(new Color(64, 64, 64));
            g2.setFont(fuente(Font.BOLD, ext.length() > 3 ? tam * 0.24f : tam * 0.28f));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(ext, x + (tam - fm.stringWidth(ext)) / 2f, y + (tam - fm.getHeight()) / 2f + fm.getAscent());
            g2.dispose();
        }
    }

    public static class Avatar extends JComponent
    {
        private String nombre = "?";
        private final int tam;

        public Avatar(int tam)
        {
            this.tam = tam;
            setPreferredSize(new Dimension(tam, tam));
            setMinimumSize(new Dimension(tam, tam));
            setMaximumSize(new Dimension(tam, tam));
        }

        public void setNombre(String nombre)
        {
            this.nombre = (nombre == null || nombre.isEmpty()) ? "?" : nombre;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            suavizar(g2);
            g2.setColor(TEXTO);
            g2.fill(new Ellipse2D.Float(0, 0, tam, tam));
            g2.setColor(Color.WHITE);
            g2.setFont(fuente(Font.BOLD, tam * 0.42f));
            String ini = nombre.substring(0, 1).toUpperCase(Locale.ROOT);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(ini, (tam - fm.stringWidth(ini)) / 2f, (tam - fm.getHeight()) / 2f + fm.getAscent());
            g2.dispose();
        }
    }

    public static Image iconoVentana()
    {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        suavizar(g);
        g.setColor(PRIMARIO);
        g.fill(new RoundRectangle2D.Float(0, 0, 64, 64, 14, 14));
        new Icono("nube", 40, Color.WHITE).paintIcon(null, g, 12, 12);
        g.dispose();
        return img;
    }

    public static String tamano(long bytes)
    {
        if (bytes < 1024) return bytes + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double v = bytes;
        int i = -1;
        do { v /= 1024; i++; } while (v >= 1024 && i < u.length - 1);
        return String.format(Locale.forLanguageTag("es"), v >= 100 ? "%.0f %s" : "%.1f %s", v, u[i]);
    }
}