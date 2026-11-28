package de.mkbauer.tinyscript.validation;

import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.antlr.runtime.RecognitionException;
import org.antlr.runtime.Token;
import org.antlr.runtime.TokenStream;
import org.eclipse.xtext.nodemodel.SyntaxErrorMessage;
import org.eclipse.xtext.parser.antlr.SyntaxErrorMessageProvider;

import de.mkbauer.tinyscript.ts.FunctionDefinition;

/**
 * Syntax errors in plain words. Constructs that are common in Javascript, but not part of
 * tinyscript or written differently there (a C-style for loop, ===, switch ...), get a
 * hint what to write instead; the other errors of the ANTLR parser are put in plain words.
 */
public class TinyscriptSyntaxErrorMessageProvider extends SyntaxErrorMessageProvider {

	/** The start of the message for a script that ends too early (the REPL then reads on). */
	public static final String UNEXPECTED_END = "Unexpected end of input";

	private static final Map<String, String> UNSUPPORTED = Map.of(
			"finally", "finally is not supported in tinyscript: there is only try { ... } catch (e) { ... }",
			"switch", "switch is not supported in tinyscript: use if / else if",
			"case", "switch is not supported in tinyscript: use if / else if",
			"var", "tinyscript has no var: use let, or const for a variable that is never assigned again");

	// Where an expression starts, a "/" can only be meant as a regular expression
	private static final Set<String> BEFORE_EXPRESSION = Set.of("=", "(", ",", "[", ":", "return", "?", "&&", "||", "!");

	// After these, an expression has to follow
	private static final Set<String> OPERATORS = Set.of("+", "-", "*", "/", "%", "=", "+=", "-=", "*=", "/=", "%=",
			"==", "!=", "<", "<=", ">", ">=", "&&", "||", "??", "!", "?", ":", "(", "[", ",", "return",
			"&", "|", "^", "~", "<<", ">>", "&=", "|=", "^=", "<<=", ">>=");

	private static final Map<String, String> TOKEN_NAMES = Map.of(
			"RULE_ID", "a name",
			"RULE_DOUBLE", "a number",
			"RULE_STRING", "a string",
			"EOF", "the end of input");

	@Override
	public SyntaxErrorMessage getSyntaxErrorMessage(IParserErrorContext context) {
		SyntaxErrorMessage original = super.getSyntaxErrorMessage(context);
		String message = null;
		RecognitionException e = context.getRecognitionException();
		if (e != null && e.token != null && e.input instanceof TokenStream tokens)
			message = hint(context, tokens, e.token, e.index);
		if (message == null)
			message = inPlainWords(context.getDefaultMessage());
		return new SyntaxErrorMessage(message, original.getIssueCode(), original.getIssueData());
	}

