import java.io.File;
import java.awt.image.BufferedImage;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Color;
import javax.imageio.ImageIO;

public class CenterLogo {
    public static void main(String[] args) throws Exception {
        String imgPath = "C:\\Users\\stupi\\.gemini\\antigravity\\brain\\2f41191c-75bb-4d16-a26b-a5986b69c543\\media__1783186697333.jpg";
        String drawableDir = "C:\\Users\\stupi\\.gemini\\antigravity\\scratch\\FrostedWidgets\\app\\src\\main\\res\\drawable";
        String mipmapDir = "C:\\Users\\stupi\\.gemini\\antigravity\\scratch\\FrostedWidgets\\app\\src\\main\\res\\mipmap-xxxhdpi";
        new File(drawableDir).mkdirs();
        new File(mipmapDir).mkdirs();

        BufferedImage img = ImageIO.read(new File(imgPath));
        
        int minX = img.getWidth(), minY = img.getHeight(), maxX = 0, maxY = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                int luma = (int)(0.299 * r + 0.587 * g + 0.114 * b);
                if (luma > 20) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        
        BufferedImage cropped = img.getSubimage(minX, minY, maxX - minX + 1, maxY - minY + 1);
        
        int size = 432;
        BufferedImage canvas = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = canvas.createGraphics();
        g2d.setColor(Color.BLACK);
        g2d.fillRect(0, 0, size, size);
        
        int logoMaxSize = 230;
        double ratio = Math.min((double)logoMaxSize / cropped.getWidth(), (double)logoMaxSize / cropped.getHeight());
        int newW = (int)(cropped.getWidth() * ratio);
        int newH = (int)(cropped.getHeight() * ratio);
        
        Image scaled = cropped.getScaledInstance(newW, newH, Image.SCALE_SMOOTH);
        int offsetX = (size - newW) / 2;
        int offsetY = (size - newH) / 2;
        
        g2d.drawImage(scaled, offsetX, offsetY, null);
        g2d.dispose();
        
        ImageIO.write(canvas, "png", new File(drawableDir, "ic_launcher_foreground.png"));
        
        BufferedImage legacy = new BufferedImage(192, 192, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d2 = legacy.createGraphics();
        g2d2.drawImage(canvas.getScaledInstance(192, 192, Image.SCALE_SMOOTH), 0, 0, null);
        g2d2.dispose();
        ImageIO.write(legacy, "png", new File(mipmapDir, "ic_launcher.png"));
        ImageIO.write(legacy, "png", new File(mipmapDir, "ic_launcher_round.png"));
        
        System.out.println("Saved centered icons successfully.");
    }
}
