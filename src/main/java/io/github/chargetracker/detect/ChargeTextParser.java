package io.github.chargetracker.detect;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds charge counts in item text. Has no Minecraft dependencies.
 *
 * <p>The rules are strict on purpose. A line only counts when the <em>whole</em> line (or a whole
 * segment of it) is a charge statement, so "Restores 5 charges" or "Charge: 50%" are ignored
 * instead of being shown as a wrong number.
 */
public final class ChargeTextParser {
	private static final int MAX_LINE_LENGTH = 256;

	private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ";
	private static final String SMALL_CAPS_LATIN = "abcdefghijklmnopqrstuvwyz";

	private static final Pattern FORMATTING_CODE = Pattern.compile("(?i)[§&][0-9a-fk-orx]");
	private static final Pattern SEGMENT_SEPARATOR = Pattern.compile("\\s+[|•·,]\\s+");
	private static final Pattern NAME_SEPARATOR = Pattern.compile("\\s+[-–—|•·]\\s+");
	private static final Pattern BRACKETED = Pattern.compile("[\\[({<]([^\\[\\](){}<>]{1,64})[\\])}>]");

	private static final String NUMBER = "(\\d{1,3}(?:,\\d{3})+|\\d{1,15})";
	private static final String AMOUNT = NUMBER + "(?:\\s*(?:/|out of|of)\\s*" + NUMBER + ")?";
	private static final String DECORATION = "[^\\p{L}\\p{N}]*";
	/** Decoration that cannot hide a sign, so "+5 charges" and "-5" are never read as a count. */
	private static final String UNSIGNED_DECORATION = "[^\\p{L}\\p{N}+\\-]*";
	private static final String SEPARATOR = "(?:\\s*[:=»›>|→]\\s*|\\s+[-–—]\\s+|\\s+)";
	private static final String PERCENT_NOTE = "(?:\\s*\\(\\s*\\d{1,3}(?:[.,]\\d+)?\\s*%\\s*\\))?";
	private static final String END = PERCENT_NOTE + "[^\\p{L}\\p{N}%+]*$";

	private static final Pattern AMOUNT_ONLY = Pattern.compile("^" + UNSIGNED_DECORATION + AMOUNT + END);

	private final List<KeywordPatterns> keywords;
	private final List<Pattern> customPatterns;

	/**
	 * @param keywords       words that mean "charges", most trusted first
	 * @param customPatterns extra patterns with a {@code current} group and optionally a {@code max} group
	 */
	public ChargeTextParser(List<String> keywords, List<Pattern> customPatterns) {
		this.keywords = keywords.stream()
				.map(ChargeTextParser::normalize)
				.filter(keyword -> !keyword.isEmpty())
				.distinct()
				.map(KeywordPatterns::new)
				.toList();
		this.customPatterns = List.copyOf(customPatterns);
	}

	/** Reads charges from tooltip lines. Empty when nothing is found or the lines contradict each other. */
	public Optional<ChargeReading> parseLines(List<String> rawLines) {
		Optional<ChargeReading> custom = parseCustom(rawLines);
		if (custom.isPresent()) {
			return custom;
		}

		List<String> lines = new ArrayList<>();
		for (String raw : rawLines) {
			if (raw.length() <= MAX_LINE_LENGTH) {
				lines.add(normalize(raw));
			}
		}
		return parseNormalized(lines);
	}

	/** Reads charges from an item name, for example "Splashdown Staff [899/999 Charges]". */
	public Optional<ChargeReading> parseName(String rawName) {
		if (rawName.length() > MAX_LINE_LENGTH) {
			return Optional.empty();
		}
		Optional<ChargeReading> custom = parseCustom(List.of(rawName));
		if (custom.isPresent()) {
			return custom;
		}

		String name = normalize(rawName);
		List<String> parts = new ArrayList<>();
		Matcher brackets = BRACKETED.matcher(name);
		while (brackets.find()) {
			parts.add(brackets.group(1).trim());
		}
		String[] segments = NAME_SEPARATOR.split(name);
		for (int i = 1; i < segments.length; i++) {
			parts.add(segments[i]);
		}
		return parseNormalized(parts);
	}

	private Optional<ChargeReading> parseCustom(List<String> rawLines) {
		for (Pattern pattern : customPatterns) {
			for (String raw : rawLines) {
				if (raw.length() > MAX_LINE_LENGTH) {
					continue;
				}
				Matcher matcher = pattern.matcher(stripFormatting(raw));
				if (matcher.find()) {
					boolean hasMax = pattern.namedGroups().containsKey("max");
					Optional<ChargeReading> reading =
							reading(matcher.group("current"), hasMax ? matcher.group("max") : null);
					if (reading.isPresent()) {
						return reading;
					}
				}
			}
		}
		return Optional.empty();
	}

	private Optional<ChargeReading> parseNormalized(List<String> lines) {
		for (KeywordPatterns keyword : keywords) {
			Set<ChargeReading> readings = new LinkedHashSet<>();
			Set<Long> capacities = new LinkedHashSet<>();
			for (int i = 0; i < lines.size(); i++) {
				String line = lines.get(i);
				String next = i + 1 < lines.size() ? lines.get(i + 1) : null;
				if (!keyword.collect(line, next, readings, capacities)) {
					for (String segment : SEGMENT_SEPARATOR.split(line)) {
						keyword.collect(segment, null, readings, capacities);
					}
				}
			}
			if (!readings.isEmpty()) {
				return combine(readings, capacities);
			}
		}
		return Optional.empty();
	}

