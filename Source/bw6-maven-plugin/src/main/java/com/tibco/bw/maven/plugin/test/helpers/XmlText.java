package com.tibco.bw.maven.plugin.test.helpers;

/**
 * AMBW-60033 : escaping for the XML reports written by the bwtest goal. Report values come from test data
 * and from the BW runtime, so every value is escaped and characters that XML 1.0 cannot carry are replaced.
 */
public final class XmlText {

	private static final int REPLACEMENT_CHARACTER = 0xFFFD;

	private XmlText() {
	}

	/**
	 * Escapes a value for an XML attribute. {@code & < > "} become entities, and tab, carriage return and
	 * line feed become spaces so that the value stays on one line.
	 *
	 * @param value the value, may be null
	 * @return the escaped value, empty for null
	 */
	public static String attribute(String value) {
		return escape(value, true);
	}

	/**
	 * Escapes a value for XML element content. {@code & < >} become entities; line breaks are kept.
	 *
	 * @param value the value, may be null
	 * @return the escaped value, empty for null
	 */
	public static String text(String value) {
		return escape(value, false);
	}

	/**
	 * Resolves the predefined entities and the character references of an XML attribute value or text, for
	 * example the {@code test} attribute of an assertion stylesheet.
	 *
	 * @param value the escaped value, may be null
	 * @return the plain value, null for null
	 */
	public static String unescape(String value) {
		if (value == null || value.indexOf('&') < 0) {
			return value;
		}
		StringBuilder out = new StringBuilder(value.length());
		int i = 0;
		while (i < value.length()) {
			char c = value.charAt(i);
			int end = c == '&' ? value.indexOf(';', i) : -1;
			String resolved = end > i ? resolveEntity(value.substring(i + 1, end)) : null;
			if (resolved == null) {
				out.append(c);
				i++;
			} else {
				out.append(resolved);
				i = end + 1;
			}
		}
		return out.toString();
	}

	/**
	 * Shortens a value to at most {@code maxLength} characters; a shortened value ends with {@code ...}.
	 *
	 * @param value the value, may be null
	 * @param maxLength the maximum length, at least 4
	 * @return the value, shortened when needed
	 */
	public static String abbreviate(String value, int maxLength) {
		if (value == null || value.length() <= maxLength) {
			return value;
		}
		int end = Math.max(1, maxLength - 3);
		if (end > 1 && Character.isHighSurrogate(value.charAt(end - 1))) {
			end--;
		}
		return value.substring(0, end) + "...";
	}

	private static String escape(String value, boolean attribute) {
		if (value == null) {
			return "";
		}
		StringBuilder out = new StringBuilder(value.length() + 16);
		int i = 0;
		while (i < value.length()) {
			int codePoint = value.codePointAt(i);
			i += Character.charCount(codePoint);
			switch (codePoint) {
			case '&':
				out.append("&amp;");
				break;
			case '<':
				out.append("&lt;");
				break;
			case '>':
				out.append("&gt;");
				break;
			case '"':
				out.append(attribute ? "&quot;" : "\"");
				break;
			case '\t':
			case '\n':
			case '\r':
				out.append(attribute ? ' ' : (char) codePoint);
				break;
			default:
				out.appendCodePoint(isXmlCharacter(codePoint) ? codePoint : REPLACEMENT_CHARACTER);
				break;
			}
		}
		return out.toString();
	}

	private static boolean isXmlCharacter(int codePoint) {
		return (codePoint >= 0x20 && codePoint <= 0xD7FF) || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
				|| (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
	}

	private static String resolveEntity(String name) {
		switch (name) {
		case "amp":
			return "&";
		case "lt":
			return "<";
		case "gt":
			return ">";
		case "quot":
			return "\"";
		case "apos":
			return "'";
		default:
			break;
		}
		if (name.length() < 2 || name.charAt(0) != '#') {
			return null;
		}
		try {
			boolean hex = name.charAt(1) == 'x' || name.charAt(1) == 'X';
			int codePoint = Integer.parseInt(name.substring(hex ? 2 : 1), hex ? 16 : 10);
			return Character.isValidCodePoint(codePoint) ? new String(Character.toChars(codePoint)) : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
