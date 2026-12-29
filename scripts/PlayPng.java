import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Package opaque emulator captures as 24-bit PNG and the launcher artwork as RGBA. */
class PlayPng {
    public static void main(String[] args) throws IOException {
        var source = Path.of(args[0]);
        var target = Files.createDirectories(Path.of(args[1]));
        export(source, target, "icono", "icono", 512, 512, true);
        export(source, target, "grafico", "grafico", 1024, 500, false);
        for (int i = 2; i < args.length; i++) {
            export(source, target, args[i], "%02d-%s".formatted(i - 1, args[i].replace("diseno-", "")),
                    1080, 1920, false);
        }
    }

    private static void export(Path src, Path dir, String name, String output, int w, int h, boolean alpha)
            throws IOException {
        var input = ImageIO.read(src.resolve(name + ".png").toFile());
        if (input == null || input.getWidth() != w || input.getHeight() != h)
            throw new IOException("Dimensiones inesperadas en " + name);
        var pixels = input.getRGB(0, 0, w, h, null, 0, w);
        var png = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        png.setRGB(0, 0, w, h, pixels, 0, w);
        var file = dir.resolve(output + ".png");
        if (!ImageIO.write(png, "png", file.toFile())) throw new IOException("PNG no disponible");
        var result = ImageIO.read(file.toFile());
        if (!java.util.Arrays.equals(pixels, result.getRGB(0, 0, w, h, null, 0, w))
                || result.getColorModel().hasAlpha() != alpha
                || Files.size(file) > (alpha ? 1024 * 1024 : 8 * 1024 * 1024))
            throw new IOException("Revisar canales, píxeles o tamaño en " + file);
        System.out.println(file + " " + w + "x" + h + " " + result.getColorModel().getPixelSize() + " bits");
    }
}
