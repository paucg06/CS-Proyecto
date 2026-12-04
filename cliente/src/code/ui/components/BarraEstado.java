package ui.components;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;

import ui.Tema;

public class BarraEstado extends JPanel
{
    private final JLabel icono = new JLabel();
    private final JLabel texto = Tema.etiqueta("", Font.PLAIN, 13, Tema.TEXTO);
    private final JProgressBar barra = new JProgressBar(0, 100);
    private final Tema.Boton accion = new Tema.Boton("", Tema.Estilo.ENLACE);
    private final Tema.Boton cerrar = Tema.botonIcono("cruz", Tema.TEXTO_SUAVE, "Cerrar");
    private final Timer temporizador;
    private Color acento = Tema.PRIMARIO;
    private Runnable alAccion = null;

    public BarraEstado()
    {
        setLayout(new BorderLayout(12, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 10));
        setVisible(false);

        barra.setPreferredSize(new Dimension(200, 6));
        barra.setBorderPainted(false);
        barra.setForeground(Tema.PRIMARIO);
        barra.setBackground(Tema.PRIMARIO_SUAVE);

        JPanel centro = new JPanel(new BorderLayout(14, 0));
        centro.setOpaque(false);
        centro.add(texto, BorderLayout.CENTER);
        JPanel envBarra = new JPanel(new GridBagLayout());
        envBarra.setOpaque(false);
        envBarra.add(barra);
        centro.add(envBarra, BorderLayout.EAST);

        JPanel derecha = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        derecha.setOpaque(false);
        derecha.add(accion);
        derecha.add(cerrar);

        add(icono, BorderLayout.WEST);
        add(centro, BorderLayout.CENTER);
        add(derecha, BorderLayout.EAST);

        accion.addActionListener(e -> { if (alAccion != null) alAccion.run(); ocultar(); });
        cerrar.addActionListener(e -> ocultar());

        temporizador = new Timer(6000, e -> ocultar());
        temporizador.setRepeats(false);
    }

    public void progreso(String mensaje, int porcentaje)
    {
        temporizador.stop();
        mostrar(mensaje, "reloj", Tema.PRIMARIO, null, null);
        barra.setVisible(true);
        barra.setIndeterminate(porcentaje < 0);
        if (porcentaje >= 0) barra.setValue(porcentaje);
        cerrar.setVisible(false);
    }

    public void exito(String mensaje)
    {
        exito(mensaje, null, null);
    }

    public void exito(String mensaje, String textoAccion, Runnable alAccion)
    {
        mostrar(mensaje, "check", Tema.EXITO, textoAccion, alAccion);
        temporizador.setInitialDelay(textoAccion == null ? 5000 : 12000);
        temporizador.restart();
    }

    public void error(String mensaje)
    {
        mostrar(mensaje, "aviso", Tema.PELIGRO, null, null);
        temporizador.setInitialDelay(10000);
        temporizador.restart();
    }

    public void ocultar()
    {
        temporizador.stop();
        setVisible(false);
    }

    private void mostrar(String mensaje, String nombreIcono, Color color, String textoAccion, Runnable alAccion)
    {
        this.acento = color;
        this.alAccion = alAccion;
        icono.setIcon(new Tema.Icono(nombreIcono, 18, color));
        texto.setText("<html>" + mensaje.replace("\n", "<br>") + "</html>");
        barra.setVisible(false);
        cerrar.setVisible(true);
        accion.setVisible(textoAccion != null);
        if (textoAccion != null) accion.setText(textoAccion);
        setVisible(true);
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g)
    {
        Graphics2D g2 = (Graphics2D) g.create();
        Tema.suavizar(g2);
        int w = getWidth(), h = getHeight();
        g2.setColor(new Color(15, 23, 42, 18));
        g2.fill(new RoundRectangle2D.Float(1, 3, w - 2, h - 3, 14, 14));
        g2.setColor(Tema.SUPERFICIE);
        g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 4, 14, 14));
        g2.setColor(Tema.BORDE);
        g2.draw(new RoundRectangle2D.Float(0, 0, w - 1, h - 4, 14, 14));
        g2.setColor(acento);
        g2.fill(new RoundRectangle2D.Float(0, 0, 5, h - 4, 4, 4));
        g2.dispose();
        super.paintComponent(g);
    }
}