	/**
	 * A hint for a construct from Javascript at the offending token, or null.
	 */
	private String hint(IParserErrorContext context, TokenStream tokens, Token offending, int index) {
		String text = offending.getText();
		if (text == null || offending.getType() == Token.EOF)
			return null;
		Token previous = previous(tokens, index);
		String before = previous != null ? previous.getText() : "";
		if (UNSUPPORTED.containsKey(text))
			return UNSUPPORTED.get(text);
		if (UNSUPPORTED.containsKey(before))
			return UNSUPPORTED.get(before);
		String classHint = classHint(context, tokens, index, text, before);
		if (classHint != null)
			return classHint;
		// { [key]: value }: a computed key, after { or , in an object literal
		if (text.equals("[") && (before.equals("{") || before.equals(",")) && closingBracketFollowedBy(tokens, index, ":", "("))
			return "Computed keys ({ [key]: value }) are not supported: create the object first, then o[key] = value;";
		// const { a: b } = o;  function f({ a: b })
		if (text.equals(":") && isName(context, previous) && isInPattern(tokens, previous.getTokenIndex()))
			return "Renaming in a pattern ({ " + before + ": … }) is not supported: use the property's name ({ "
					+ before + " }), or read it with o." + before;
		// A keyword where a name is expected: const from = 1; or function f(as) (where the
		// parser reports the "(" before it)
		Token next = next(tokens, index);
		if (isKeyword(context, offending) && NAME_POSITIONS.contains(before))
			return reservedWord(text);
		if ((text.equals("(") || text.equals(",")) && next != null && isKeyword(context, next))
			return reservedWord(next.getText());
		if (text.equals("=") && (before.equals("==") || before.equals("!=")) && previous.getTokenIndex() == offending.getTokenIndex() - 1)
			return "tinyscript has no === and !==: use == and !=, which never convert types";
		if (text.equals(";") && isInForHeader(tokens, index))
			return FOR_WITH_RANGE;
		// for (let i = 0, n) (the Lua-style loop tinyscript had until 0.22.0) or for (let i = 0; …)
		if (text.equals("=") && isInForHeader(tokens, index))
			return FOR_WITH_RANGE;
		if ((text.equals("of") || text.equals("in")) && isInForHeader(tokens, index))
			return "A loop over the elements of an array, string, Map or Set is written for (const x : items) in tinyscript";
		if (isNumberWithDot(context, previous) && isName(context, offending))
			return "A method of a number literal needs parentheses, as in Javascript: ("
					+ before.substring(0, before.length() - 1) + ")." + text + "(…)";
		// A template string without its closing ` (the lexer gives the ` alone)
		if (text.equals("`"))
			return "A template string needs a closing `";
		// f`…`: a template right after a name or a call
		if (text.startsWith("`") && previous != null && (isName(context, previous) || before.equals(")") || before.equals("]")))
			return "Tagged templates (f`…`) are not supported: call the function with a template string, f(`…`)";
		String arrowParametersHint = arrowParametersHint(tokens, index, text, before);
		if (arrowParametersHint != null)
			return arrowParametersHint;
		if (text.equals("=") && (before.equals("]") || before.equals("}"))
				&& context.getCurrentContext() instanceof FunctionDefinition && isInParentheses(tokens, index))
			return PATTERN_DEFAULT;
		if (ASSIGNMENT_OPERATORS.contains(text))
			return assignmentHint(tokens, index, text);
		if (text.equals("++") || text.equals("--"))
			return "++ and -- are statements, not expressions: write i" + text + "; on its own";
		if (text.equals("..."))
			return spreadOrRest(tokens, index);
		// function f(...rest, a) or const [...rest, a]
		if (text.equals(",") && previous != null && "...".equals(textBefore(tokens, previous.getTokenIndex())))
			return "The rest " + (openingBracket(tokens, index) >= 0 && tokens.get(openingBracket(tokens, index)).getText().equals("[")
					? "element" : "parameter") + " (..." + before + ") must be the last one";
		if ((text.equals(")") || text.equals("]") || text.equals("}")) && before.equals(","))
			return TRAILING_COMMA;
		if (text.equals(",") && Set.of(",", "[", "(", "{").contains(before))
			return emptyElement(tokens, index);
		// function f(, a): the parser reports the "(" before the comma
		if (text.equals("(") && next != null && next.getText().equals(","))
			return emptyElement(tokens, next.getTokenIndex());
		if (text.equals("/") && (previous == null || BEFORE_EXPRESSION.contains(before)))
			return "Regular expressions are not supported (std:string has parse, findAll, words and integers)";
		// The ';' is missing at the end of the previous line (the error is reported at the next token)
		if (context.getDefaultMessage().startsWith("missing ';'") && previous != null && previous.getLine() < offending.getLine())
			return "Missing ';' at the end of line " + previous.getLine();
		// The same where the parser sees no way on: const y = x (new line) return y;
		if (context.getDefaultMessage().startsWith("no viable alternative") && previous != null && previous.getLine() < offending.getLine()
				&& endsAnExpression(context, previous))
			return "Missing ';' at the end of line " + previous.getLine();
		if (context.getDefaultMessage().startsWith("missing '{'"))
			return "if, else, for and while need a block: if (…) { … }";
		if (context.getDefaultMessage().startsWith("no viable alternative") && OPERATORS.contains(before))
			return "Unexpected '" + text + "', expected an expression";
		return null;
	}

