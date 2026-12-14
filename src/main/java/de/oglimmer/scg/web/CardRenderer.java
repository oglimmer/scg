package de.oglimmer.scg.web;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.imageio.ImageIO;

import de.oglimmer.scg.core.Card;

/**
 * Draws a card: the frame, the card's photo (from the private card set, if there is one), number, name and rule text.
 * The text comes from the theme, so it is never baked into an image.
 */
public class CardRenderer {

	// regions on card-frame.png (600x900)
	private static final Rectangle ART = new Rectangle(46, 117, 508, 432);
	private static final Rectangle TITLE = new Rectangle(160, 40, 380, 46);
	private static final Rectangle TEXT = new Rectangle(72, 612, 456, 240);
	private static final int BADGE_X = 81;
	private static final int BADGE_Y = 74;
	private static final int BADGE_OUTER_RADIUS = 64;

	private static final Color GLOW = new Color(90, 220, 255);
	private static final Color TEXT_COLOR = new Color(225, 235, 242);

	private static final Map<Integer, BufferedImage> CACHE = new ConcurrentHashMap<>();

	private static final Font NAME_FONT = font("dm-sans-600.ttf");
	private static final Font TEXT_FONT = font("dm-sans-400.ttf");
	private static final Font NUMBER_FONT = font("dm-sans-600.ttf");

	public static BufferedImage render(Card card) {
		return CACHE.computeIfAbsent(card.getNo(), no -> draw(card));
	}

