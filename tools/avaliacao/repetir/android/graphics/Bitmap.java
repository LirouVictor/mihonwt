package android.graphics;

/** Holds a page's pixels off Android, with only what finding text uses. */
public class Bitmap {
    private final int[] pixels;
    private final int width;
    private final int height;

    public Bitmap(int[] pixels, int width, int height) {
        this.pixels = pixels;
        this.width = width;
        this.height = height;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void recycle() {}

    public int getPixel(int x, int y) {
        return pixels[y * width + x];
    }

    public void getPixels(int[] target, int offset, int stride, int x, int y, int columns, int rows) {
        for (int row = 0; row < rows; row++) {
            System.arraycopy(pixels, (y + row) * width + x, target, offset + row * stride, columns);
        }
    }

    public static Bitmap createBitmap(Bitmap source, int x, int y, int width, int height) {
        int[] cut = new int[width * height];
        source.getPixels(cut, 0, width, x, y, width, height);
        return new Bitmap(cut, width, height);
    }

    public static Bitmap createScaledBitmap(Bitmap source, int width, int height, boolean filter) {
        int[] scaled = new int[width * height];
        for (int y = 0; y < height; y++) {
            double fromY = clamp((y + 0.5) * source.height / height - 0.5, source.height - 1);
            for (int x = 0; x < width; x++) {
                double fromX = clamp((x + 0.5) * source.width / width - 0.5, source.width - 1);
                scaled[y * width + x] = source.between(fromX, fromY);
            }
        }
        return new Bitmap(scaled, width, height);
    }

    private static double clamp(double value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    /** The colour at a point between pixels, mixed from the four around it. */
    private int between(double x, double y) {
        int left = (int) x;
        int top = (int) y;
        int right = Math.min(left + 1, width - 1);
        int bottom = Math.min(top + 1, height - 1);
        double shareX = x - left;
        double shareY = y - top;
        int color = 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) {
            double upper = channel(left, top, shift) * (1 - shareX) + channel(right, top, shift) * shareX;
            double lower = channel(left, bottom, shift) * (1 - shareX) + channel(right, bottom, shift) * shareX;
            color |= (int) Math.round(upper * (1 - shareY) + lower * shareY) << shift;
        }
        return color;
    }

    private int channel(int x, int y, int shift) {
        return pixels[y * width + x] >> shift & 0xFF;
    }
}
