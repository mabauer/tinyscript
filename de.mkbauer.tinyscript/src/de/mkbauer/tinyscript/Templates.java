package de.mkbauer.tinyscript;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Template strings: `Hello ${name}, ${point.x}`. A ${…} holds a name or a path (a.b.c,
 * this.x), not any expression: a value that needs more is computed before. So a template is
 * one token, and a lexer without state can read it. A path may have a format, a small part of
 * Python's: ${price:>10.2f} (see {@link Format}). {@link #parse} splits the text between the
 * backticks into texts (escapes resolved) and paths; the value converter, the validator, the
 * interpreter and the generator use it.
 */
public final class Templates {

	/** A part of a template: a text, or the path of a value */
	public sealed interface Part permits Text, Path {
	}

	public record Text(String text) implements Part {
	}

	/**
	 * this.x is ["this", "x"]; the first name is a variable (or this), the others properties.
	 * format is null without one.
	 */
	public record Path(List<String> names, Format format) implements Part {

		public String first() {
			return names.get(0);
		}

		@Override
		public String toString() {
			return String.join(".", names);
		}
	}

	/**
	 * A format: [<|>][0][width][.digits][f|d], as in Python's format strings. type f gives a fixed
	 * number of digits after the point (6 without .digits, as toFixed rounds), d an integer, and
	 * without a type the value's text (as String(x)). A width pads numbers on the left and other
	 * values on the right, unless align (&lt; or &gt;) says so; zero pads numbers with zeros after the
	 * sign. align and type are 0 if not given, width 0, digits -1.
	 */
	public record Format(String text, char align, boolean zero, int width, int digits, char type) {
	}

	private static final Pattern FORMAT = Pattern.compile("([<>])?(0)?([0-9]+)?(?:\\.([0-9]+))?([fd])?");

	// The longest width (a template must not build huge texts by accident)
	private static final int MAX_WIDTH = 1000;

	private static Format format(String spec, String inside) {
		java.util.regex.Matcher m = FORMAT.matcher(spec);
		if (spec.isEmpty() || !m.matches())
			throw new TemplateException("Unknown format " + spec + " in ${" + inside
					+ "}: a format is [<|>][0][width][.digits][f|d], e.g. ${price:>10.2f}");
		char align = m.group(1) != null ? m.group(1).charAt(0) : 0;
		boolean zero = m.group(2) != null;
		int width = m.group(3) != null ? parseBounded(m.group(3), MAX_WIDTH, "The format " + spec + ": a width of at most " + MAX_WIDTH) : 0;
		int digits = m.group(4) != null ? parseBounded(m.group(4), 100, "The format " + spec + ": at most 100 digits after the point") : -1;
		char type = m.group(5) != null ? m.group(5).charAt(0) : 0;
		if (digits >= 0 && type != 'f')
			throw new TemplateException("The format " + spec + " needs f for digits after the point: " + spec.replaceFirst("d$", "") + "f");
		if (zero && align == '<')
			throw new TemplateException("The format " + spec + ": 0 pads with zeros on the left, so it cannot go with <");
		return new Format(spec, align, zero, width, digits, type);
	}

	private static int parseBounded(String digits, int max, String message) {
		if (digits.length() > 4 || Integer.parseInt(digits) > max)
			throw new TemplateException(message);
		return Integer.parseInt(digits);
	}

	/** A mistake in a template string, with the message for the user */
	public static final class TemplateException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		public TemplateException(String message) {
			super(message);
		}
	}

	private static final Pattern PATH = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*");

	private Templates() {
	}

	/**
	 * The parts of the text between the backticks: texts with the escapes of string literals
	 * (also \` and \$) resolved, and the paths of ${…}. A line break is \n (also \r\n).
	 *
	 * @throws TemplateException for an unknown escape or a ${…} that holds no name or path
	 */
	public static List<Part> parse(String body) {
		List<Part> parts = new ArrayList<>();
		StringBuilder text = new StringBuilder();
		int i = 0;
		while (i < body.length()) {
			char c = body.charAt(i);
			if (c == '$' && i + 1 < body.length() && body.charAt(i + 1) == '{') {
				int end = body.indexOf('}', i + 2);
				if (end < 0)
					throw new TemplateException("A ${ in a template string needs a closing }");
				String inside = body.substring(i + 2, end).strip();
				int colon = inside.indexOf(':');
				String path = colon < 0 ? inside : inside.substring(0, colon).strip();
				Format format = colon < 0 ? null : format(inside.substring(colon + 1).strip(), inside);
				if (!PATH.matcher(path).matches())
					throw new TemplateException("${…} takes a name or a path (count, point.x, this.name), not "
							+ (path.isEmpty() ? "nothing" : path) + ": compute the value first, e.g. const value = …;");
				if (text.length() > 0) {
					parts.add(new Text(text.toString()));
					text.setLength(0);
				}
				parts.add(new Path(List.of(path.split("\\.")), format));
				i = end + 1;
			}
			else if (c == '\r') {
				text.append('\n');
				i += (i + 1 < body.length() && body.charAt(i + 1) == '\n') ? 2 : 1;
			}
			else if (c == '\\') {
				i = escape(body, i, text);
			}
			else {
				text.append(c);
				i++;
			}
		}
		if (text.length() > 0)
			parts.add(new Text(text.toString()));
		return parts;
	}

	// The escape at i (a backslash): appends its character, returns the index after it
	private static int escape(String body, int i, StringBuilder text) {
		if (i + 1 >= body.length())
			throw new TemplateException("A template string cannot end with a backslash");
		char escaped = body.charAt(i + 1);
		switch (escaped) {
			case 'n' -> text.append('\n');
			case 't' -> text.append('\t');
			case 'r' -> text.append('\r');
			case 'b' -> text.append('\b');
			case 'f' -> text.append('\f');
			case '"', '\'', '\\', '`', '$' -> text.append(escaped);
			case 'u' -> {
				String hex = body.substring(i + 2, Math.min(i + 6, body.length()));
				if (hex.length() < 4 || !hex.chars().allMatch(h -> Character.digit(h, 16) >= 0))
					throw new TemplateException("A backslash and u need four hex digits, e.g. \\u00e4");
				text.append((char) Integer.parseInt(hex, 16));
				return i + 6;
			}
			default -> throw new TemplateException("Unknown escape \\" + escaped + " in a template string");
		}
		return i + 2;
	}
}