	/** Merges matching statements. Contradicting ones give no result, because guessing could be wrong. */
	private static Optional<ChargeReading> combine(Set<ChargeReading> readings, Set<Long> capacities) {
		Set<Long> currents = new LinkedHashSet<>();
		Set<Long> maxima = new LinkedHashSet<>(capacities);
		for (ChargeReading reading : readings) {
			currents.add(reading.current());
			if (reading.hasMax()) {
				maxima.add(reading.max());
			}
		}
		if (currents.size() != 1) {
			return Optional.empty();
		}
		long max = maxima.size() == 1 ? maxima.iterator().next() : ChargeReading.UNKNOWN_MAX;
		return Optional.of(new ChargeReading(currents.iterator().next(), max));
	}

	private static Optional<ChargeReading> reading(String current, String max) {
		try {
			long currentValue = Long.parseLong(current.replace(",", "").trim());
			long maxValue = max == null ? ChargeReading.UNKNOWN_MAX : Long.parseLong(max.replace(",", "").trim());
			return currentValue < 0 ? Optional.empty() : Optional.of(new ChargeReading(currentValue, maxValue));
		} catch (NumberFormatException | NullPointerException e) {
			// A user-defined pattern captured something that is not a whole number.
			return Optional.empty();
		}
	}

	public static String stripFormatting(String text) {
		return FORMATTING_CODE.matcher(text).replaceAll("");
	}

	/**
	 * Removes colour codes, folds stylised letters (small caps, full width) to ASCII and lower-cases.
	 *
	 * <p>Resource pack glyphs count as spaces. Servers use them for icons, bars and invisible gaps, and
	 * Unicode calls many of them letters or digits, so they would otherwise be taken for words.
	 */
	public static String normalize(String text) {
		return fold(text).toLowerCase(Locale.ROOT);
	}

	/** Like {@link #normalize}, but keeps upper and lower case. */
	static String fold(String text) {
		String plain = stripFormatting(text);
		StringBuilder folded = new StringBuilder(plain.length());
		plain.codePoints().forEach(c -> {
			int smallCap = SMALL_CAPS.indexOf(c);
			if (smallCap >= 0) {
				folded.append(SMALL_CAPS_LATIN.charAt(smallCap));
			} else {
				folded.appendCodePoint(ServerText.isGlyph(c) ? ' ' : c);
			}
		});
		return Normalizer.normalize(folded, Normalizer.Form.NFKC).replace('⁄', '/').trim();
	}

	/** Whether the text mentions charges at all, even if no count could be read. */
	public boolean mentionsKeyword(String text) {
		String normalized = normalize(text);
		return keywords.stream().anyMatch(keyword -> normalized.contains(keyword.word));
	}

	private static final class KeywordPatterns {
		private final String word;
		private final Pattern keywordFirst;
		private final Pattern numberFirst;
		private final Pattern capacity;
		private final Pattern label;

		KeywordPatterns(String keyword) {
			this.word = keyword;
			String word = Pattern.quote(keyword);
			String named = "(?:(?:remaining|current|stored|item)\\s+)?" + word + "(?:\\s+(?:left|remaining))?";
			keywordFirst = Pattern.compile("^" + DECORATION + named + SEPARATOR + UNSIGNED_DECORATION + AMOUNT
					+ "(?:\\s+(?:left|remaining))?" + END);
			numberFirst = Pattern.compile("^" + UNSIGNED_DECORATION + AMOUNT + "\\s*(?:remaining\\s+)?" + word
					+ "(?:\\s+(?:left|remaining))?" + END);
			// "Charge capacity" and "Max charges" both describe the same keyword.
			String anyForm = Pattern.quote(keyword.endsWith("s") ? keyword.substring(0, keyword.length() - 1) : keyword) + "s?";
			capacity = Pattern.compile("^" + DECORATION + "(?:max(?:imum)?\\.?\\s+" + anyForm + "|" + anyForm
					+ "\\s+capacity)" + SEPARATOR + UNSIGNED_DECORATION + NUMBER + END);
			label = Pattern.compile("^" + DECORATION + named + "\\s*:" + DECORATION + "$");
		}

		/** Returns true when the text was a charge statement for this keyword. */
		boolean collect(String text, String nextLine, Set<ChargeReading> readings, Set<Long> capacities) {
			Matcher matcher = keywordFirst.matcher(text);
			if (matcher.find() || (matcher = numberFirst.matcher(text)).find()) {
				reading(matcher.group(1), matcher.group(2)).ifPresent(readings::add);
				return true;
			}
			matcher = capacity.matcher(text);
			if (matcher.find()) {
				reading(matcher.group(1), null).ifPresent(max -> capacities.add(max.current()));
				return true;
			}
			// "Charges:" on one line with "20 / 25" on the next.
			if (nextLine != null && label.matcher(text).find()) {
				matcher = AMOUNT_ONLY.matcher(nextLine);
				if (matcher.find()) {
					reading(matcher.group(1), matcher.group(2)).ifPresent(readings::add);
					return true;
				}
			}
			return false;
		}
	}
}
