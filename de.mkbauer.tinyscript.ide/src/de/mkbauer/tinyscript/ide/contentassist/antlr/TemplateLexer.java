package de.mkbauer.tinyscript.ide.contentassist.antlr;

import org.antlr.runtime.CharStream;
import org.antlr.runtime.RecognizerSharedState;
import org.antlr.runtime.Token;

import de.mkbauer.tinyscript.ide.contentassist.antlr.lexer.InternalTinyscriptLexer;
import de.mkbauer.tinyscript.parser.TemplateTokens;

/**
 * The lexer of content assist: the generated one, plus the tokens of template strings, as the
 * parser's lexer (de.mkbauer.tinyscript.parser.TemplateLexer). Bound in TinyscriptIdeModule
 * and TinyscriptUiModule.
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
}
