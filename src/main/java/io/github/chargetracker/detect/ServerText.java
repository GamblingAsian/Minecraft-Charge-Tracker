package io.github.chargetracker.detect;

import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/** Understands text that servers decorate with resource pack fonts. */
public final class ServerText {
	private ServerText() {
	}

	/** Private use characters, and the rare scripts from U+A000 to U+ABFF that packs reuse for pictures. */
	public static boolean isGlyph(int codePoint) {
		return isPicture(codePoint) || Character.getType(codePoint) == Character.PRIVATE_USE;
	}

	private static boolean isPicture(int codePoint) {
		return codePoint >= 0xA000 && codePoint <= 0xABFF;
	}

	/**
	 * Reads the fill level of a Minebounds tooltip bar.
	 *
	 * <p>The server puts it into the text colour, which the pack's shader decodes: blue 165 marks a
	 * bar, green from 128 to 135 picks its palette, and red is the level from 0 to 255.
	 * Only the colour tells, because pack updates give the bar's glyph another character. The boxes that
	 * the same shader draws have a green of 136 or more.
	 */
	public static OptionalDouble barLevel(Component line) {
		return line.<Double>visit((style, text) -> {
			TextColor color = style.getColor();
			if (color == null || text.chars().noneMatch(ServerText::isPicture)) {
				return Optional.empty();
			}
			int rgb = color.getValue();
			int green = rgb >> 8 & 0xFF;
			return (rgb & 0xFF) == 165 && green >= 128 && green < 136
					? Optional.of((rgb >> 16 & 0xFF) / 255.0) : Optional.empty();
		}, ChargeReading.UNKNOWN_LEVEL, Style.EMPTY).filter(level -> level >= 0)
				.map(OptionalDouble::of).orElseGet(OptionalDouble::empty);
	}

	/** The name in the normal font and without picture glyphs, so that it fits the HUD. Colours are kept. */
	public static Component plainName(Component name) {
		MutableComponent result = Component.empty();
		name.visitWithoutResult((style, text) -> {
			StringBuilder kept = new StringBuilder();
			text.codePoints().filter(c -> !isGlyph(c) || c == 0xA730 || c == 0xA731).forEach(kept::appendCodePoint);
			if (!kept.isEmpty()) {
				result.append(Component.literal(kept.toString()).withStyle(style.withFont(FontDescription.DEFAULT)));
			}
			return Optional.empty();
		}, Style.EMPTY);
		return result.getString().isBlank() ? name : result;
	}
}
