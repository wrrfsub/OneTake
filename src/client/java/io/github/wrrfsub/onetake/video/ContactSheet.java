package io.github.wrrfsub.onetake.video;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Puts several small pictures into one JPEG, row by row. */
public final class ContactSheet {
	private static final int CELL_WIDTH = 640;
	private static final int GAP = 6;
	private static final float QUALITY = 0.8F;

	private ContactSheet() {
	}

	public static int columns(int pictures) {
		return (int) Math.ceil(Math.sqrt(pictures));
	}

	public static byte[] jpeg(List<BufferedImage> pictures) {
		int columns = columns(pictures.size());
		int rows = Math.ceilDiv(pictures.size(), columns);
		int cellWidth = pictures.getFirst().getWidth();
		int cellHeight = pictures.getFirst().getHeight();
		BufferedImage sheet = new BufferedImage(
				columns * (cellWidth + GAP) - GAP, rows * (cellHeight + GAP) - GAP, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = sheet.createGraphics();

		for (int i = 0; i < pictures.size(); i++) {
			graphics.drawImage(pictures.get(i), i % columns * (cellWidth + GAP), i / columns * (cellHeight + GAP), null);
		}

		graphics.dispose();
		return encode(sheet);
	}

	/** Averages blocks of RGBA pixels to a picture that is at most {@value #CELL_WIDTH} pixels wide. */
	public static BufferedImage shrink(ByteBuffer pixels, int width, int height) {
		int factor = Math.max(1, Math.ceilDiv(width, CELL_WIDTH));
		BufferedImage picture = new BufferedImage(width / factor, height / factor, BufferedImage.TYPE_INT_RGB);

		for (int y = 0; y < picture.getHeight(); y++) {
			for (int x = 0; x < picture.getWidth(); x++) {
				picture.setRGB(x, y, average(pixels, width, x * factor, y * factor, factor));
			}
		}

		return picture;
	}

	private static int average(ByteBuffer pixels, int width, int left, int top, int size) {
		int red = 0;
		int green = 0;
		int blue = 0;

		for (int y = top; y < top + size; y++) {
			for (int x = left; x < left + size; x++) {
				int index = (y * width + x) * 4;
				red += pixels.get(index) & 0xFF;
				green += pixels.get(index + 1) & 0xFF;
				blue += pixels.get(index + 2) & 0xFF;
			}
		}

		int count = size * size;
		return red / count << 16 | green / count << 8 | blue / count;
	}

	private static byte[] encode(BufferedImage picture) {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
			ImageWriteParam options = writer.getDefaultWriteParam();
			options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			options.setCompressionQuality(QUALITY);
			writer.setOutput(output);
			writer.write(null, new IIOImage(picture, null, null), options);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			writer.dispose();
		}

		return bytes.toByteArray();
	}
}
