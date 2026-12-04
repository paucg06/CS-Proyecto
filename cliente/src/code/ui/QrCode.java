package ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class QrCode
{
    private static final int VERSION_MAX = 15;
    private static final int[] ECC_POR_BLOQUE = {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24};
    private static final int[] NUM_BLOQUES    = {-1,  1,  1,  1,  2,  2,  4,  4,  4,  5,  5,  5,  8,  9,  9, 10};

    private final int version;
    private final int size;
    private final boolean[][] modulos;
    private final boolean[][] esFuncion;

    private QrCode(int version)
    {
        this.version = version;
        this.size = version * 4 + 17;
        this.modulos = new boolean[size][size];
        this.esFuncion = new boolean[size][size];
    }

    public int getSize() { return size; }
    public boolean get(int x, int y) { return modulos[y][x]; }

    public static QrCode codificar(String texto)
    {
        byte[] datos = texto.getBytes(StandardCharsets.UTF_8);
        int version = 1;
        for (; version <= VERSION_MAX; version++)
        {
            int bitsCuenta = version <= 9 ? 8 : 16;
            if (4 + bitsCuenta + datos.length * 8 <= capacidadDatos(version) * 8) break;
        }
        if (version > VERSION_MAX)
            throw new IllegalArgumentException("Texto demasiado largo para el codigo QR");

        List<Boolean> bits = new ArrayList<>();
        anyadirBits(bits, 0b0100, 4);
        anyadirBits(bits, datos.length, version <= 9 ? 8 : 16);
        for (byte b : datos) anyadirBits(bits, b & 0xFF, 8);
        int capacidadBits = capacidadDatos(version) * 8;
        anyadirBits(bits, 0, Math.min(4, capacidadBits - bits.size()));
        anyadirBits(bits, 0, (8 - bits.size() % 8) % 8);
        for (int relleno = 0xEC; bits.size() < capacidadBits; relleno ^= 0xEC ^ 0x11)
            anyadirBits(bits, relleno, 8);

        byte[] codewords = new byte[bits.size() / 8];
        for (int i = 0; i < bits.size(); i++)
            if (bits.get(i)) codewords[i >>> 3] |= (byte) (1 << (7 - (i & 7)));

        QrCode qr = new QrCode(version);
        qr.dibujarPatrones();
        qr.dibujarCodewords(qr.anyadirEccEIntercalar(codewords));

        int mejor = 0;
        int menor = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++)
        {
            qr.aplicarMascara(m);
            qr.dibujarFormato(m);
            int p = qr.penalizacion();
            if (p < menor) { menor = p; mejor = m; }
            qr.aplicarMascara(m);
        }
        qr.aplicarMascara(mejor);
        qr.dibujarFormato(mejor);
        return qr;
    }

    public BufferedImage aImagen(int escala, Color oscuro, Color claro)
    {
        int borde = 4;
        int lado = (size + borde * 2) * escala;
        BufferedImage img = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(claro);
        g.fillRect(0, 0, lado, lado);
        g.setColor(oscuro);
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                if (modulos[y][x]) g.fillRect((x + borde) * escala, (y + borde) * escala, escala, escala);
        g.dispose();
        return img;
    }


    private static int modulosDatos(int ver)
    {
        int result = (16 * ver + 128) * ver + 64;
        if (ver >= 2)
        {
            int numAlign = ver / 7 + 2;
            result -= (25 * numAlign - 10) * numAlign - 55;
            if (ver >= 7) result -= 36;
        }
        return result;
    }

    private static int capacidadDatos(int ver)
    {
        return modulosDatos(ver) / 8 - ECC_POR_BLOQUE[ver] * NUM_BLOQUES[ver];
    }

    private static void anyadirBits(List<Boolean> bits, int valor, int n)
    {
        for (int i = n - 1; i >= 0; i--) bits.add(((valor >>> i) & 1) != 0);
    }


    private void set(int x, int y, boolean oscuro)
    {
        modulos[y][x] = oscuro;
        esFuncion[y][x] = true;
    }

    private void dibujarPatrones()
    {
        for (int i = 0; i < size; i++)
        {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        dibujarBuscador(3, 3);
        dibujarBuscador(size - 4, 3);
        dibujarBuscador(3, size - 4);

        int[] pos = posicionesAlineacion();
        int n = pos.length;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++)
                if (!(i == 0 && j == 0 || i == 0 && j == n - 1 || i == n - 1 && j == 0))
                    dibujarAlineacion(pos[i], pos[j]);

        dibujarFormato(0);
        dibujarVersion();
    }

    private void dibujarBuscador(int x, int y)
    {
        for (int dy = -4; dy <= 4; dy++)
            for (int dx = -4; dx <= 4; dx++)
            {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                int xx = x + dx, yy = y + dy;
                if (xx >= 0 && xx < size && yy >= 0 && yy < size)
                    set(xx, yy, dist != 2 && dist != 4);
            }
    }

    private void dibujarAlineacion(int x, int y)
    {
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++)
                set(x + dx, y + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
    }

    private int[] posicionesAlineacion()
    {
        if (version == 1) return new int[0];
        int numAlign = version / 7 + 2;
        int paso = (version * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2) * 2;
        int[] result = new int[numAlign];
        result[0] = 6;
        for (int i = numAlign - 1, p = size - 7; i >= 1; i--, p -= paso)
            result[i] = p;
        return result;
    }

    private void dibujarFormato(int mascara)
    {
        int datos = (0 << 3) | mascara;
        int rem = datos;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (datos << 10 | rem) ^ 0x5412;

        for (int i = 0; i <= 5; i++) set(8, i, bit(bits, i));
        set(8, 7, bit(bits, 6));
        set(8, 8, bit(bits, 7));
        set(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(14 - i, 8, bit(bits, i));

        for (int i = 0; i < 8; i++) set(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(8, size - 15 + i, bit(bits, i));
        set(8, size - 8, true);
    }

    private void dibujarVersion()
    {
        if (version < 7) return;
        int rem = version;
        for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
        int bits = version << 12 | rem;
        for (int i = 0; i < 18; i++)
        {
            boolean b = bit(bits, i);
            int a = size - 11 + i % 3, c = i / 3;
            set(a, c, b);
            set(c, a, b);
        }
    }

    private static boolean bit(int x, int i) { return ((x >>> i) & 1) != 0; }


    private byte[] anyadirEccEIntercalar(byte[] datos)
    {
        int numBloques = NUM_BLOQUES[version];
        int eccLen = ECC_POR_BLOQUE[version];
        int totalCodewords = modulosDatos(version) / 8;
        int numCortos = numBloques - totalCodewords % numBloques;
        int largoCorto = totalCodewords / numBloques;

        byte[][] bloques = new byte[numBloques][];
        byte[] divisor = divisorRS(eccLen);
        for (int i = 0, k = 0; i < numBloques; i++)
        {
            int datLen = largoCorto - eccLen + (i < numCortos ? 0 : 1);
            byte[] dat = Arrays.copyOfRange(datos, k, k + datLen);
            k += datLen;
            byte[] bloque = Arrays.copyOf(dat, largoCorto + 1);
            byte[] ecc = restoRS(dat, divisor);
            System.arraycopy(ecc, 0, bloque, bloque.length - eccLen, eccLen);
            bloques[i] = bloque;
        }

        byte[] result = new byte[totalCodewords];
        int n = 0;
        for (int i = 0; i < bloques[0].length; i++)
            for (int j = 0; j < bloques.length; j++)
                if (i != largoCorto - eccLen || j >= numCortos)
                    result[n++] = bloques[j][i];
        return result;
    }

    private static byte[] divisorRS(int grado)
    {
        byte[] result = new byte[grado];
        result[grado - 1] = 1;
        int raiz = 1;
        for (int i = 0; i < grado; i++)
        {
            for (int j = 0; j < grado; j++)
            {
                result[j] = (byte) multiplicar(result[j] & 0xFF, raiz);
                if (j + 1 < grado) result[j] ^= result[j + 1];
            }
            raiz = multiplicar(raiz, 0x02);
        }
        return result;
    }

    private static byte[] restoRS(byte[] datos, byte[] divisor)
    {
        byte[] result = new byte[divisor.length];
        for (byte b : datos)
        {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++)
                result[i] ^= (byte) multiplicar(divisor[i] & 0xFF, factor);
        }
        return result;
    }

    private static int multiplicar(int x, int y)
    {
        int z = 0;
        for (int i = 7; i >= 0; i--)
        {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }


    private void dibujarCodewords(byte[] datos)
    {
        int i = 0;
        for (int derecha = size - 1; derecha >= 1; derecha -= 2)
        {
            if (derecha == 6) derecha = 5;
            for (int vert = 0; vert < size; vert++)
            {
                for (int j = 0; j < 2; j++)
                {
                    int x = derecha - j;
                    boolean haciaArriba = ((derecha + 1) & 2) == 0;
                    int y = haciaArriba ? size - 1 - vert : vert;
                    if (!esFuncion[y][x] && i < datos.length * 8)
                    {
                        modulos[y][x] = bit(datos[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
            }
        }
    }

    private void aplicarMascara(int m)
    {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
            {
                boolean inv;
                switch (m)
                {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                modulos[y][x] ^= inv && !esFuncion[y][x];
            }
    }

    private int penalizacion()
    {
        int p = 0, oscuros = 0;
        for (int y = 0; y < size; y++)
        {
            int rachaF = 1, rachaC = 1;
            for (int x = 0; x < size; x++)
            {
                if (modulos[y][x]) oscuros++;
                if (x > 0)
                {
                    if (modulos[y][x] == modulos[y][x - 1]) { rachaF++; if (rachaF == 5) p += 3; else if (rachaF > 5) p++; }
                    else rachaF = 1;
                    if (modulos[x][y] == modulos[x - 1][y]) { rachaC++; if (rachaC == 5) p += 3; else if (rachaC > 5) p++; }
                    else rachaC = 1;
                }
                if (x > 0 && y > 0)
                {
                    boolean c = modulos[y][x];
                    if (c == modulos[y - 1][x] && c == modulos[y][x - 1] && c == modulos[y - 1][x - 1]) p += 3;
                }
            }
        }
        int total = size * size;
        int k = (Math.abs(oscuros * 20 - total * 10) + total - 1) / total - 1;
        return p + Math.max(0, k) * 10;
    }
}
