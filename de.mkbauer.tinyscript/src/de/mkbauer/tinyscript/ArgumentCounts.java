package de.mkbauer.tinyscript;

import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.nodemodel.ICompositeNode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;

import de.mkbauer.tinyscript.ts.BinaryExpression;
import de.mkbauer.tinyscript.ts.CallOrPropertyAccess;
import de.mkbauer.tinyscript.ts.CallOrPropertyAccessSuffix;
import de.mkbauer.tinyscript.ts.CallSuffix;
import de.mkbauer.tinyscript.ts.ClassDeclaration;
import de.mkbauer.tinyscript.ts.ClassMethod;
import de.mkbauer.tinyscript.ts.DotPropertyAccessSuffix;
import de.mkbauer.tinyscript.ts.Expression;
import de.mkbauer.tinyscript.ts.FunctionDeclaration;
import de.mkbauer.tinyscript.ts.FunctionDefinition;
import de.mkbauer.tinyscript.ts.Identifier;
import de.mkbauer.tinyscript.ts.ImportStatement;
import de.mkbauer.tinyscript.ts.NewExpression;
import de.mkbauer.tinyscript.ts.Reference;
import de.mkbauer.tinyscript.ts.SpreadElement;
import de.mkbauer.tinyscript.ts.Tinyscript;
import de.mkbauer.tinyscript.ts.VariableStatement;

/**
 * The number of arguments of a call: a parameter without a default needs an argument (too few
 * is an error, not undefined), and more arguments than parameters are an error unless there is
 * a rest parameter. Checked before the run where the callee cannot change (a function
 * declaration, a const with a function, new of a class; also an imported one, when the module
 * is loaded), otherwise at the call (the interpreter, the generated code). Callbacks of builtins
 * get their arguments as in Javascript (map: item, index, array) and may use fewer.
 */
public final class ArgumentCounts {

	private ArgumentCounts() {
	}

	/** The parameters that need an argument: those before the first default (as f.length) */
	public static int required(FunctionDefinition function) {
		int required = 0;
		for (Expression param : function.getParams()) {
			if (param instanceof Identifier name && name.getDefaultValue() != null)
				break;
			required++;
		}
		return required;
	}

	public static String arguments(int count) {
		return count == 1 ? "1 argument" : count + " arguments";
	}

	/** The message for too few arguments: area needs 2 arguments, not 1 */
	public static String tooFew(String name, int required, int count) {
		return name + " needs " + arguments(required) + ", not " + count;
	}

	/**
	 * The message for a call of {@code function} (null: a class without a constructor) with
	 * {@code count} arguments, or null if they fit.
	 */
	public static String check(String name, FunctionDefinition function, int count) {
		int required = function != null ? required(function) : 0;
		if (count < required)
			return tooFew(name, required, count);
		if (function != null && function.getRest() != null)
			return null;
		int max = function != null ? function.getParams().size() : 0;
		if (count > max)
			return tooMany(name, max, count);
		return null;
	}

	/** The message for too many arguments: area takes 2 arguments, not 3 */
	public static String tooMany(String name, int max, int count) {
		return name + " takes " + (max == 0 ? "no arguments" : arguments(max)) + ", not " + count;
	}

	/** The most arguments {@code function} takes (null: a class without a constructor), -1 for any number */
	public static int max(FunctionDefinition function) {
		if (function == null)
			return 0;
		return function.getRest() != null ? -1 : function.getParams().size();
	}

	/** A callee whose parameters are known before the run; function is null for a class without a constructor */
	public record Callee(FunctionDefinition function) {
	}

	/**
	 * The function that a name stands for, if it cannot change: a function declaration, a const
	 * with a function expression or arrow function, or (after new) the constructor of a class.
	 * Null if it is not known.
	 */
	public static Callee callee(Identifier id, boolean constructor) {
		EObject container = id.eContainer();
		if (container instanceof FunctionDeclaration declaration && declaration.getId() == id)
			return new Callee(declaration);
		if (container instanceof ClassDeclaration declaration && declaration.getId() == id) {
			if (!constructor)
				return null;
			return new Callee(declaration.getMethods().stream()
					.filter(m -> "constructor".equals(TinyscriptModelUtil.propertyKey(m.getName())))
					.map(ClassMethod::getFunction).findFirst().orElse(null));
		}
		if (container instanceof BinaryExpression declaration && declaration.getLeft() == id
				&& declaration.getRight() instanceof FunctionDefinition function && !(function instanceof FunctionDeclaration)
				&& declaration.eContainer() instanceof VariableStatement statement && "const".equals(statement.getKind()))
			return new Callee(function);
		return null;
	}

	public static boolean hasSpread(List<Expression> arguments) {
		return arguments.stream().anyMatch(argument -> argument instanceof SpreadElement);
	}

	/**
	 * Checks the calls in {@code importer} of the functions and classes that {@code importStatement}
	 * imports from {@code module} (by name, or through the namespace: geo.area(1)).
	 *
	 * @throws TinyscriptSyntaxError at the first call that does not fit
	 */
	public static void checkImportedCalls(ImportStatement importStatement, Tinyscript module) {
		Tinyscript importer = EcoreUtil2.getContainerOfType(importStatement, Tinyscript.class);
		for (CallOrPropertyAccess call : EcoreUtil2.getAllContentsOfType(importer, CallOrPropertyAccess.class)) {
			boolean constructor = call.getExpr() instanceof NewExpression;
			List<Expression> arguments;
			String name;
			if (call.getSuffix() instanceof CallSuffix suffix) {
				// area(1), new Box(1)
				arguments = suffix.getArguments();
				Expression callee = constructor ? ((NewExpression) call.getExpr()).getExpr() : call.getExpr();
				name = callee instanceof Reference reference && reference.getId() != null
						&& importStatement.getNames().contains(reference.getId()) ? reference.getId().getName() : null;
			}
			else if (call.getSuffix() instanceof CallOrPropertyAccessSuffix suffix && suffix.getCall() != null && !constructor) {
				// geo.area(1)
				arguments = suffix.getCall().getArguments();
				name = importStatement.getNamespace() != null && call.getExpr() instanceof Reference reference
						&& reference.getId() == importStatement.getNamespace()
						&& suffix.getProperty() instanceof DotPropertyAccessSuffix dot && dot.getKey() != null
						? dot.getKey().getName() : null;
			}
			else
				continue;
			if (name == null || hasSpread(arguments))
				continue;
			Identifier exported = TinyscriptModelUtil.exportedIdentifiers(module).stream()
					.filter(id -> id.getName().equals(name)).findFirst().orElse(null);
			Callee known = exported != null ? callee(exported, constructor) : null;
			if (known == null)
				continue;
			String message = check((constructor ? "new " : "") + name, known.function(), arguments.size());
			if (message != null)
				throw syntaxError(message, call);
		}
	}

	// As an error found before the run: message in file:line:column, with the source line
	private static TinyscriptSyntaxError syntaxError(String message, EObject node) {
		ICompositeNode n = NodeModelUtils.findActualNodeFor(node);
		String file = node.eResource().getURI().isFile() ? node.eResource().getURI().toFileString() : node.eResource().getURI().toString();
		String text = n.getRootNode().getText();
		int offset = n.getOffset();
		int column = offset - (text.lastIndexOf('\n', offset - 1) + 1) + 1;
		return new TinyscriptSyntaxError(message + " in " + file + ":" + n.getStartLine() + ":" + column, file, n.getStartLine(), column, text);
	}
}
