package com.dmnkels.vacationplanner.integrations.bookings;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Optional;

/**
 * Fotos und Scans für die Texterkennung aufbereiten. Tesseract erwartet eine gerade, gleichmäßig helle Seite; ein Foto
 * vom Tisch ist schief, auf einer Seite dunkel und trägt seine Drehung nur als Vermerk in der Datei.
 */
final class ScanImage {

    private static final int LONG_SIDE = 3000;
    private static final int SMALL = 2000;
    /** So groß darf ein Bild an Tesseract gehen; ein übliches Handyfoto hat 4000 bis 4100 Punkte. */
    static final int MAX_SIDE = 4500;
    private static final double MAX_ANGLE = 20;

    private ScanImage() {
    }

    /** Bild lesen, sehr große gleich verkleinert: Ein Foto mit 50 Megapixeln bräuchte sonst 150 MB. {@code null}, wenn Java das Format nicht kennt. */
    static BufferedImage read(byte[] image) throws IOException {
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(image))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int step = Math.max(1, Math.max(reader.getWidth(0), reader.getHeight(0)) / LONG_SIDE);
                ImageReadParam every = reader.getDefaultReadParam();
                every.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, every);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Lange Seite in Punkten, ohne das Bild zu entpacken; 0, wenn Java das Format nicht kennt. */
    private static int longSide(byte[] image) throws IOException {
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(image))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return 0;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return Math.max(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    /** Die im Foto vermerkte Drehung (EXIF) anwenden und Riesenbilder verkleinern; sonst bleibt das Bild, wie es ist. */
    static byte[] upright(byte[] image) {
        int turns = switch (orientation(image)) {
            case 3 -> 2;
            case 6 -> 1;
            case 8 -> 3;
            default -> 0;
        };
        try {
            if (turns == 0 && longSide(image) <= MAX_SIDE) {
                return image;
            }
            BufferedImage in = read(image);
            if (in == null) {
                return image;
            }
            BufferedImage out = turns == 0 ? in : quarterTurns(in, turns);
            int longSide = Math.max(out.getWidth(), out.getHeight());
            return png(longSide > MAX_SIDE ? scaled(out, (double) MAX_SIDE / longSide) : out);
        } catch (IOException | RuntimeException e) {
            return image;
        }
    }

    /** Grau, gleichmäßig ausgeleuchtet, groß genug und gerade; leer, wenn Java das Bildformat nicht lesen kann. */
    static Optional<byte[]> prepared(byte[] image) {
        try {
            BufferedImage in = read(image);
            if (in == null) {
                return Optional.empty();
            }
            int longSide = Math.max(in.getWidth(), in.getHeight());
            double scale = longSide > LONG_SIDE ? (double) LONG_SIDE / longSide : longSide < SMALL ? 2 : 1;
            BufferedImage gray = scaled(in, scale);
            flatten(gray);
            return Optional.of(png(rotated(gray, -skew(gray))));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Vermerk 1 bis 8 aus den EXIF-Daten eines JPEG; 1 heißt „richtig herum“ und gilt auch, wenn nichts vermerkt ist. */
    static int orientation(byte[] b) {
        try {
            if ((b[0] & 0xff) != 0xff || (b[1] & 0xff) != 0xd8) {
                return 1;
            }
            int p = 2;
            while ((b[p] & 0xff) == 0xff && (b[p + 1] & 0xff) != 0xda) {
                int length = number(b, p + 2, 2, false);
                if ((b[p + 1] & 0xff) == 0xe1 && new String(b, p + 4, 4, StandardCharsets.ISO_8859_1).equals("Exif")) {
                    int tiff = p + 10;
                    boolean little = b[tiff] == 'I';
                    int entries = tiff + number(b, tiff + 4, 4, little);
                    for (int i = 0; i < number(b, entries, 2, little); i++) {
                        int entry = entries + 2 + i * 12;
                        if (number(b, entry, 2, little) == 0x0112) {
                            return number(b, entry + 8, 2, little);
                        }
                    }
                }
                p += 2 + length;
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            // abgeschnittene oder ungewöhnliche Datei: ohne Vermerk behandeln
        }
        return 1;
    }

    private static int number(byte[] b, int at, int bytes, boolean little) {
        int value = 0;
        for (int i = 0; i < bytes; i++) {
            value = value << 8 | b[at + (little ? bytes - 1 - i : i)] & 0xff;
        }
        return value;
    }

    private static BufferedImage quarterTurns(BufferedImage in, int turns) {
        boolean swap = turns % 2 == 1;
        BufferedImage out = new BufferedImage(swap ? in.getHeight() : in.getWidth(), swap ? in.getWidth() : in.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.translate(out.getWidth() / 2.0, out.getHeight() / 2.0);
        g.rotate(Math.PI / 2 * turns);
        g.drawImage(in, AffineTransform.getTranslateInstance(-in.getWidth() / 2.0, -in.getHeight() / 2.0), null);
        g.dispose();
        return out;
    }

    private static BufferedImage scaled(BufferedImage in, double scale) {
        BufferedImage out = canvas((int) Math.round(in.getWidth() * scale), (int) Math.round(in.getHeight() * scale));
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(in, 0, 0, out.getWidth(), out.getHeight(), Color.WHITE, null);
        g.dispose();
        return out;
    }

    private static BufferedImage canvas(int width, int height) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return out;
    }

    /**
     * Schatten herausrechnen: Jeder Punkt wird durch die Helligkeit des Papiers um ihn herum geteilt. Das Papier ist der
     * Durchschnitt der Punkte, die heller sind als ihre Umgebung im Mittel – so zählt die Schrift nicht mit.
     */
    static void flatten(BufferedImage gray) {
        int w = gray.getWidth();
        int h = gray.getHeight();
        byte[] px = ((java.awt.image.DataBufferByte) gray.getRaster().getDataBuffer()).getData();
        int r = Math.max(15, Math.max(w, h) / 50);
        byte[] mean = new byte[px.length];
        around(px, null, w, h, r, (i, average) -> mean[i] = (byte) average);
        byte[] out = new byte[px.length];
        around(px, mean, w, h, r, (i, paper) -> out[i] = (byte) Math.min(255, Math.round((px[i] & 0xff) * 255 / Math.max(8, paper))));
        System.arraycopy(out, 0, px, 0, px.length);
    }

    @FunctionalInterface
    private interface Pixel {
        void at(int i, double average);
    }

    /**
     * Mittlere Helligkeit im Quadrat um jeden Punkt; mit {@code atLeast} zählen nur Punkte ab dem Wert dort. Behält nur eine
     * Summe je Spalte: Das NAS hat für das ganze Backend 768 MB, Summen über das ganze Bild brauchten bis zu 500 davon.
     */
    private static void around(byte[] px, byte[] atLeast, int w, int h, int r, Pixel pixel) {
        int[] sum = new int[w];
        int[] count = new int[w];
        for (int y = 0; y < Math.min(r, h); y++) {
            row(px, atLeast, w, y, 1, sum, count);
        }
        for (int y = 0; y < h; y++) {
            if (y + r < h) {
                row(px, atLeast, w, y + r, 1, sum, count);
            }
            if (y - r > 0) {
                row(px, atLeast, w, y - r - 1, -1, sum, count);
            }
            long value = 0;
            int n = 0;
            for (int x = -r; x < w; x++) {
                if (x + r < w) {
                    value += sum[x + r];
                    n += count[x + r];
                }
                if (x - r > 0) {
                    value -= sum[x - r - 1];
                    n -= count[x - r - 1];
                }
                if (x >= 0) {
                    pixel.at(y * w + x, n == 0 ? 255 : (double) value / n);
                }
            }
        }
    }

    private static void row(byte[] px, byte[] atLeast, int w, int y, int sign, int[] sum, int[] count) {
        for (int x = 0, i = y * w; x < w; x++, i++) {
            int v = px[i] & 0xff;
            if (atLeast == null || v >= (atLeast[i] & 0xff)) {
                sum[x] += sign * v;
                count[x] += sign;
            }
        }
    }

    /**
     * Schräglage der Zeilen in Grad. Beim richtigen Winkel fallen die dunklen Punkte auf wenige Zeilen zusammen, die
     * Summe der Quadrate je Zeile ist dann am größten.
     */
    static double skew(BufferedImage gray) {
        double shrink = Math.min(1, 1000.0 / Math.max(gray.getWidth(), gray.getHeight()));
        BufferedImage small = scaled(gray, shrink);
        int w = small.getWidth();
        int h = small.getHeight();
        byte[] px = ((java.awt.image.DataBufferByte) small.getRaster().getDataBuffer()).getData();
        int[] dark = java.util.stream.IntStream.range(0, px.length).filter(i -> (px[i] & 0xff) < 190).toArray();
        if (dark.length < 200) {
            return 0;
        }
        double best = 0;
        double bestScore = -1;
        for (double step : new double[]{1, 0.2}) {
            double from = step == 1 ? -MAX_ANGLE : best - 1;
            double to = step == 1 ? MAX_ANGLE : best + 1;
            for (double angle = from; angle <= to + 1e-9; angle += step) {
                double score = sharpness(dark, w, h, angle);
                if (score > bestScore) {
                    bestScore = score;
                    best = angle;
                }
            }
        }
        // kleine Unterschiede sind Rauschen: ohne klaren Gewinn bleibt das Bild gerade
        return bestScore > sharpness(dark, w, h, 0) * 1.05 ? best : 0;
    }

    private static double sharpness(int[] dark, int w, int h, double angle) {
        double sin = Math.sin(Math.toRadians(angle));
        double cos = Math.cos(Math.toRadians(angle));
        int[] rows = new int[w + h + 4];
        for (int i : dark) {
            rows[(int) (i / w * cos - i % w * sin + w * Math.abs(sin)) % rows.length]++;
        }
        double score = 0;
        for (int row : rows) {
            score += (double) row * row;
        }
        return score;
    }

    private static BufferedImage rotated(BufferedImage in, double degrees) {
        if (Math.abs(degrees) < 0.3) {
            return in;
        }
        double rad = Math.toRadians(degrees);
        int w = (int) Math.ceil(in.getWidth() * Math.abs(Math.cos(rad)) + in.getHeight() * Math.abs(Math.sin(rad)));
        int h = (int) Math.ceil(in.getHeight() * Math.abs(Math.cos(rad)) + in.getWidth() * Math.abs(Math.sin(rad)));
        BufferedImage out = canvas(w, h);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.translate(w / 2.0, h / 2.0);
        g.rotate(rad);
        g.drawImage(in, AffineTransform.getTranslateInstance(-in.getWidth() / 2.0, -in.getHeight() / 2.0), null);
        g.dispose();
        return out;
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
