package ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;

import org.json.JSONObject;

import service.ApiClient;
import service.SessionManager;

public final class DialogoDosFactores
{
    private DialogoDosFactores() {}


    public static void configurar(Component padre, Runnable alTerminar)
    {
        new SwingWorker<JSONObject, Void>()
        {
            @Override
            protected JSONObject doInBackground()
            {
                return new JSONObject(ApiClient.Setup2FA());
            }

            @Override
            protected void done()
            {
                try
                {
                    JSONObject datos = get();
                    mostrarConfiguracion(padre, datos.getString("secret"), datos.getString("uri"), alTerminar);
                }
                catch (Exception ex)
                {
                    JOptionPane.showMessageDialog(padre, ApiClient.MensajeError(ex), "Verificación en dos pasos", JOptionPane.ERROR_MESSAGE);
                    alTerminar.run();
                }
            }
        }.execute();
    }

    private static void mostrarConfiguracion(Component padre, String secreto, String uri, Runnable alTerminar)
    {
        JDialog d = crearDialogo(padre, "Activar verificación en dos pasos");

        JPanel cont = new JPanel();
        cont.setLayout(new BoxLayout(cont, BoxLayout.Y_AXIS));
        cont.setBackground(Tema.SUPERFICIE);
        cont.setBorder(new EmptyBorder(26, 30, 24, 30));

        JLabel titulo = Tema.etiqueta("Protege tu cuenta con un segundo factor", Font.BOLD, 19, Tema.TEXTO);
        JLabel paso1 = Tema.etiqueta("<html><div style='width:400px'><b>1.</b> Abre Google Authenticator, Microsoft Authenticator o similar y "
                + "escanea este código QR.</div></html>", Font.PLAIN, 13, Tema.TEXTO_SUAVE);

        BufferedImage qr = QrCode.codificar(uri).aImagen(5, Tema.TEXTO, Color.WHITE);
        JLabel imagenQr = new JLabel(new ImageIcon(qr));
        imagenQr.setBorder(BorderFactory.createLineBorder(Tema.BORDE));
        JPanel filaQr = new JPanel(new FlowLayout(FlowLayout.CENTER));
        filaQr.setOpaque(false);
        filaQr.add(imagenQr);

        JLabel noPuedes = Tema.etiqueta("¿No puedes escanearlo? Introduce esta clave manualmente:", Font.PLAIN, 12, Tema.TEXTO_SUAVE);
        JPanel filaClave = new JPanel(new BorderLayout(8, 0));
        filaClave.setOpaque(false);
        JLabel clave = Tema.insignia(agrupar(secreto), Tema.PRIMARIO_SUAVE, Tema.PRIMARIO);
        clave.setFont(new Font(Font.MONOSPACED, Font.BOLD, 13));
        Tema.Boton copiar = new Tema.Boton("Copiar", new Tema.Icono("copiar", 14, Tema.PRIMARIO), Tema.Estilo.ENLACE);
        copiar.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(secreto), null);
            copiar.setText("Copiada");
        });
        filaClave.add(clave, BorderLayout.WEST);
        filaClave.add(copiar, BorderLayout.EAST);

        JLabel paso2 = Tema.etiqueta("<html><b>2.</b> Escribe el código de 6 dígitos que muestra la app:</html>", Font.PLAIN, 13, Tema.TEXTO_SUAVE);
        JTextField campoCodigo = campoCodigo();
        JLabel error = Tema.etiqueta(" ", Font.PLAIN, 12, Tema.PELIGRO);

        Tema.Boton cancelar = new Tema.Boton("Ahora no", Tema.Estilo.SECUNDARIO);
        Tema.Boton activar = new Tema.Boton("Activar", new Tema.Icono("escudo", 16, Color.WHITE), Tema.Estilo.PRIMARIO);
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        botones.setOpaque(false);
        botones.add(cancelar);
        botones.add(activar);

        for (JComponent c : new JComponent[]{titulo, paso1, filaQr, noPuedes, filaClave, paso2, campoCodigo, error, botones})
            c.setAlignmentX(Component.LEFT_ALIGNMENT);

        cont.add(titulo);
        cont.add(Box.createVerticalStrut(12));
        cont.add(paso1);
        cont.add(Box.createVerticalStrut(12));
        cont.add(filaQr);
        cont.add(Box.createVerticalStrut(10));
        cont.add(noPuedes);
        cont.add(Box.createVerticalStrut(6));
        cont.add(filaClave);
        cont.add(Box.createVerticalStrut(18));
        cont.add(paso2);
        cont.add(Box.createVerticalStrut(8));
        cont.add(campoCodigo);
        cont.add(Box.createVerticalStrut(4));
        cont.add(error);
        cont.add(Box.createVerticalStrut(14));
        cont.add(botones);

        cancelar.addActionListener(e -> d.dispose());
        Runnable confirmar = () -> {
            String codigo = campoCodigo.getText().replace(" ", "");
            if (!codigo.matches("\\d{6}"))
            {
                error.setText("El código tiene 6 dígitos.");
                return;
            }
            activar.setEnabled(false);
            new SwingWorker<Void, Void>()
            {
                @Override
                protected Void doInBackground()
                {
                    ApiClient.Confirm2FA(codigo);
                    return null;
                }

                @Override
                protected void done()
                {
                    activar.setEnabled(true);
                    try
                    {
                        get();
                        SessionManager.setDosFactores(true);
                        d.dispose();
                        JOptionPane.showMessageDialog(padre,
                                "Verificación en dos pasos activada.\nA partir de ahora te pediremos el código al iniciar sesión.",
                                "2FA activado", JOptionPane.INFORMATION_MESSAGE);
                    }
                    catch (Exception ex)
                    {
                        error.setText(ApiClient.MensajeError(ex));
                        campoCodigo.selectAll();
                    }
                }
            }.execute();
        };
        activar.addActionListener(e -> confirmar.run());
        campoCodigo.addActionListener(e -> confirmar.run());

        d.addWindowListener(new java.awt.event.WindowAdapter()
        {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { alTerminar.run(); }
        });
        d.setContentPane(cont);
        d.pack();
        d.setLocationRelativeTo(padre);
        d.setVisible(true);
    }


    public static void desactivar(Component padre, Runnable alTerminar)
    {
        String codigo = pedirCodigo(padre, "Desactivar verificación en dos pasos",
                "Para desactivarla introduce un código actual de tu app de autenticación.", null);
        if (codigo == null) return;

        new SwingWorker<Void, Void>()
        {
            @Override
            protected Void doInBackground()
            {
                ApiClient.Disable2FA(codigo);
                return null;
            }

            @Override
            protected void done()
            {
                try
                {
                    get();
                    SessionManager.setDosFactores(false);
                    JOptionPane.showMessageDialog(padre, "Verificación en dos pasos desactivada.", "2FA", JOptionPane.INFORMATION_MESSAGE);
                }
                catch (Exception ex)
                {
                    JOptionPane.showMessageDialog(padre, ApiClient.MensajeError(ex), "No se pudo desactivar", JOptionPane.ERROR_MESSAGE);
                }
                alTerminar.run();
            }
        }.execute();
    }


    public static String pedirCodigo(Component padre, String tituloTexto, String explicacion, String mensajeError)
    {
        JDialog d = crearDialogo(padre, tituloTexto);
        String[] resultado = {null};

        JPanel cont = new JPanel();
        cont.setLayout(new BoxLayout(cont, BoxLayout.Y_AXIS));
        cont.setBackground(Tema.SUPERFICIE);
        cont.setBorder(new EmptyBorder(26, 30, 24, 30));

        JLabel icono = new JLabel(new Tema.Icono("huella", 40, Tema.PRIMARIO));
        JLabel titulo = Tema.etiqueta(tituloTexto, Font.BOLD, 18, Tema.TEXTO);
        JLabel texto = Tema.etiqueta("<html><div style='width:330px'>" + explicacion + "</div></html>", Font.PLAIN, 13, Tema.TEXTO_SUAVE);
        JTextField campo = campoCodigo();
        JLabel error = Tema.etiqueta(mensajeError == null ? " " : mensajeError, Font.PLAIN, 12, Tema.PELIGRO);

        Tema.Boton cancelar = new Tema.Boton("Cancelar", Tema.Estilo.SECUNDARIO);
        Tema.Boton aceptar = new Tema.Boton("Verificar", Tema.Estilo.PRIMARIO);
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        botones.setOpaque(false);
        botones.add(cancelar);
        botones.add(aceptar);

        for (JComponent c : new JComponent[]{icono, titulo, texto, campo, error, botones})
            c.setAlignmentX(Component.LEFT_ALIGNMENT);

        cont.add(icono);
        cont.add(Box.createVerticalStrut(14));
        cont.add(titulo);
        cont.add(Box.createVerticalStrut(6));
        cont.add(texto);
        cont.add(Box.createVerticalStrut(16));
        cont.add(campo);
        cont.add(Box.createVerticalStrut(4));
        cont.add(error);
        cont.add(Box.createVerticalStrut(14));
        cont.add(botones);

        Runnable ok = () -> {
            String c = campo.getText().replace(" ", "");
            if (!c.matches("\\d{6}"))
            {
                error.setText("El código tiene 6 dígitos.");
                return;
            }
            resultado[0] = c;
            d.dispose();
        };
        aceptar.addActionListener(e -> ok.run());
        campo.addActionListener(e -> ok.run());
        cancelar.addActionListener(e -> d.dispose());

        d.setContentPane(cont);
        d.pack();
        d.setLocationRelativeTo(padre);
        d.setVisible(true);
        return resultado[0];
    }


    private static JDialog crearDialogo(Component padre, String titulo)
    {
        Window ventana = padre == null ? null : (padre instanceof Window ? (Window) padre : SwingUtilities.getWindowAncestor(padre));
        JDialog d = new JDialog(ventana, titulo, Dialog.ModalityType.APPLICATION_MODAL);
        d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        d.setResizable(false);
        return d;
    }

    private static JTextField campoCodigo()
    {
        JTextField campo = Tema.campoTexto("123 456");
        campo.setFont(new Font(Font.MONOSPACED, Font.BOLD, 22));
        campo.setHorizontalAlignment(SwingConstants.CENTER);
        campo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        campo.setPreferredSize(new Dimension(330, 54));
        return campo;
    }

    private static String agrupar(String s)
    {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++)
        {
            if (i > 0 && i % 4 == 0) sb.append(' ');
            sb.append(s.charAt(i));
        }
        return sb.toString();
    }
}
