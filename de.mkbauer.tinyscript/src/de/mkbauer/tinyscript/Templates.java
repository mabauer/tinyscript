package de.mkbauer.tinyscript;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Template strings: `Hello ${name}, ${point.x}`. A ${…} holds a name or a path (a.b.c,
 * this.x), not any expression: a value that needs more is computed before. So a template is
 * one token, and a lexer without state can read it. {@link #parse} splits the text between the
 * backticks into texts (escapes resolved) and paths; the value converter, the validator, the
 * interpreter and the generator use it.
 */
public final class Templates {

	/** A part of a template: a text, or the path of a value */
	public sealed interface Part permits Text, Path {
	}

	public record Text(String text) implements Part {
	}

	/** this.x is ["this", "x"]; the first name is a variable (or this), the others properties */
	public record Path(List<String> names) implements Part {

		public String first() {
			return names.get(0);
		}

		@Override
		public String toString() {
			return String.join(".", names);
		}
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
				if (!PATH.matcher(inside).matches())
					throw new TemplateException("${…} takes a name or a path (count, point.x, this.name), not "
							+ (inside.isEmpty() ? "nothing" : inside) + ": compute the value first, e.g. const value = …;");
				if (text.length() > 0) {
					parts.add(new Text(text.toString()));
					text.setLength(0);
				}
				parts.add(new Path(List.of(inside.split("\\."))));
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