	public static byte[] png(Card card) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(render(card), "png", out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static BufferedImage draw(Card card) {
		BufferedImage frame = read(CardRenderer.class.getResourceAsStream("/card-frame.png"));
		BufferedImage img = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(frame, 0, 0, null);

		BufferedImage photo = photo(card.getNo());
		if (photo != null) {
			drawCover(g, photo, ART);
			// the badge overlaps the picture window a little: put it back on top
			Graphics2D badge = (Graphics2D) g.create();
			badge.clip(new Ellipse2D.Float(BADGE_X - BADGE_OUTER_RADIUS, BADGE_Y - BADGE_OUTER_RADIUS,
					2 * BADGE_OUTER_RADIUS, 2 * BADGE_OUTER_RADIUS));
			badge.drawImage(frame, 0, 0, null);
			badge.dispose();
		} else {
			drawBigNumber(g, card.getNo());
		}
		drawNumber(g, card.getNo());
		drawCentered(g, card.getName(), TITLE, NAME_FONT, 34f, Color.WHITE);
		drawWrapped(g, card.getDescription(), TEXT, TEXT_FONT, 34f);
		g.dispose();
		return img;
	}

	/** The photo inside the white border of the old private card image, or null if there is none. */
	static BufferedImage photo(int no) {
		Path file = ScgProperties.INSTANCE.cardFile("src/main/webapp/images/card" + no + ".png");
		if (file == null) {
			return null;
		}
		try (InputStream in = Files.newInputStream(file)) {
			BufferedImage old = read(in);
			// the border position differs per card: find the white lines through the middle
			int midY = old.getHeight() * 170 / 400;
			int midX = old.getWidth() / 2;
			int left = first(old, 0, old.getWidth() / 4, x -> isWhite(old, x, midY));
			int right = last(old, old.getWidth() * 3 / 4, old.getWidth() - 1, x -> isWhite(old, x, midY));
			int top = first(old, old.getHeight() / 10, old.getHeight() / 5, y -> isWhite(old, midX, y));
			int bottom = last(old, old.getHeight() * 3 / 5, old.getHeight() * 72 / 100, y -> isWhite(old, midX, y));
			if (bottom < 0) {
				// some cards have no line below the photo: it ends where the text box starts
				bottom = first(old, old.getHeight() * 72 / 100, old.getHeight() * 4 / 5, y -> isWhite(old, midX, y));
			}
			if (left < 0 || right < 0 || top < 0 || bottom < 0) {
				return null;
			}
			int inset = 2; // skip the white line itself
			return cutOutOldBadge(old, left + inset, top + inset, right - inset, bottom - inset);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * Picks the biggest part of the photo with the shape of the picture window that the old number circle (top left
	 * corner) does not cover: either below the circle or right of it.
	 */
	private static BufferedImage cutOutOldBadge(BufferedImage old, int left, int top, int right, int bottom) {
		int badgeRight = old.getWidth() * 104 / 320;
		int badgeBottom = old.getHeight() * 104 / 400;
		Rectangle below = fit(left, Math.max(top, badgeBottom), right, bottom);
		Rectangle rightOf = fit(Math.max(left, badgeRight), top, right, bottom);
		Rectangle best = below.width * below.height >= rightOf.width * rightOf.height ? below : rightOf;
		return old.getSubimage(best.x, best.y, best.width, best.height);
	}

	/** The biggest centered rectangle with the picture window's shape inside the given area */
	private static Rectangle fit(int left, int top, int right, int bottom) {
		double aspect = ART.getWidth() / ART.getHeight();
		int w = right - left;
		int h = bottom - top;
		if (w > h * aspect) {
			w = (int) (h * aspect);
		} else {
			h = (int) (w / aspect);
		}
		return new Rectangle(left + (right - left - w) / 2, top + (bottom - top - h) / 2, w, h);
	}

	private static boolean isWhite(BufferedImage img, int x, int y) {
		Color c = new Color(img.getRGB(x, y));
		return c.getRed() > 225 && c.getGreen() > 225 && c.getBlue() > 225;
	}

	private static int first(BufferedImage img, int from, int to, java.util.function.IntPredicate hit) {
		for (int i = from; i <= to; i++) {
			if (hit.test(i)) {
				return i;
			}
		}
		return -1;
	}

	private static int last(BufferedImage img, int from, int to, java.util.function.IntPredicate hit) {
		for (int i = to; i >= from; i--) {
			if (hit.test(i)) {
				return i;
			}
		}
		return -1;
	}

	/** Scales the photo to fill the area and cuts off what is too much, like CSS object-fit: cover. */
	private static void drawCover(Graphics2D g, BufferedImage photo, Rectangle area) {
		double scale = Math.max(area.getWidth() / photo.getWidth(), area.getHeight() / photo.getHeight());
		int w = (int) Math.ceil(photo.getWidth() * scale);
		int h = (int) Math.ceil(photo.getHeight() * scale);
		Graphics2D clip = (Graphics2D) g.create();
		clip.clip(new RoundRectangle2D.Float(area.x, area.y, area.width, area.height, 14, 14));
		clip.drawImage(photo, area.x - (w - area.width) / 2, area.y - (h - area.height) / 2, w, h, null);
		// soft dark edge so the photo sits inside the frame
		clip.setPaint(new GradientPaint(0, area.y + area.height - 60, new Color(0, 0, 0, 0), 0, area.y + area.height,
				new Color(0, 0, 0, 140)));
		clip.fill(area);
		clip.dispose();
	}

	/** No photo (generic cards): a large glowing number fills the picture window. */
	private static void drawBigNumber(Graphics2D g, int no) {
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.85f));
		drawGlowText(g2, Integer.toString(no), NUMBER_FONT.deriveFont(260f), ART.x + ART.width / 2,
				ART.y + ART.height / 2);
		g2.dispose();
	}

	private static void drawNumber(Graphics2D g, int no) {
		drawGlowText(g, Integer.toString(no), NUMBER_FONT.deriveFont(58f), BADGE_X, BADGE_Y);
	}

	/** Text centered on (cx, cy) by the real shape of its glyphs, with a cyan glow behind it. */
	private static void drawGlowText(Graphics2D g, String text, Font font, int cx, int cy) {
		g.setFont(font);
		Rectangle2D shape = font.createGlyphVector(g.getFontRenderContext(), text).getVisualBounds();
		int x = (int) Math.round(cx - shape.getCenterX());
		int y = (int) Math.round(cy - shape.getCenterY());
		for (int r = 6; r >= 1; r--) {
			g.setColor(new Color(GLOW.getRed(), GLOW.getGreen(), GLOW.getBlue(), 18));
			for (int dx = -r; dx <= r; dx += r) {
				for (int dy = -r; dy <= r; dy += r) {
					g.drawString(text, x + dx, y + dy);
				}
			}
		}
		g.setColor(Color.WHITE);
		g.drawString(text, x, y);
	}

	/** One line, centered, made smaller until it fits. */
	private static void drawCentered(Graphics2D g, String text, Rectangle area, Font base, float size, Color color) {
		Font font = base.deriveFont(size);
		while (g.getFontMetrics(font).stringWidth(text) > area.width && font.getSize2D() > 12) {
			font = font.deriveFont(font.getSize2D() - 1);
		}
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		g.setColor(color);
		g.drawString(text, area.x + (area.width - fm.stringWidth(text)) / 2,
				area.y + (area.height + fm.getAscent() - fm.getDescent()) / 2);
	}

	/** Word-wrapped and centered; the font gets smaller until all lines fit. */
	private static void drawWrapped(Graphics2D g, String text, Rectangle area, Font base, float size) {
		Font font = base.deriveFont(size);
		List<String> lines = wrap(g.getFontMetrics(font), text, area.width);
		while (lines.size() * g.getFontMetrics(font).getHeight() > area.height && font.getSize2D() > 12) {
			font = font.deriveFont(font.getSize2D() - 1);
			lines = wrap(g.getFontMetrics(font), text, area.width);
		}
		g.setFont(font);
		g.setColor(TEXT_COLOR);
		FontMetrics fm = g.getFontMetrics();
		int y = area.y + (area.height - lines.size() * fm.getHeight()) / 2 + fm.getAscent();
		for (String line : lines) {
			g.drawString(line, area.x + (area.width - fm.stringWidth(line)) / 2, y);
			y += fm.getHeight();
		}
	}

	private static List<String> wrap(FontMetrics fm, String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			if (!line.isEmpty() && fm.stringWidth(line + " " + word) > width) {
				lines.add(line.toString());
				line.setLength(0);
			}
			line.append(line.isEmpty() ? "" : " ").append(word);
		}
		lines.add(line.toString());
		return lines;
	}

	private static BufferedImage read(InputStream in) {
		try (in) {
			return ImageIO.read(in);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Font font(String file) {
		try (InputStream in = CardRenderer.class.getResourceAsStream("/static/css/fonts/" + file)) {
			return Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (IOException | FontFormatException e) {
			throw new IllegalStateException("Font " + file, e);
		}
	}
}
