package com.tibco.bw.maven.plugin.test.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.tibco.bw.maven.plugin.test.dto.AssertionResultDTO;

/**
 * AMBW-60033 : the expected and actual values shown for a failed assertion.
 *
 * A BW runtime with AMBW-60033 reports both values for every failed Primitive check. For older runtimes they are
 * recovered from the gold value that {@link TestFileParser} read from the assertion and from the activity output.
 * An XPath expression or a function call is never shown as a value; {@link #NOT_AVAILABLE} is shown instead.
 */
public final class AssertionValues {

	/** Shown when a value is not known. */
	public static final String NOT_AVAILABLE = "n/a";

	private static final int MAX_OCCURRENCES = 20;

	private static final String PREFIX = "(?:[A-Za-z_][\\w.\\-]*:)?";

	private static final Pattern NUMBER = Pattern.compile("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?");

	private static final Pattern BOOLEAN_CAST = Pattern.compile(PREFIX + "boolean\\(\\s*(.*?)\\s*\\)", Pattern.DOTALL);

	private static final Pattern CONSTRUCTOR = Pattern.compile("[A-Za-z_][\\w.\\-]*:[A-Za-z_][\\w.\\-]*\\(\\s*(.*?)\\s*\\)", Pattern.DOTALL);

	private static final Pattern NODE_TEST = Pattern.compile("/\\s*(?:text|node|string|data)\\(\\s*\\)\\s*$");

	private static final Pattern TAGGED_VALUE = Pattern.compile("<([^<>/\\s]+)>(.*)</\\1>", Pattern.DOTALL);

	private static final Pattern LEADING_TAG = Pattern.compile("<([^<>/\\s]+)>");

	private AssertionValues() {
	}

	/**
	 * @param row a result row
	 * @return true when the runtime reported the compared values of the check (AMBW-60033 runtimes)
	 */
	public static boolean hasCheckValues(AssertionResultDTO row) {
		return row != null && (row.getExpected() != null || row.getActual() != null);
	}

	/**
	 * The expected value of a failed row: the value reported by the runtime, else the gold value of a Primitive
	 * assertion, else the gold output of an Activity assertion.
	 *
	 * @param row a result row
	 * @return the value, {@link #NOT_AVAILABLE} when unknown
	 */
	public static String expected(AssertionResultDTO row) {
		if (row == null) {
			return NOT_AVAILABLE;
		}
		if (hasCheckValues(row)) {
			return row.getExpected() != null ? row.getExpected() : NOT_AVAILABLE;
		}
		String gold = row.getGoldInput();
		if (gold == null || gold.trim().isEmpty()) {
			return NOT_AVAILABLE;
		}
		if (AssertionCheckFormatter.MODE_PRIMITIVE.equals(row.getAssertionMode())) {
			String value = taggedValue(gold, row.getStartElementNameTag(), row.getEndElementNameTag());
			return value != null ? value : gold;
		}
		return gold;
	}

	/**
	 * The actual value of a failed row: the value reported by the runtime, else for a Primitive assertion the
	 * value of the compared element in the activity output, else the activity output.
	 *
	 * @param row a result row
	 * @return the value, {@link #NOT_AVAILABLE} when unknown
	 */
	public static String actual(AssertionResultDTO row) {
		if (row == null) {
			return NOT_AVAILABLE;
		}
		if (hasCheckValues(row)) {
			return row.getActual() != null ? row.getActual() : NOT_AVAILABLE;
		}
		String output = row.getActivityOutput();
		if (output == null || output.isEmpty()) {
			return NOT_AVAILABLE;
		}
		if (!AssertionCheckFormatter.MODE_PRIMITIVE.equals(row.getAssertionMode()) || !output.trim().startsWith("<")) {
			return output;
		}
		String element = comparedElement(row);
		String value = element != null ? elementText(output, element) : null;
		return value != null ? value : NOT_AVAILABLE;
	}

	/**
	 * Splits the test of a Primitive check, {@code <test input>=<gold value>}, at its comparison. An equals sign
	 * inside quotes, brackets or parentheses, or one of {@code != <= >=}, is not the comparison.
	 *
	 * @param test the unescaped test expression, may be null
	 * @return the two trimmed operands, or null when the test has no comparison
	 */
	static String[] splitComparison(String test) {
		if (test == null) {
			return null;
		}
		char quote = 0;
		int depth = 0;
		for (int i = 0; i < test.length(); i++) {
			char c = test.charAt(i);
			if (quote != 0) {
				if (c == quote) {
					quote = 0;
				}
				continue;
			}
			if (c == '\'' || c == '"') {
				quote = c;
			} else if (c == '(' || c == '[') {
				depth++;
			} else if (c == ')' || c == ']') {
				depth--;
			} else if (c == '=' && depth == 0 && (i == 0 || "!<>".indexOf(test.charAt(i - 1)) < 0)) {
				return new String[] { test.substring(0, i).trim(), test.substring(i + 1).trim() };
			}
		}
		return null;
	}