	/**
	 * Javascript's class features that tinyscript leaves out: extends, static members,
	 * getters and setters, field declarations.
	 */
	private static String classHint(IParserErrorContext context, TokenStream tokens, int index, String text, String before) {
		// class B extends A { … }: the parser reports it at class (or at extends)
		if (text.equals("extends") || (text.equals("class") && extendsFollows(tokens, index)))
			return "Classes in tinyscript have no inheritance (no extends): share code with functions";
		// const Q = class { … }; or f(class { … })
		if (text.equals("class") && BEFORE_EXPRESSION.contains(before))
			return "A class is declared as a statement at the top level of a file (class Q { … }), not used as a value";
		// static make() { … }, get area() { … }: a name before a method (never valid elsewhere)
		Token next = next(tokens, index);
		boolean method = isName(context, tokens.get(index)) && next != null && "(".equals(next.getText());
		if (method && before.equals("static"))
			return "Classes in tinyscript have no static members: write a function or a constant next to the class";
		if (method && (before.equals("get") || before.equals("set")))
			return "Classes in tinyscript have no getters and setters: write a method, e.g. area() { … }";
		if ((text.equals("=") || text.equals(";")) && isInClassBody(tokens, index))
			return "A class has no field declarations: fields get their values in the constructor, this." + before + " = …;";
		return null;
	}

