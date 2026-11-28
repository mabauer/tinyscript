package de.mkbauer.tinyscript.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.testing.InjectWith;
import org.eclipse.xtext.testing.extensions.InjectionExtension;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import com.google.inject.Inject;

import de.mkbauer.tinyscript.tests.TinyscriptInjectorProvider;
import de.mkbauer.tinyscript.interpreter.TSValue;
import de.mkbauer.tinyscript.ts.BinaryExpression;
import de.mkbauer.tinyscript.ts.Expression;
import de.mkbauer.tinyscript.ts.ExpressionStatement;
import de.mkbauer.tinyscript.ts.Identifier;
import de.mkbauer.tinyscript.ts.NumberLiteral;
import de.mkbauer.tinyscript.ts.Reference;
import de.mkbauer.tinyscript.ts.Statement;
import de.mkbauer.tinyscript.ts.Tinyscript;
import de.mkbauer.tinyscript.ts.Unary;
import de.mkbauer.tinyscript.ts.util.TsSwitch;

@ExtendWith(InjectionExtension.class)
@InjectWith(TinyscriptInjectorProvider.class)
public class AssociativityTest {
	
	@Inject
	ParseHelper<Tinyscript> parser;
	
	private TsSwitch<String> stringRepr = new TsSwitch<String>() {
		
		@Override
		public String caseExpressionStatement(ExpressionStatement object) {
			return doSwitch(object.getExpr());
		}
		
		public String caseBinaryExpression(BinaryExpression expr) {
			String result = "(" + doSwitch(expr.getLeft()) + expr.getOp().getLiteral() + doSwitch(expr.getRight()) + ")";
			return result;
		}

		@Override
		public String caseUnary(Unary object) {
			return doSwitch(object.getExpr());
		}

		@Override
		public String caseReference(Reference object) {
			return doSwitch(object.getId());
		}
		
		@Override
		public String caseIdentifier(Identifier object) {
			return object.getName();
		}

		@Override
		public String caseNumberLiteral(NumberLiteral object) {	
			TSValue value = TSValue.of(object.getValue());
			return value.asString();
		}

		@Override
		public String defaultCase(EObject object) {
			return object.getClass().getSimpleName();
		}
		
	};
	
	String stringRepr(EObject expr) {
		return stringRepr.doSwitch(expr);
	}

	ExpressionStatement parseExpression(String line) {
		Tinyscript ast = null;
		try {
			 ast = (Tinyscript)parser.parse(line);
		}
		catch (Exception e) {
			fail("Syntax error in: " + line);
			e.printStackTrace();
		}
		EList<Statement> statements = ast.getGlobal().getStatements();
		ExpressionStatement expr = (ExpressionStatement)statements.get(statements.size()-1);
		return expr;
	}
	
	void assertStringRepr(String line, String expected) {
		assertEquals(stringRepr(parseExpression(line)), expected);
	}
	
	@Test
	public void testMultiplication() {
		// Multiplication should be left-associative
		assertStringRepr("1*2*3", "((1*2)*3)");
	}
	
	@Test
	public void testAssignment() {
		// An assignment binds loosest; it is a statement, so it cannot be chained (x=y=z)
		assertStringRepr("let x,y,z; x=y+z", "(x=(y+z))");
	}

}
