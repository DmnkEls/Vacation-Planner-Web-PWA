package com.dmnkels.vacationplanner.integrations.bookings;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ScanImageTest {

    /** Seite mit dunklen Balken als Textzeilen, um {@code degrees} gedreht. */
    private static BufferedImage page(int width, int height, double degrees) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.rotate(Math.toRadians(degrees), width / 2.0, height / 2.0);
        g.setColor(Color.BLACK);
        for (int y = height / 4; y < height * 3 / 4; y += 40) {
            g.fillRect(width / 5, y, width * 3 / 5, 12);
        }
        g.dispose();
        return image;
    }

    private static byte[] bytes(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    @Test
    void findetDieSchraeglage() {
        assertThat(ScanImage.skew(page(900, 1200, 6))).isCloseTo(6, within(0.5));
        assertThat(ScanImage.skew(page(900, 1200, -11))).isCloseTo(-11, within(0.5));
        assertThat(ScanImage.skew(page(900, 1200, 0))).isZero();
    }

    @Test
    void ruecktEinSchiefesFotoGerade() throws Exception {
        byte[] prepared = ScanImage.prepared(bytes(page(900, 1200, 7), "png")).orElseThrow();

        assertThat(ScanImage.skew(ImageIO.read(new ByteArrayInputStream(prepared)))).isCloseTo(0, within(0.5));
    }

    @Test
    void rechnetSchattenHeraus() {
        BufferedImage image = page(1000, 1000, 0);
        // von links nach rechts immer dunkler, das Papier fällt von 255 auf 77
        for (int y = 0; y < 1000; y++) {
            for (int x = 0; x < 1000; x++) {
                int v = image.getRaster().getSample(x, y, 0);
                image.getRaster().setSample(x, y, 0, (int) (v * (1 - 0.7 * x / 1000)));
            }
        }

        ScanImage.flatten(image);

        assertThat(image.getRaster().getSample(10, 10, 0)).isGreaterThan(235);
        assertThat(image.getRaster().getSample(990, 10, 0)).isGreaterThan(235);
        assertThat(image.getRaster().getSample(500, 255, 0)).isLessThan(60);
    }

    /** Dasselbe Ergebnis wie die einfache Rechnung über jedes Quadrat, auch an den Rändern. */
    @Test
    void rechnetGenauWieDieLehrbuchfassung() {
        java.util.Random random = new java.util.Random(7);
        for (int[] size : new int[][]{{70, 45}, {20, 90}, {9, 7}}) {
            int w = size[0];
            int h = size[1];
            BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
            int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++) {
                px[i] = random.nextInt(5) == 0 ? random.nextInt(256) : 120 + i % w;
                image.getRaster().getDataBuffer().setElem(i, px[i]);
            }
            double[] mean = averages(px, new double[px.length], w, h);
            double[] paper = averages(px, java.util.Arrays.stream(mean).map(Math::floor).toArray(), w, h);

            ScanImage.flatten(image);

            for (int i = 0; i < px.length; i++) {
                assertThat(image.getRaster().getDataBuffer().getElem(i)).isEqualTo((int) Math.min(255, Math.round(px[i] * 255 / Math.max(8, paper[i]))));
            }
        }
    }

    private static double[] averages(int[] px, double[] atLeast, int w, int h) {
        double[] out = new double[px.length];
        for (int i = 0; i < px.length; i++) {
            long sum = 0;
            int count = 0;
            for (int y = Math.max(0, i / w - 15); y <= Math.min(h - 1, i / w + 15); y++) {
                for (int x = Math.max(0, i % w - 15); x <= Math.min(w - 1, i % w + 15); x++) {
                    if (px[y * w + x] >= atLeast[y * w + x]) {
                        sum += px[y * w + x];
                        count++;
                    }
                }
            }
            out[i] = count == 0 ? 255 : (double) sum / count;
        }
        return out;
    }

    /** Das Backend hat auf dem NAS 768 MB: Weder ein halbgroßes noch ein riesiges Bild darf den Speicher füllen. */
    @Test
    void bleibtBeiJederBildgroesseSparsam() throws Exception {
        byte[] doubled = bytes(page(1990, 1990, 0), "png"); // wird zum Lesen verdoppelt
        byte[] huge = bytes(page(9000, 7000, 0), "png"); // 63 Megapixel
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        ScanImage.prepared(bytes(page(300, 300, 0), "png")); // Klassen laden

        long before = threads.getCurrentThreadAllocatedBytes();
        ScanImage.prepared(doubled);
        long middle = threads.getCurrentThreadAllocatedBytes();
        ScanImage.prepared(ScanImage.upright(huge));
        long after = threads.getCurrentThreadAllocatedBytes();

        assertThat((middle - before) / 1_000_000).as("MB für ein Bild, das verdoppelt wird").isLessThan(150);
        assertThat((after - middle) / 1_000_000).as("MB für 63 Megapixel").isLessThan(150);
        BufferedImage small = ImageIO.read(new ByteArrayInputStream(ScanImage.upright(huge)));
        assertThat(small.getWidth()).isBetween(3000, ScanImage.MAX_SIDE);
    }

    @Test
    void drehtNachDemVermerkImFoto() throws Exception {
        byte[] jpeg = bytes(new BufferedImage(60, 20, BufferedImage.TYPE_BYTE_GRAY), "jpg");
        byte[] exif = {(byte) 0xff, (byte) 0xe1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'I', 'I', 42, 0, 8, 0, 0, 0,
                1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream withExif = new ByteArrayOutputStream();
        withExif.write(jpeg, 0, 2);
        withExif.write(exif);
        withExif.write(jpeg, 2, jpeg.length - 2);

        assertThat(ScanImage.orientation(withExif.toByteArray())).isEqualTo(6);
        BufferedImage upright = ImageIO.read(new ByteArrayInputStream(ScanImage.upright(withExif.toByteArray())));
        assertThat(upright.getWidth()).isEqualTo(20);
        assertThat(upright.getHeight()).isEqualTo(60);
        assertThat(ScanImage.orientation(jpeg)).isEqualTo(1);
        assertThat(ScanImage.upright(jpeg)).isSameAs(jpeg);
    }

    @Test
    void unbekannteBilderBleibenUnberuehrt() {
        byte[] kaputt = {1, 2, 3};
        assertThat(ScanImage.upright(kaputt)).isSameAs(kaputt);
        assertThat(ScanImage.prepared(kaputt)).isEmpty();
    }
}