	// Whether the token at index stands directly in the body of a class: the "{" that encloses it
	// follows class Name
	private static boolean isInClassBody(TokenStream tokens, int index) {
		int depth = 0;
		for (int i = index - 1; i >= 0; i--) {
			Token token = tokens.get(i);
			if (token.getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			if ("}".equals(token.getText()))
				depth++;
			else if ("{".equals(token.getText()) && depth-- == 0) {
				Token name = previous(tokens, i);
				Token keyword = name != null ? previous(tokens, name.getTokenIndex()) : null;
				return keyword != null && "class".equals(keyword.getText());
			}
		}
		return false;
	}

	// Whether the "]" that closes the "[" at index is followed by one of the given tokens
	private static boolean closingBracketFollowedBy(TokenStream tokens, int index, String... texts) {
		int depth = 0;
		for (int i = index; i < tokens.size(); i++) {
			Token token = tokens.get(i);
			if (token.getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			if ("[".equals(token.getText()))
				depth++;
			else if ("]".equals(token.getText()) && --depth == 0) {
				Token after = next(tokens, i);
				return after != null && java.util.Arrays.asList(texts).contains(after.getText());
			}
		}
		return false;
	}

	// Whether the token at index stands in an object pattern: the "{" around it follows let,
	// const, or the "(" of parameters
	private static boolean isInPattern(TokenStream tokens, int index) {
		for (int i = index - 1; i >= 0; i--) {
			Token token = tokens.get(i);
			if (token.getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			String text = token.getText();
			if (text.equals("}") || text.equals(";"))
				return false;
			if (text.equals("{")) {
				Token before = previous(tokens, i);
				return before != null && (before.getText().equals("let") || before.getText().equals("const")
						|| before.getText().equals("(") || before.getText().equals(","));
			}
		}
		return false;
	}

	// Whether "extends" comes before the "{" that follows the token at index
	private static boolean extendsFollows(TokenStream tokens, int index) {
		for (int i = index + 1; i < tokens.size() && i < index + 20; i++) {
			String text = tokens.get(i).getText();
			if (text == null || text.equals("{"))
				return false;
			if (text.equals("extends"))
				return true;
		}
		return false;
	}

	private static final String FOR_WITH_RANGE = "tinyscript's for loop goes through items: "
			+ "for (const i : range(n)) { … } counts from 0 to n - 1, range(a, b) from a to b - 1, "
			+ "range(n).reverse() from n - 1 down to 0";

	// Before these, a name can stand (const x, function f, (a, b), let x = y, [a, b], { a })
	private static final Set<String> NAME_POSITIONS = Set.of("let", "const", "function", "(", ",", "=", "[", "{");

	// 5. in 5.toFixed(2): the lexer reads the dot as part of the number
	private static boolean isNumberWithDot(IParserErrorContext context, Token token) {
		return token != null && "RULE_DOUBLE".equals(tokenName(context, token)) && token.getText().endsWith(".");
	}

	private static boolean isName(IParserErrorContext context, Token token) {
		return "RULE_ID".equals(tokenName(context, token));
	}

	private static String tokenName(IParserErrorContext context, Token token) {
		String[] names = context.getTokenNames();
		return token.getType() >= 0 && token.getType() < names.length ? names[token.getType()] : null;
	}

	private static String reservedWord(String word) {
		String hint = RESERVED_WORD_HINTS.get(word);
		return "'" + word + "' is a reserved word in tinyscript and cannot be used as a name"
				+ (hint != null ? " (" + hint + ")" : "");
	}

	// Keywords that are natural names, with why they are reserved and what to write instead
	private static final Map<String, String> RESERVED_WORD_HINTS = Map.of(
			"from", "it belongs to import … from …; e.g. source, start or origin instead",
			"as", "it belongs to import * as …; e.g. alias instead",
			"delete", "it is the operator delete o.key; e.g. remove instead",
			"new", "it is the operator new; e.g. fresh or created instead");

	// A keyword of the grammar (like from, as, import), not a name
	private static boolean isKeyword(IParserErrorContext context, Token token) {
		String[] names = context.getTokenNames();
		return token.getText() != null && token.getText().matches("[a-z]+")
				&& token.getType() >= 0 && token.getType() < names.length && names[token.getType()].startsWith("'");
	}

	/**
	 * ... is only allowed for rest parameters; the message depends on where else it stands:
	 * in a pattern, in an array or object literal, or in a call.
	 */
	private static String spreadOrRest(TokenStream tokens, int index) {
		int open = openingBracket(tokens, index);
		String bracket = open >= 0 ? tokens.get(open).getText() : "";
		Token before = open >= 0 ? previous(tokens, open) : null;
		boolean inDeclaration = before != null && Set.of("let", "const").contains(before.getText());
		if (bracket.equals("{") && inDeclaration)
			return "Rest elements (...) in object patterns are not supported: take the properties you need, e.g. const { x, y } = o;";
		if (bracket.equals("{"))
			return "Spread (...) in object literals is not supported: copy the properties with Object.assign, e.g. Object.assign({}, o, { y: 2 })";
		return "... is only allowed in calls (f(...items)), array literals ([...a, x]), and as the last parameter or the last element of an array pattern ([first, ...rest])";
	}

	/**
	 * A comma without an element before it: [1, , 2] or [, 2] (an empty element of an array in
	 * Javascript), const [, b] = … (skipping an element in a pattern) or f(, 1).
	 */
	private static String emptyElement(TokenStream tokens, int index) {
		int open = openingBracket(tokens, index);
		String bracket = open >= 0 ? tokens.get(open).getText() : "";
		Token before = open >= 0 ? previous(tokens, open) : null;
		boolean inDeclaration = before != null && Set.of("let", "const").contains(before.getText());
		if (bracket.equals("[") && inDeclaration)
			return "A pattern cannot skip elements: give each element a name";
		if (bracket.equals("["))
			return "Arrays have no empty elements in tinyscript: write undefined, e.g. [1, undefined, 2]";
		return "Unexpected ',': an element is missing before it";
	}

	// The index of the bracket ( [ or { that encloses the token at index, -1 if there is none
	private static int openingBracket(TokenStream tokens, int index) {
		int depth = 0;
		for (int i = index - 1; i >= 0; i--) {
			String text = tokens.get(i).getText();
			if (text == null || tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			if (text.equals(")") || text.equals("]") || text.equals("}"))
				depth++;
			else if (text.equals("(") || text.equals("[") || text.equals("{")) {
				if (depth == 0)
					return i;
				depth--;
			}
		}
		return -1;
	}

	// Whether the token at index is inside the parentheses of for ( ... )
	private static boolean isInForHeader(TokenStream tokens, int index) {
		int open = openingParenthesis(tokens, index);
		Token before = open >= 0 ? previous(tokens, open) : null;
		return before != null && before.getText().equals("for");
	}

	private static boolean isInParentheses(TokenStream tokens, int index) {
		return openingParenthesis(tokens, index) >= 0;
	}

	// The index of the "(" that encloses the token at index, -1 if there is none in the statement
	private static int openingParenthesis(TokenStream tokens, int index) {
		int depth = 0;
		for (int i = index - 1; i >= 0; i--) {
			String text = tokens.get(i).getText();
			if (text == null || tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			if (text.equals(")"))
				depth++;
			else if (text.equals("(")) {
				if (depth == 0)
					return i;
				depth--;
			}
			else if (depth == 0 && (text.equals("{") || text.equals("}")))
				return -1;
		}
		return -1;
	}

	private static final String TRAILING_COMMA = "A comma after the last element is only allowed in array and object literals";
	private static final String PATTERN_DEFAULT = "Only a name can have a default, not a pattern: give the parameter a name and take it apart in the function";

	/**
	 * Mistakes in the parameters of an arrow function, (a, b,) => … or ({ x } = {}) => …: the
	 * parser tries an arrow function only if its parameters are correct, otherwise it reads them
	 * as an expression in parentheses and reports an error somewhere in it, or at the =>.
	 */
	private static String arrowParametersHint(TokenStream tokens, int index, String text, String before) {
		int open = text.equals("=>") && before.equals(")")
				? matchingBracket(tokens, previous(tokens, index).getTokenIndex(), -1)
				: enclosingParenthesis(tokens, index);
		if (open < 0)
			return null;
		int close = matchingBracket(tokens, open, 1);
		Token arrow = close >= 0 ? next(tokens, close) : null;
		if (arrow == null || !"=>".equals(arrow.getText()))
			return null;
		if (",".equals(previous(tokens, close).getText()))
			return TRAILING_COMMA;
		int depth = 0;
		for (int i = open + 1; i < close; i++) {
			String t = tokens.get(i).getChannel() == Token.DEFAULT_CHANNEL ? tokens.get(i).getText() : "";
			if (OPENING.contains(t))
				depth++;
			else if (CLOSING.contains(t)) {
				depth--;
				Token after = next(tokens, i);
				if (depth == 0 && !t.equals(")") && after != null && "=".equals(after.getText()))
					return PATTERN_DEFAULT;
			}
		}
		return null;
	}

	// As the validator says for [a, b] = [b, a]; as a statement
	private static final String NO_PATTERN_ASSIGNMENT = "Patterns can only declare variables (const [a, b] = pair;), not assign to"
			+ " existing ones: assign one by one, with a temporary variable to swap";

	// Whether token can be the last one of an expression: a name, a literal, ) or ]
	private static boolean endsAnExpression(IParserErrorContext context, Token token) {
		String name = tokenName(context, token);
		return "RULE_ID".equals(name) || "RULE_DOUBLE".equals(name) || "RULE_STRING".equals(name)
				|| Set.of(")", "]", "true", "false", "null", "undefined", "this").contains(token.getText());
	}

	private static final Set<String> ASSIGNMENT_OPERATORS = Set.of("=", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<=", ">>=");

	/**
	 * An assignment where an expression goes on: it is a statement of its own (x = …;), as i++;
	 * is. The grammar allows one only in an ExpressionStatement, so the parser stops at the
	 * operator: in a condition (if (x = 2), a typo for ==), in the body of an arrow function
	 * without a block (x => sum += x), or elsewhere (a = b = 1, f(x = 1), return x = 1).
	 */
	private static String assignmentHint(TokenStream tokens, int index, String operator) {
		Token previous = previous(tokens, index);
		// ({ x } = point); [a, b] = [b, a] in an expression
		if (operator.equals("=") && previous != null && (previous.getText().equals("]") || previous.getText().equals("}")))
			return NO_PATTERN_ASSIGNMENT;
		if (followsArrow(tokens, index))
			return "An assignment is a statement: an arrow function that assigns needs a block, x => { … }";
		if (operator.equals("=") && isInCondition(tokens, index))
			return "'=' assigns a value: to compare, write ==; to assign, write the assignment as a statement of its own before it";
		return "An assignment is a statement of its own (x = …;), not part of an expression";
	}

	// Whether a => comes before index in the same expression (not in an enclosing bracket)
	private static boolean followsArrow(TokenStream tokens, int index) {
		int depth = 0;
		for (int i = index - 1; i >= 0; i--) {
			Token token = tokens.get(i);
			if (token.getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			String text = token.getText();
			if (CLOSING.contains(text))
				depth++;
			else if (OPENING.contains(text)) {
				if (depth-- == 0)
					return false;
			}
			else if (depth == 0 && (text.equals(",") || text.equals(";")))
				return false;
			else if (depth == 0 && text.equals("=>"))
				return true;
		}
		return false;
	}

	// Whether index is inside the parentheses of if (…) or while (…), also nested ones
	private static boolean isInCondition(TokenStream tokens, int index) {
		int depth = 0;
		for (int i = index - 1; i >= 0; i--) {
			Token token = tokens.get(i);
			if (token.getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			String text = token.getText();
			if (text.equals(")"))
				depth++;
			else if (text.equals("(")) {
				if (depth > 0)
					depth--;
				else {
					Token before = previous(tokens, i);
					if (before != null && (before.getText().equals("if") || before.getText().equals("while")))
						return true;
				}
			}
			else if (depth == 0 && (text.equals(";") || text.equals("{") || text.equals("}")))
				return false;
		}
		return false;
	}

	private static final Set<String> OPENING = Set.of("(", "[", "{");
	private static final Set<String> CLOSING = Set.of(")", "]", "}");

	// The index of the bracket that matches the one at index, searching forward (direction 1) or
	// backward (-1) over all kinds of brackets; -1 if there is none
	private static int matchingBracket(TokenStream tokens, int index, int direction) {
		int depth = 0;
		for (int i = index; i >= 0 && i < tokens.size(); i += direction) {
			if (tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL || tokens.get(i).getText() == null)
				continue;
			String t = tokens.get(i).getText();
			if ((direction > 0 ? OPENING : CLOSING).contains(t))
				depth++;
			else if ((direction > 0 ? CLOSING : OPENING).contains(t)) {
				depth--;
				if (depth == 0)
					return i;
			}
		}
		return -1;
	}

	// The index of the "(" around the token at index, over all kinds of brackets; -1 if the
	// innermost bracket around it is no "("
	private static int enclosingParenthesis(TokenStream tokens, int index) {
		int depth = 0;
		for (int i = index - 1; i >= 0; i--) {
			if (tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL || tokens.get(i).getText() == null)
				continue;
			String t = tokens.get(i).getText();
			if (CLOSING.contains(t))
				depth++;
			else if (OPENING.contains(t)) {
				if (depth == 0)
					return t.equals("(") ? i : -1;
				depth--;
			}
		}
		return -1;
	}

	private static String textBefore(TokenStream tokens, int index) {
		Token token = previous(tokens, index);
		return token != null ? token.getText() : null;
	}

	private static Token previous(TokenStream tokens, int index) {
		for (int i = index - 1; i >= 0; i--) {
			if (tokens.get(i).getChannel() == Token.DEFAULT_CHANNEL)
				return tokens.get(i);
		}
		return null;
	}

	private static Token next(TokenStream tokens, int index) {
		for (int i = index + 1; i < tokens.size(); i++) {
			if (tokens.get(i).getChannel() == Token.DEFAULT_CHANNEL)
				return tokens.get(i);
		}
		return null;
	}

	private static final Pattern MISSING = Pattern.compile("missing (.+) at (.+)");
	private static final Pattern MISMATCHED = Pattern.compile("(?:mismatched|extraneous) input (.+) expecting (.+)");
	private static final Pattern NO_VIABLE_ALTERNATIVE = Pattern.compile("no viable alternative at input (.+)");

	/**
	 * The ANTLR messages in plain words: "missing ';' at 'print'" becomes "Missing ';' before 'print'".
	 */
	static String inPlainWords(String message) {
		// The lexer reached the end of the input inside a template string
		if (message.equals("mismatched character '<EOF>' expecting '`'"))
			return "A template string needs a closing `";
		Matcher m = MISSING.matcher(message);
		if (m.matches())
			return m.group(2).equals("'<EOF>'") ? "Missing " + name(m.group(1)) + " at the end of the input"
					: "Missing " + name(m.group(1)) + " before " + m.group(2);
		m = MISMATCHED.matcher(message);
		if (m.matches())
			return (m.group(1).equals("'<EOF>'") ? UNEXPECTED_END : "Unexpected " + m.group(1)) + ", expected " + name(m.group(2));
		m = NO_VIABLE_ALTERNATIVE.matcher(message);
		if (m.matches())
			return m.group(1).equals("'<EOF>'") ? UNEXPECTED_END : "Unexpected " + m.group(1);
		return message;
	}

	private static String name(String token) {
		return TOKEN_NAMES.getOrDefault(token, token);
	}

}
