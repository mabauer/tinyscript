package de.mkbauer.tinyscript.parser;

import org.antlr.runtime.CharStream;
import org.antlr.runtime.RecognizerSharedState;
import org.antlr.runtime.Token;

import de.mkbauer.tinyscript.parser.antlr.lexer.InternalTinyscriptLexer;

/**
 * The lexer of the parser: the generated one, plus the tokens of template strings, which need
 * state (see {@link TemplateTokens}). Bound in TinyscriptRuntimeModule.
 */
public class TemplateLexer extends InternalTinyscriptLexer {

	private final TemplateTokens templates = new TemplateTokens(RULE_TEMPLATE_FULL, RULE_TEMPLATE_HEAD,
			RULE_TEMPLATE_MIDDLE, RULE_TEMPLATE_TAIL);

	public TemplateLexer() {
	}

	public TemplateLexer(CharStream input) {
		super(input);
	}

	public TemplateLexer(CharStream input, RecognizerSharedState state) {
		super(input, state);
	}

	@Override
	public Token nextToken() {
		if (input != null && templates.startsTemplate(input))
			return templates.read(input);
		Token token = super.nextToken();
		templates.track(token);
		return token;
	}

	@Override
	public void reset() {
		super.reset();
		templates.reset();
	}

	@Override
	public String getErrorMessage(Token token) {
		if (TemplateTokens.isUnterminated(token))
			return TemplateTokens.UNTERMINATED;
		return super.getErrorMessage(token);
	}
}