	/**
	 * The value of a literal operand: a quoted string, a number, a boolean, or a typed literal such as
	 * {@code xsd:date('2024-01-31')}.
	 *
	 * @param operand an operand of a Primitive check, may be null
	 * @return the literal value, or null when the operand is not a literal (an XPath expression or a function call)
	 */
	static String goldLiteral(String operand) {
		if (operand == null) {
			return null;
		}
		String value = operand.trim();
		if (value.length() >= 2 && (value.charAt(0) == '\'' || value.charAt(0) == '"')
				&& value.charAt(value.length() - 1) == value.charAt(0)) {
			String quote = value.substring(0, 1);
			String inner = value.substring(1, value.length() - 1);
			// XPath 2.0 escapes the quote of a string literal by doubling it; any other quote ends the literal
			if (inner.replace(quote + quote, "").contains(quote)) {
				return null;
			}
			return inner.replace(quote + quote, quote);
		}
		if (NUMBER.matcher(value).matches()) {
			return value;
		}
		if ("true()".equals(value) || "false()".equals(value)) {
			return value.substring(0, value.length() - 2);
		}
		Matcher booleanCast = BOOLEAN_CAST.matcher(value);
		if (booleanCast.matches()) {
			String argument = booleanCast.group(1);
			if ("1".equals(argument) || "true()".equals(argument)) {
				return "true";
			}
			if ("0".equals(argument) || "false()".equals(argument)) {
				return "false";
			}
			return goldLiteral(argument);
		}
		Matcher constructor = CONSTRUCTOR.matcher(value);
		return constructor.matches() ? goldLiteral(constructor.group(1)) : null;
	}

	/**
	 * The element (or {@code @attribute}) that the test input of a Primitive check reads, for example
	 * {@code ns:Title} for {@code $Mapper/ns:Title} or {@code name} for {@code string-length($Mapper/name)}.
	 *
	 * @param testInput the test input operand, may be null
	 * @return the qualified name of the last path step, or null
	 */
	static String elementName(String testInput) {
		if (testInput == null) {
			return null;
		}
		String path = NODE_TEST.matcher(stripPredicates(testInput).trim()).replaceFirst("");
		while (path.endsWith(")")) {
			path = path.substring(0, path.length() - 1).trim();
		}
		String step = path.substring(path.lastIndexOf('/') + 1);
		step = step.substring(step.lastIndexOf('(') + 1).trim();
		step = step.split("[,\\s]", 2)[0];
		if (step.startsWith("$")) {
			step = step.substring(1);
		}
		return step.isEmpty() ? null : step;
	}

	/**
	 * The text of every element (or {@code @attribute}) with the given local name in an XML fragment, joined
	 * with {@code ", "}. The namespace prefix is ignored. Element content with child elements is returned as XML.
	 *
	 * @param xml the XML fragment, may be null
	 * @param name the element name, or {@code @name} for an attribute, optionally prefixed
	 * @return the value, or null when the fragment has no such element
	 */
	static String elementText(String xml, String name) {
		if (xml == null || name == null || name.isEmpty()) {
			return null;
		}
		boolean attribute = name.startsWith("@");
		String local = Pattern.quote(name.substring(name.indexOf(':') + 1).replace("@", ""));
		Pattern pattern = attribute
				? Pattern.compile("\\s" + PREFIX + local + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
				: Pattern.compile("<" + PREFIX + local + "(?=[\\s/>])[^>]*?(?:/>|>(.*?)</" + PREFIX + local + "\\s*>)", Pattern.DOTALL);
		List<String> values = new ArrayList<String>();
		Matcher matcher = pattern.matcher(xml);
		while (values.size() < MAX_OCCURRENCES && matcher.find()) {
			String content = matcher.group(1) != null ? matcher.group(1) : (attribute ? matcher.group(2) : "");
			values.add(content.indexOf('<') >= 0 ? content : XmlText.unescape(content));
		}
		return values.isEmpty() ? null : String.join(", ", values);
	}

	private static String comparedElement(AssertionResultDTO row) {
		String tag = row.getStartElementNameTag() != null ? row.getStartElementNameTag() : row.getGoldInput();
		Matcher matcher = tag == null ? null : LEADING_TAG.matcher(tag);
		return matcher != null && matcher.lookingAt() ? matcher.group(1) : null;
	}

	private static String taggedValue(String gold, String startTag, String endTag) {
		if (startTag != null && endTag != null && gold.startsWith(startTag) && gold.endsWith(endTag)
				&& gold.length() >= startTag.length() + endTag.length()) {
			return gold.substring(startTag.length(), gold.length() - endTag.length());
		}
		Matcher matcher = TAGGED_VALUE.matcher(gold);
		return matcher.matches() ? matcher.group(2) : null;
	}

	private static String stripPredicates(String path) {
		StringBuilder out = new StringBuilder(path.length());
		char quote = 0;
		int depth = 0;
		for (int i = 0; i < path.length(); i++) {
			char c = path.charAt(i);
			if (quote != 0) {
				if (c == quote) {
					quote = 0;
				}
			} else if (depth > 0 && (c == '\'' || c == '"')) {
				quote = c;
			} else if (c == '[') {
				depth++;
			} else if (c == ']' && depth > 0) {
				depth--;
			} else if (depth == 0) {
				out.append(c);
			}
		}
		return out.toString();
	}
}
