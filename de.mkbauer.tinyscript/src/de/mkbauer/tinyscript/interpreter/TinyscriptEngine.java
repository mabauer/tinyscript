package de.mkbauer.tinyscript.interpreter;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.xtext.resource.XtextResourceSet;

import de.mkbauer.tinyscript.TSStacktraceElement;
import de.mkbauer.tinyscript.TinyscriptAssertationError;
import de.mkbauer.tinyscript.Operators;
import de.mkbauer.tinyscript.TinyscriptModelUtil;
import de.mkbauer.tinyscript.ArgumentCounts;
import de.mkbauer.tinyscript.TinyscriptRuntimeException;
import de.mkbauer.tinyscript.ts.ArrayInitializer;
import de.mkbauer.tinyscript.ts.ArrayPattern;
import de.mkbauer.tinyscript.ts.AssertStatement;
import de.mkbauer.tinyscript.ts.BinaryExpression;
import de.mkbauer.tinyscript.ts.BinaryOperator;
import de.mkbauer.tinyscript.ts.IncrementOperator;
import de.mkbauer.tinyscript.ts.UnaryOperator;
import de.mkbauer.tinyscript.ts.Block;
import de.mkbauer.tinyscript.ts.BlockStatement;
import de.mkbauer.tinyscript.ts.BooleanLiteral;
import de.mkbauer.tinyscript.ts.BreakStatement;
import de.mkbauer.tinyscript.ts.ConditionalExpression;
import de.mkbauer.tinyscript.ts.ContinueStatement;
import de.mkbauer.tinyscript.ts.ObjectPattern;
import de.mkbauer.tinyscript.ts.Pattern;
import de.mkbauer.tinyscript.ts.SpreadElement;
import de.mkbauer.tinyscript.ts.ThrowStatement;
import de.mkbauer.tinyscript.ts.CallOrPropertyAccess;
import de.mkbauer.tinyscript.ts.CallOrPropertyAccessSuffix;
import de.mkbauer.tinyscript.ts.CallSuffix;
import de.mkbauer.tinyscript.ts.ElseStatement;
import de.mkbauer.tinyscript.ts.Expression;
import de.mkbauer.tinyscript.ts.ExpressionStatement;
import de.mkbauer.tinyscript.ts.ForStatement;
import de.mkbauer.tinyscript.ts.FunctionDefinition;
import de.mkbauer.tinyscript.ts.FunctionDeclaration;
import de.mkbauer.tinyscript.ts.GroupingExpression;
import de.mkbauer.tinyscript.ts.Identifier;
import de.mkbauer.tinyscript.ts.ImportStatement;
import de.mkbauer.tinyscript.ts.IfStatement;
import de.mkbauer.tinyscript.ts.IterableForExpression;
import de.mkbauer.tinyscript.ts.NewExpression;
import de.mkbauer.tinyscript.ts.NullObject;
import de.mkbauer.tinyscript.ts.UndefinedLiteral;
import de.mkbauer.tinyscript.ts.NumberLiteral;
import de.mkbauer.tinyscript.ts.ObjectInitializer;
import de.mkbauer.tinyscript.ts.PropertyAccessSuffix;
import de.mkbauer.tinyscript.ts.ComputedPropertyAccessSuffix;
import de.mkbauer.tinyscript.ts.DotPropertyAccessSuffix;
import de.mkbauer.tinyscript.ts.PropertyAssignment;
import de.mkbauer.tinyscript.ts.PropertyName;
import de.mkbauer.tinyscript.ts.Reference;
import de.mkbauer.tinyscript.ts.ReturnStatement;
import de.mkbauer.tinyscript.ts.Statement;
import de.mkbauer.tinyscript.ts.StringLiteral;
import de.mkbauer.tinyscript.ts.TemplateLiteral;
import de.mkbauer.tinyscript.ts.Tinyscript;
import de.mkbauer.tinyscript.ts.TsFactory;
import de.mkbauer.tinyscript.ts.TsPackage;
import de.mkbauer.tinyscript.ts.Unary;
import de.mkbauer.tinyscript.ts.VariableStatement;
import de.mkbauer.tinyscript.ts.WhileStatement;
import de.mkbauer.tinyscript.ts.TryStatement;
import de.mkbauer.tinyscript.ts.CatchClause;
import de.mkbauer.tinyscript.ts.ClassDeclaration;
import de.mkbauer.tinyscript.ts.InterfaceDeclaration;
import de.mkbauer.tinyscript.ts.ClassMethod;
import de.mkbauer.tinyscript.runtime.Print;
import de.mkbauer.tinyscript.scoping.SharedGlobals;
import de.mkbauer.tinyscript.runtime.array.ArrayConstructor;
import de.mkbauer.tinyscript.runtime.number.NumberFunctions;
import de.mkbauer.tinyscript.runtime.range.RangeFunction;
import de.mkbauer.tinyscript.runtime.range.RangeObject;
import de.mkbauer.tinyscript.runtime.io.LinesObject;
import de.mkbauer.tinyscript.runtime.array.ArrayObject;
import de.mkbauer.tinyscript.runtime.collection.MapConstructor;
import de.mkbauer.tinyscript.runtime.error.ErrorConstructor;
import de.mkbauer.tinyscript.runtime.error.ErrorObject;
import de.mkbauer.tinyscript.runtime.collection.MapObject;
import de.mkbauer.tinyscript.runtime.collection.SetConstructor;
import de.mkbauer.tinyscript.runtime.collection.SetObject;
import de.mkbauer.tinyscript.runtime.string.StringObject;
import de.mkbauer.tinyscript.runtime.function.FunctionConstructor;
import de.mkbauer.tinyscript.runtime.json.JsonObject;
import de.mkbauer.tinyscript.runtime.math.MathObject;
import de.mkbauer.tinyscript.runtime.object.ObjectConstructor;
import de.mkbauer.tinyscript.runtime.string.StringConstructor;
import de.mkbauer.tinyscript.runtime.system.SystemObject;


/**
 * Evaluates expressions of the Tinyscript language.
 * @author markus.bauer
 *
 */
public class TinyscriptEngine {
	
	private static final String BUILTINSFILE = "__builtins.tys";

	private XtextResourceSet resourceSet;
	
	private ExecutionContext currentContext;
	private GlobalExecutionContext globalContext;
	
	private Deque<ExecutionContext> contextStack;
	
	private Map<Block, LexicalEnvironment> lexicalEnvironments;
	
	private TSObject objectPrototype;
	// Number.prototype: the methods of numbers (toFixed, toString)
	private TSObject numberPrototype;
	
	private OutputStream stdOut; 

	// Where std:io reads lines (null: System.in, once a script reads)
	private StandardInput stdIn;
	
	private boolean sandboxed = true; 

	// Modules: how imports are resolved (null: no imports), and the modules loaded so far
	private ModuleLoader moduleLoader;
	private final Map<URI, ModuleExports> loadedModules = new HashMap<>();
	private final Deque<URI> modulesBeingLoaded = new ArrayDeque<>();

	private final Map<URI, Tinyscript> moduleScripts = new HashMap<>();
	
	protected int callDepth;
	private ResourceMonitor resourceMonitor;

	// Set by interrupt() from another thread (e.g. Ctrl-C); checked at each statement and call
	private volatile boolean interruptRequested;
	
	public TinyscriptEngine(XtextResourceSet resourceSet) {
		this.resourceSet = resourceSet;
		initialize();
	}
	
	public TinyscriptEngine(XtextResourceSet resourceSet, ResourceMonitor resourceMonitor) {
		this.resourceSet = resourceSet;
		this.resourceMonitor = resourceMonitor;
		initialize();
	}
	
	public ResourceMonitor getResourceMonitor() {
		return resourceMonitor;
	}
		
	private void initialize() {	
		
		if (resourceMonitor != null)
			resourceMonitor.start();
		
		objectPrototype = new TSObject(this);
		
		globalContext = new GlobalExecutionContext(this);
		recordObjectCreation(globalContext.getGlobalObject());
		
		currentContext = globalContext;
		contextStack = new ArrayDeque<ExecutionContext>();
		lexicalEnvironments = new HashMap<Block, LexicalEnvironment>();
				 
		TSObject globalObject = globalContext.getGlobalObject();
		
		globalObject.setPrototype(objectPrototype);

		// Caveat: Object needs to be initialized first!
		// TSObject.defineDefaultProperty(globalObject, "Object", new ObjectObject(this));
		ObjectConstructor objectconstructor = new ObjectConstructor(this);
		objectconstructor.initialize();
		addIdentifierToBuiltins("Object");

		addToGlobalObject("Function", new FunctionConstructor(this));
		addToGlobalObject("String", new StringConstructor(this));
		addToGlobalObject("Array", new ArrayConstructor(this));
		addToGlobalObject("Map", new MapConstructor(this));
		addToGlobalObject("Set", new SetConstructor(this));
		ErrorConstructor error = new ErrorConstructor(this);
		addToGlobalObject("Error", error);
		typeErrorConstructor = new ErrorConstructor(this, ErrorConstructor.TYPE_ERROR, error);
		addToGlobalObject(ErrorConstructor.TYPE_ERROR, typeErrorConstructor);

		BuiltinFunction number = NumberFunctions.createNumber(this);
		numberPrototype = (TSObject) number.get("prototype");
		addToGlobalObject("Number", number);
		addToGlobalObject("parseInt", NumberFunctions.createParseInt(this));
		addToGlobalObject("parseFloat", NumberFunctions.createParseFloat(this));
		addToGlobalObject("isNaN", NumberFunctions.createIsNaN(this));
		addToGlobalObject("Math", new MathObject(this));
		addToGlobalObject("JSON", new JsonObject(this));
		addToGlobalObject("range", RangeFunction.create(this));
		addValueToGlobalObject("Infinity", Double.POSITIVE_INFINITY);
		addValueToGlobalObject("NaN", Double.NaN);
		addToGlobalObject("System", new SystemObject(this));
		addToGlobalObject("print", Print.create(this));
		freezeBuiltins();

		if (resourceMonitor != null)
			resourceMonitor.stop();
	}

	/**
	 * Builtins cannot be replaced or extended: freezes everything the globals reach through their
	 * properties and prototypes (Math and Math.sqrt, Array and Array.prototype, Object.prototype
	 * …), but not the global object itself (it holds the script's top-level names in the REPL)
	 * and no arrays (System.args is a value for the script).
	 */
	private void freezeBuiltins() {
		Set<TSObject> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		ArrayDeque<TSObject> pending = new ArrayDeque<>();
		TSObject globalObject = globalContext.getGlobalObject();
		for (TSPropertyDescriptor property : globalObject.properties.values()) {
			if (property.getValue() instanceof TSObject builtin && builtin != globalObject)
				pending.push(builtin);
		}
		while (!pending.isEmpty()) {
			TSObject object = pending.pop();
			if (!seen.add(object) || object instanceof ArrayObject)
				continue;
			object.freeze();
			for (TSPropertyDescriptor property : object.properties.values()) {
				if (property.getValue() instanceof TSObject value && value != globalObject)
					pending.push(value);
			}
			if (object.getPrototype() != null)
				pending.push(object.getPrototype());
		}
	}
	
	/**
	 * Sets System.args, the arguments of the script (e.g. from the command line).
	 */
	public void setScriptArguments(List<String> arguments) {
		((SystemObject) globalContext.getGlobalObject().get("System")).setArguments(arguments);
	}

	private void addIdentifierToBuiltins(String name) {
		TsFactory factory = TsFactory.eINSTANCE;
		Identifier id = factory.createIdentifier();
		id.setName(name);
		URI builtinsUri = URI.createURI(BUILTINSFILE);
		Resource builtinsResource = resourceSet.getResource(builtinsUri, false);
		if (builtinsResource == null) {
			builtinsResource = resourceSet.createResource(builtinsUri);
			SharedGlobals.share(builtinsResource);
		}
		builtinsResource.getContents().add(id);
	}
	
	private void addValueToGlobalObject(String name, double value) {
		globalContext.getGlobalObject().defineDefaultProperty(name, value);
		addIdentifierToBuiltins(name);
	}

	private void addToGlobalObject(String name, TSObject value) {
		TSObject globalObject = globalContext.getGlobalObject();
		globalObject.defineDefaultProperty(name, value);
		addIdentifierToBuiltins(name);	
	}
	
	public void defineStdOut(OutputStream os) {
		stdOut = os;	
	}
	
	public OutputStream getStdOut() {
		return stdOut;
	}

	/**
	 * The standard input of std:io: the lines of {@code in} (UTF-8); a prompt goes to stdout.
	 */
	public void defineStdIn(InputStream in) {
		stdIn = new StreamStandardInput(in, this::getStdOut);
	}

	/**
	 * Reads the lines of std:io from {@code input}, e.g. with line editing.
	 */
	public void defineStdIn(StandardInput input) {
		stdIn = input;
	}

	/**
	 * The standard input of std:io; System.in unless defined otherwise.
	 */
	public StandardInput getStdIn() {
		if (stdIn == null)
			defineStdIn(System.in);
		return stdIn;
	}

	public boolean isSandboxed() {
		return sandboxed;
	}

	public void setSandboxed(boolean sandboxed) {
		this.sandboxed = sandboxed;
	}

	/**
	 * Enables imports: {@code loader} resolves the paths of imports to modules.
	 */
	public void setModuleLoader(ModuleLoader loader) {
		this.moduleLoader = loader;
	}

	public TSObject getDefaultPrototype() {
		return objectPrototype;
	}
	
	// TypeError: throw of one of its objects is a programming error (caseThrowStatement)
	private ErrorConstructor typeErrorConstructor;

	public BuiltinConstructor getConstructor(String name) {
		if (globalContext.get(name) instanceof BuiltinConstructor ctor)
			return ctor;
		throw new TinyscriptRuntimeException("Could not find constructor " + name);
	}
	
	/**
	 * A builtin function that takes exactly {@code length} arguments.
	 */
	public BuiltinFunction defineBuiltinFunction(String name, BuiltinFunctionImplementation implementation, int length) {
		return defineBuiltinFunction(name, implementation, length, length);
	}

	/**
	 * A builtin function that takes {@code minArgs} to {@code maxArgs} arguments
	 * ({@link BuiltinFunction#VARIADIC}: any number).
	 */
	public BuiltinFunction defineBuiltinFunction(String name, BuiltinFunctionImplementation implementation, int minArgs, int maxArgs) {
		BuiltinFunction function = new BuiltinFunction(this);
		function.setName(name);
		function.setLength(minArgs);
		function.setMaxArgs(maxArgs);
		function.defineImplementation(implementation);
		return function;
	}
	
	public GlobalExecutionContext getGlobalContext() {
		return globalContext;
	}

	protected ExecutionContext getCurrentContext() {
		return currentContext;
	}
    
    public TSValue execute(EObject object) {
    	try {
    		return dispatch(object);
    	}
    	catch (TinyscriptRuntimeException e) {
    		// Errors raised without a node (e.g. resource limit violations) get the innermost node being executed
    		e.attachNodeIfAbsent(object);
    		throw e;
    	}
    }

    // The kind of a node (its classifier ID) by its implementation class: cheaper than
    // object.eClass().getClassifierID(), a virtual call on every node
    private static final ClassValue<Integer> NODE_KIND = new ClassValue<Integer>() {
    	@Override
    	protected Integer computeValue(Class<?> implementation) {
    		for (Class<?> type : implementation.getInterfaces()) {
    			for (EClassifier classifier : TsPackage.eINSTANCE.getEClassifiers()) {
    				if (classifier.getInstanceClass() == type)
    					return classifier.getClassifierID();
    			}
    		}
    		return -1;
    	}
    };

    private TSValue dispatch(EObject object) {
    	if (object == null)
    		throw new NullPointerException();
    	int id = NODE_KIND.get(object.getClass());
    	switch (id) {
		case TsPackage.REFERENCE: 
			return caseReference((Reference) object);
		case TsPackage.IDENTIFIER:
			return caseIdentifier((Identifier) object);	
		case TsPackage.EXPRESSION_STATEMENT:
			return caseExpressionStatement((ExpressionStatement)object);
		case TsPackage.BINARY_EXPRESSION:
    		return caseBinaryExpression((BinaryExpression) object);
		case TsPackage.UNARY:
    		return caseUnary((Unary) object);
		case TsPackage.CALL_OR_PROPERTY_ACCESS:
    		return caseCallOrPropertyAccess((CallOrPropertyAccess) object);
		case TsPackage.PROPERTY_NAME:
    		return casePropertyName((PropertyName) object);
		case TsPackage.BLOCK, TsPackage.ARROW_EXPRESSION_BODY:
    		return caseBlock((Block) object);
		case TsPackage.VARIABLE_STATEMENT:
    		return caseVariableStatement((VariableStatement) object);
		case TsPackage.IF_STATEMENT:
    		return caseIfStatement((IfStatement) object);
		case TsPackage.ELSE_STATEMENT:
    		return caseElseStatement((ElseStatement) object);
		case TsPackage.FOR_STATEMENT:
    		return caseForStatement((ForStatement) object);
		case TsPackage.WHILE_STATEMENT:
    		return caseWhileStatement((WhileStatement) object);
		case TsPackage.BREAK_STATEMENT:
    		return caseBreakStatement((BreakStatement) object);
		case TsPackage.CONTINUE_STATEMENT:
    		return caseContinueStatement((ContinueStatement) object);
		case TsPackage.THROW_STATEMENT:
    		return caseThrowStatement((ThrowStatement) object);
		case TsPackage.TRY_STATEMENT:
    		return caseTryStatement((TryStatement) object);
		case TsPackage.CLASS_DECLARATION:
    		return caseClassDeclaration((ClassDeclaration) object);
		case TsPackage.INTERFACE_DECLARATION:
    		return caseInterfaceDeclaration((InterfaceDeclaration) object);
		case TsPackage.CONDITIONAL_EXPRESSION:
    		return caseConditionalExpression((ConditionalExpression) object);
		case TsPackage.FUNCTION_DEFINITION:
			return caseFunctionDefinition((FunctionDefinition) object);
		case TsPackage.ARROW_FUNCTION:
			return caseArrowFunction((FunctionDefinition) object);
		case TsPackage.RETURN_STATEMENT:
    		return caseReturnStatement((ReturnStatement) object);
		case TsPackage.GROUPING_EXPRESSION:
			return caseGroupingExpression((GroupingExpression) object);
		case TsPackage.NUMBER_LITERAL:
    		return caseNumberLiteral((NumberLiteral) object);
		case TsPackage.TEMPLATE_LITERAL:
			return caseTemplateLiteral((TemplateLiteral) object);
		case TsPackage.STRING_LITERAL:
    		return caseStringLiteral((StringLiteral) object);
		case TsPackage.BOOLEAN_LITERAL:
    		return caseBooleanLiteral((BooleanLiteral) object);
		case TsPackage.NEW_EXPRESSION:
    		return caseNewExpression((NewExpression) object);
		case TsPackage.NULL_OBJECT:
    		return caseNullObject((NullObject) object); 		
		case TsPackage.UNDEFINED_LITERAL:
    		return TSValue.UNDEFINED;
		case TsPackage.OBJECT_INITIALIZER:
    		return caseObjectInitializer((ObjectInitializer) object);
		case TsPackage.ARRAY_INITIALIZER:
    		return caseArrayInitializer((ArrayInitializer) object);
		case TsPackage.BLOCK_STATEMENT:
    		return caseBlockStatement((BlockStatement) object);
		case TsPackage.ASSERT_STATEMENT:
    		return caseAssertStatement((AssertStatement) object);
		case TsPackage.TINYSCRIPT:
			return caseTinyscript((Tinyscript) object);
		default:
    		return defaultCase(object);
    	}
    }

	
	public TSValue defaultCase(EObject object) {
		throw new TinyscriptUnsupportedOperationError("Unsupported script node: " + object.eClass().getName(), object);
	}
  	
	public TSValue caseTinyscript(Tinyscript object) {
		// Start from scratch!
		currentContext = globalContext;
		contextStack.clear();
		callDepth = 0;
		// An interrupt from before this script (e.g. Ctrl-C at the prompt) does not stop it
		interruptRequested = false;
		if (resourceMonitor != null)
			resourceMonitor.start();
		checkMXCpuTimeAndMemory();
			
		// The main script is the root of the import chain (to detect cycles back to it)
		modulesBeingLoaded.clear();
		modulesBeingLoaded.push(object.eResource().getURI());
		try {
			bindImports(object);
			hoistFunctionDeclarations(getLexicalEnvironment(object.getGlobal()));
			TSValue result = execute(object.getGlobal());

			if (resourceMonitor != null)
				resourceMonitor.stop();
			return result;
		}
		catch (TinyscriptRuntimeException e) {
			if (resourceMonitor != null)
				resourceMonitor.stop();
			if (e.getTinyscriptStacktrace() == null || (e.getTinyscriptStacktrace().length == 0))
				attachStackTrace(e);
			throw e;
		}
	}

	// =========================================================================
	// Modules
	// =========================================================================

	/**
	 * Binds the names imported by {@code script} in the current context: the named
	 * exports, or the whole exports object for {@code import * as m}.
	 */
	private void bindImports(Tinyscript script) {
		// Before any module runs, as in the generated code: the calls of imported functions and
		// classes fit their parameters
		for (ImportStatement importStatement : script.getImports()) {
			try {
				URI module = Modules.resolve(moduleLoader, importStatement);
				if (!Modules.isNative(module))
					ArgumentCounts.checkImportedCalls(importStatement, moduleScript(module));
			}
			catch (TinyscriptRuntimeException e) {
				e.attachNodeIfAbsent(importStatement);
				throw e;
			}
		}
		for (ImportStatement importStatement : script.getImports()) {
			try {
				ModuleExports exports = importModule(importStatement);
				if (importStatement.getNamespace() != null) {
					bindImport(importStatement.getNamespace().getName(), exports);
				}
				for (Identifier name : importStatement.getNames()) {
					if (!exports.hasOwnProperty(name.getName()))
						throw new TinyscriptReferenceError(exports.getModuleName() + " does not export \"" + name.getName() + "\"");
					bindImport(name.getName(), exports.get(name.getName()));
				}
			}
			catch (TinyscriptRuntimeException e) {
				e.attachNodeIfAbsent(importStatement);
				throw e;
			}
		}
	}

	private void bindImport(String name, TSValue value) {
		if (!currentContext.contains(name))
			currentContext.create(name);
		currentContext.store(name, value);
	}

	private ModuleExports importModule(ImportStatement importStatement) {
		URI module = Modules.resolve(moduleLoader, importStatement);
		ModuleExports exports = loadedModules.get(module);
		if (exports != null)
			return exports;
		if (modulesBeingLoaded.contains(module))
			throw Modules.cyclicImport(modulesBeingLoaded, module);
		exports = Modules.isNative(module) ? Modules.createNative(module, this, sandboxed) : executeModule(module);
		loadedModules.put(module, exports);
		return exports;
	}

	/**
	 * Loads, validates and runs a module in its own context (which only sees the builtins),
	 * and returns its exports.
	 */
	// The script of a module, loaded and validated once
	private Tinyscript moduleScript(URI module) {
		Tinyscript script = moduleScripts.get(module);
		if (script == null) {
			script = Modules.load(resourceSet, module);
			moduleScripts.put(module, script);
		}
		return script;
	}

	private ModuleExports executeModule(URI module) {
		Tinyscript script = moduleScript(module);
		modulesBeingLoaded.push(module);
		enterNewExecutionContext("module " + module.lastSegment(), globalContext);
		// A frame of its own in stack traces, like a function
		currentContext.setFunctionContext(true);
		try {
			bindImports(script);
			hoistFunctionDeclarations(getLexicalEnvironment(script.getGlobal()));
			execute(script.getGlobal());
			Map<String, TSValue> exports = new LinkedHashMap<>();
			for (Identifier name : TinyscriptModelUtil.exportedIdentifiers(script))
				exports.put(name.getName(), currentContext.lookup(name.getName()));
			return new ModuleExports(this, Modules.displayName(module), exports);
		}
		finally {
			leaveExecutionContext();
			modulesBeingLoaded.pop();
		}
	}

	public TSValue caseBlock(Block object) {
    	TSValue result = TSValue.UNDEFINED;  	
        for (Statement s : object.getStatements()) {
        	if (!(s instanceof FunctionDeclaration))
        		result = execute(s); 
        }
        return result;
    }
    
    public TSValue caseBlockStatement(BlockStatement object) {
    	return executeInBlockContext("block", object.getBlock());
    }
    
    public TSValue caseExpressionStatement(ExpressionStatement object) {
    	recordStatement();
    	if (Operators.increment(object) != null)
    		return increment(object);
    	return execute(object.getExpr());
    }

    // i++; and i--; (only statements)
    private TSValue increment(ExpressionStatement object) {
    	IncrementOperator op = Operators.increment(object);
    	return updateValue(object.getExpr(), current -> {
    		if (!(current instanceof TSNumber number))
    			throw new TinyscriptTypeError("'" + op.getLiteral() + "' needs a number, not " + current.typeOf(), object);
    		return TSValue.of(op == IncrementOperator.INCREMENT ? number.value() + 1 : number.value() - 1);
    	});
    }    
    
    public TSValue caseFunctionDefinition(FunctionDefinition object) {
    	return createFunction(object, false);
    }

    public TSValue caseArrowFunction(FunctionDefinition object) {
    	return createFunction(object, true);
    }

    /**
     * Creates a function object that closes over the current execution context.
     */
    private TSValue createFunction(FunctionDefinition definition, boolean isArrowFunction) {
    	InterpretedFunction function = new InterpretedFunction(this);
    	function.setArrowFunction(isArrowFunction);
    	function.setOuterContext(currentContext);
    	function.setAst(definition);
    	if (function.isConstructor())
    		function.createPrototypeProperty();
    	return function;
    }

    
    /**
     * class Num { ... }: creates the class (a constructor function) and its prototype with
     * the methods, which are not enumerable as in Javascript, and declares Num.
     */
    public TSValue caseClassDeclaration(ClassDeclaration declaration) {
    	recordStatement();
    	ClassObject cls = new ClassObject(this, declaration);
    	cls.setOuterContext(currentContext);
    	TSObject prototype = (TSObject) cls.getPrototypeProperty();
    	for (ClassMethod method : declaration.getMethods()) {
    		String name = TinyscriptModelUtil.propertyKey(method.getName());
    		if ("constructor".equals(name))
    			cls.setAst(method.getFunction());
    		else
    			prototype.defineDefaultProperty(name, caseFunctionDefinition(method.getFunction()));
    	}
    	for (Reference reference : declaration.getInterfaces())
    		checkImplements(declaration, prototype, execute(reference), reference);
    	declare(declaration.getId(), cls);
    	return TSValue.UNDEFINED;
    }

    // class Circle implements Shape: Circle has a method for each one of Shape, checked once when
    // the class is declared (the validator checks an interface of the same file before the run)
    private void checkImplements(ClassDeclaration declaration, TSObject prototype, TSValue value, Reference reference) {
    	String className = declaration.getId().getName();
    	String name = reference.getId() != null ? reference.getId().getName() : "this";
    	if (!(value instanceof InterfaceObject anInterface))
    		throw new TinyscriptTypeError(className + " implements " + name + ", but " + name + " is "
    				+ (value instanceof ClassObject ? "a class" : article(value)) + ", not an interface", reference);
    	List<String> missing = anInterface.getMethods().stream()
    			.filter(method -> !(prototype.get(method) instanceof Function))
    			.toList();
    	if (!missing.isEmpty())
    		throw new TinyscriptTypeError(TinyscriptModelUtil.missingMethods(className, anInterface.getName(), missing), reference);
    }

    // interface Shape { area(); }: a value with the names of the methods
    public TSValue caseInterfaceDeclaration(InterfaceDeclaration declaration) {
    	recordStatement();
    	List<String> methods = declaration.getMethods().stream()
    			.map(method -> TinyscriptModelUtil.propertyKey(method.getName()))
    			.toList();
    	declare(declaration.getId(), new InterfaceObject(this, declaration.getId().getName(), methods));
    	return TSValue.UNDEFINED;
    }

    public TSValue caseVariableStatement(VariableStatement object) {
    	recordStatement();
    	for (Expression expr : object.getVardecls()) {
        	execute(expr); 
        }
    	return TSValue.UNDEFINED;
    }
    
    // The validator ensures that return only occurs inside functions
    public TSValue caseReturnStatement(ReturnStatement object) {
    	recordStatement();
    	TSValue returnValue = (object.getExpr() != null) ? execute(object.getExpr()) : TSValue.UNDEFINED;
    	throw new TSReturnValue(returnValue);
    }
    
    public TSValue caseAssertStatement(AssertStatement object) {
    	recordStatement();
    	if (!condition(object.getCond())) {
    		throw new TinyscriptAssertationError("assert: condition is false", object);
    	}
    	return TSValue.of(true);
    }
  
    public TSValue caseIfStatement(IfStatement object) {
    	recordStatement();
    	if (condition(object.getCond()))
    		return executeInBlockContext("if", object.getThen());
    	if (object.getElse() != null)
    		return caseElseStatement(object.getElse());
    	return TSValue.UNDEFINED;
    }
    
    public TSValue caseElseStatement(ElseStatement object) {
    	if (object.getElseIf() != null)
    		return caseIfStatement(object.getElseIf());
    	return executeInBlockContext("else", object.getElse());
    }
    
    public TSValue caseForStatement(ForStatement forstmt) {
    	recordStatement();
    	return executeIterableForStatement(forstmt);
    }

    public TSValue executeIterableForStatement(ForStatement forstmt) {
    	IterableForExpression expr = forstmt.getIterableForExpr();
    	TSValue result = TSValue.UNDEFINED;
		TSValue iterable = execute(expr.getIterable());
		try {
			if (iterable instanceof ArrayObject arr) {
				// Like Javascript: sees the items that the loop body adds
				for (int i = 0; i < arr.getLength(); i++) {
					result = executeLoopIteration(forstmt, arr.item(i));
				}
				return result;
			}
			if (iterable instanceof RangeObject range) {
				// A range is lazy: count without creating its numbers
				for (double i = range.getStart(); range.contains(i); i += range.getStep()) {
					result = executeLoopIteration(forstmt, TSValue.of(i));
				}
				return result;
			}
			if (iterable instanceof LinesObject lines) {
				// The lines of the standard input as they come
				for (TSValue line = lines.next(); line != null; line = lines.next()) {
					result = executeLoopIteration(forstmt, line);
				}
				return result;
			}
			List<TSValue> items = iterableItems(iterable);
			if (items == null)
				throw new TinyscriptTypeError("for needs an array, a string, a Map, a Set or a range, not " + iterable.typeOf(), expr.getIterable());
			for (TSValue item : items) {
				result = executeLoopIteration(forstmt, item);
			}
		}
		catch (TSBreak b) {
			// leave the loop
		}
		return result;
    }

    /**
     * The items of an iterable: those of an array, the characters of a string, the values
     * of a Set or the entries [key, value] of a Map (a copy, so that a loop may change the
     * Set or Map); null if {@code value} is not iterable.
     */
    public List<TSValue> iterableItems(TSValue value) {
    	return switch (value) {
    		case ArrayObject arr -> new ArrayList<>(arr.getItems());
    		case TSString s -> characters(s.value());
    		case StringObject s -> characters(s.getValue());
    		case SetObject set -> new ArrayList<>(set.getValues());
    		case RangeObject range -> {
    			List<TSValue> numbers = new ArrayList<>();
    			for (double i = range.getStart(); range.contains(i); i += range.getStep())
    				numbers.add(TSValue.of(i));
    			yield numbers;
    		}
    		case LinesObject lines -> {
    			List<TSValue> all = new ArrayList<>();
    			for (TSValue line = lines.next(); line != null; line = lines.next())
    				all.add(line);
    			yield all;
    		}
    		case MapObject map -> map.getEntries().entrySet().stream()
    				.map(entry -> {
    					ArrayObject pair = (ArrayObject) getConstructor(ArrayConstructor.NAME).createObject();
    					pair.push(entry.getKey());
    					pair.push(entry.getValue());
    					return (TSValue) pair;
    				})
    				.toList();
    		default -> null;
    	};
    }

    private static List<TSValue> characters(String str) {
    	List<TSValue> result = new ArrayList<>(str.length());
    	for (int i = 0; i < str.length(); i++)
    		result.add(TSValue.of(str.substring(i, i + 1)));
    	return result;
    }

    public TSValue caseWhileStatement(WhileStatement whilestmt) {
    	TSValue result = TSValue.UNDEFINED;
    	try {
    		while (true) {
    			countLoopIteration();
    			if (!condition(whilestmt.getCond()))
    				break;
    			try {
    				result = executeInBlockContext("while", whilestmt.getDo());
    			}
    			catch (TSContinue c) {
    				// go on with the next iteration
    			}
    		}
    	}
    	catch (TSBreak b) {
    		// leave the loop
    	}
    	return result;
    }

    /**
     * Each loop iteration counts as a statement, so that even a loop with an empty
     * body (or an endless one) is bound by the resource limits.
     */
    private void countLoopIteration() {
    	recordStatement();
		checkMXCpuTimeAndMemory();
    }

    /**
     * Executes the body of a for loop once with the given loop value.
     */
    private TSValue executeLoopIteration(ForStatement forstmt, TSValue loopValue) {
    	countLoopIteration();
    	try {
			if (forstmt.getId() != null) {
				return executeInBlockContext("for", forstmt.getDo(), forstmt.getId(), loopValue);
			}
			if (forstmt.getPattern() != null) {
				return executeInBlockContext("for", forstmt.getDo(), forstmt.getPattern(), loopValue);
			}
			currentContext.store(forstmt.getRef().getId().getName(), loopValue);
			return executeInBlockContext("for", forstmt.getDo());
    	}
    	catch (TSContinue c) {
    		return TSValue.UNDEFINED;
    	}
    }

    public TSValue caseBreakStatement(BreakStatement object) {
    	recordStatement();
    	throw TSBreak.INSTANCE;
    }

    public TSValue caseContinueStatement(ContinueStatement object) {
    	recordStatement();
    	throw TSContinue.INSTANCE;
    }

    // throw error; only Error objects can be thrown, so that catch (e) always gets one. Throwing a
    // caught error again (unchanged) throws the original error, with its place and stack trace.
    public TSValue caseThrowStatement(ThrowStatement object) {
    	recordStatement();
    	TSValue value = execute(object.getExpr());
    	if (!(value instanceof ErrorObject error))
    		throw new TinyscriptTypeError("throw needs an Error object, e.g. throw new Error(\"...\"), not " + value.typeOf(), object);
    	// A TypeError is a programming error, as one of a builtin: catch does not get it
    	if (typeErrorConstructor.isInstance(error))
    		throw new TinyscriptTypeError(error.getMessage(), object);
    	TinyscriptRuntimeException origin = error.getOrigin();
    	if (origin != null && error.getMessage().equals(origin.getMessage()))
    		throw origin;
    	throw new TinyscriptError(error.getMessage(), error, object);
    }

    /**
     * try { ... } catch (e) { ... }: catches only the errors a script may expect, those thrown with
     * throw, failed input / output and JSON.parse of a text that is no JSON. Programming errors (TypeError, unknown names ...), failed
     * asserts, a stack overflow and violated resource limits are not caught: they end the script.
     */
    public TSValue caseTryStatement(TryStatement object) {
    	recordStatement();
    	try {
    		return executeInBlockContext("try", object.getBlock());
    	}
    	catch (TinyscriptError | TinyscriptIOError | TinyscriptJsonError e) {
    		CatchClause handler = object.getHandler();
    		return executeInBlockContext("catch", handler.getBlock(), handler.getParam(), caughtError(e));
    	}
    }

    // The Error object a catch gets: the thrown one, or one named IOError for failed input / output,
    // SyntaxError for JSON.parse of a text that is no JSON
    private ErrorObject caughtError(TinyscriptRuntimeException e) {
    	ErrorObject error;
    	if (e instanceof TinyscriptError thrown)
    		error = (ErrorObject) thrown.getThrownValue();
    	else {
    		error = (ErrorObject) getConstructor(ErrorConstructor.NAME).createObject();
    		error.defineDefaultProperty("name", e instanceof TinyscriptJsonError ? "SyntaxError" : "IOError");
    		error.defineDefaultProperty("message", e.getMessage());
    	}
    	error.setOrigin(e);
    	return error;
    }

    // cond ? a : b evaluates only one of a and b
    public TSValue caseConditionalExpression(ConditionalExpression expr) {
    	return condition(expr.getCond()) ? execute(expr.getThen()) : execute(expr.getElse());
    }
    
    public TSValue caseBinaryExpression(BinaryExpression expr) {
    	BinaryOperator op = expr.getOp();
    	// Operators that evaluate their right operand only when needed
    	switch (op) {
    		case ASSIGN:
    			return assignValue(expr.getLeft(), execute(expr.getRight()));
    		case ADD_ASSIGN, SUBTRACT_ASSIGN, MULTIPLY_ASSIGN, DIVIDE_ASSIGN, REMAINDER_ASSIGN,
    				BIT_AND_ASSIGN, BIT_OR_ASSIGN, BIT_XOR_ASSIGN, SHIFT_LEFT_ASSIGN, SHIFT_RIGHT_ASSIGN:
    			// x op= y is x = x op y, but x (e.g. a[f()]) is evaluated only once
    			return updateValue(expr.getLeft(), current -> applyOperator(Operators.baseOf(op), current, execute(expr.getRight()), expr));
    		case AND:
    			return TSValue.of(condition(expr.getLeft()) && condition(expr.getRight()));
    		case OR:
    			return TSValue.of(condition(expr.getLeft()) || condition(expr.getRight()));
    		case NULLISH: {
    			TSValue left = execute(expr.getLeft());
    			return left == TSValue.UNDEFINED || left == TSValue.NULL ? execute(expr.getRight()) : left;
    		}
    		default:
    			return applyOperator(op, execute(expr.getLeft()), execute(expr.getRight()), expr);
    	}
    }

    private TSValue applyOperator(BinaryOperator op, TSValue left, TSValue right, BinaryExpression expr) {
    	return switch (op) {
    		case EQUALS -> TSValue.of(left.tinyscriptEquals(right));
    		case NOT_EQUALS -> TSValue.of(!left.tinyscriptEquals(right));
    		case LESS, LESS_OR_EQUAL, GREATER, GREATER_OR_EQUAL -> compare(op, left, right, expr);
    		case ADD -> add(left, right, expr);
    		case SUBTRACT, MULTIPLY, DIVIDE, REMAINDER -> arithmetic(op, left, right, expr);
    		case BIT_AND, BIT_OR, BIT_XOR, SHIFT_LEFT, SHIFT_RIGHT -> bitwise(op, left, right, expr);
    		case INSTANCEOF -> instanceOf(left, right);
    		default -> throw new TinyscriptUnsupportedOperationError("Unsupported binary expression: " + op.getLiteral(), expr);
    	};
    }

    /**
     * Compares two numbers or two strings (lexicographically). Comparing values
     * of other or mixed types is a type error: there is no implicit conversion.
     */
    private TSValue compare(BinaryOperator op, TSValue left, TSValue right, BinaryExpression expr) {
    	int comparison;
    	if (left.isNumber() && right.isNumber())
    		comparison = Double.compare(left.asDouble(), right.asDouble());
    	else if (left.isString() && right.isString())
    		comparison = left.asString().compareTo(right.asString());
    	else if (isNaN(left) || isNaN(right))
    		// Javascript gives false; NaN usually comes from a mistake, e.g. parseInt("")
    		throw new TinyscriptTypeError("'" + op.getLiteral() + "' cannot compare NaN, but "
    				+ (isNaN(left) ? operand(expr.getLeft(), left) : operand(expr.getRight(), right))
    				+ " (e.g. from parseInt or Number of a text that is no number)", expr);
    	else
    		throw new TinyscriptTypeError("'" + op.getLiteral() + "' compares two numbers or two strings, but "
    				+ operand(expr.getLeft(), left) + " and " + operand(expr.getRight(), right), expr);
    	return TSValue.of(switch (op) {
    		case LESS -> comparison < 0;
    		case LESS_OR_EQUAL -> comparison <= 0;
    		case GREATER -> comparison > 0;
    		default -> comparison >= 0;
    	});
    }

    /**
     * + adds numbers, concatenates strings (if either operand is a string) and arrays.
     */
    private TSValue add(TSValue left, TSValue right, BinaryExpression expr) {
    	if (left.isString() || right.isString()) {
    		// undefined or null next to a string is a forgotten value, not a text: "v: undefined"
    		if (isMissing(left) || isMissing(right)) {
    			Expression missing = isMissing(left) ? expr.getLeft() : expr.getRight();
    			String value = (isMissing(left) ? left : right).asString();
    			String text = TinyscriptModelUtil.sourceText(missing);
    			throw new TinyscriptTypeError("'" + expr.getOp().getLiteral() + "' joins a string with " + value + " (" + text + " is " + value
    					+ "): give a default with ??, e.g. " + text + " ?? \"\", or convert it on purpose with String(" + text + ")", expr);
    		}
    		String result = TSObject.stringify(left) + TSObject.stringify(right);
    		recordStringCreation(result);
    		return TSValue.of(result);
    	}
    	if (left instanceof ArrayObject leftArray && right instanceof ArrayObject rightArray) {
    		ArrayObject result = (ArrayObject) getConstructor(ArrayConstructor.NAME).createObject();
    		leftArray.getItems().forEach(result::push);
    		rightArray.getItems().forEach(result::push);
    		return result;
    	}
    	if (left instanceof ArrayObject || right instanceof ArrayObject)
    		throw new TinyscriptTypeError("'" + expr.getOp().getLiteral() + "' can only add an array to another array or to a string, but "
    				+ (left instanceof ArrayObject ? operand(expr.getRight(), right) : operand(expr.getLeft(), left)), expr);
    	if (left instanceof TSNumber l && right instanceof TSNumber r)
    		return TSValue.of(l.value() + r.value());
    	throw new TinyscriptTypeError("'" + expr.getOp().getLiteral() + "' adds two numbers, two arrays, or a string and a value, but "
    			+ operand(expr.getLeft(), left) + " and " + operand(expr.getRight(), right), expr);
    }

    private static boolean isMissing(TSValue value) {
    	return value == TSValue.UNDEFINED || value == TSValue.NULL;
    }

    // The largest integer whose neighbors are exact as doubles (Number.MAX_SAFE_INTEGER)
    private static final long MAX_SAFE_INTEGER = 9007199254740991L;

    /**
     * Bitwise operators on integers up to 53 bits, negative ones in two's complement (decided
     * 2026-11-20). Javascript's operators work on 32 bits and cut off larger numbers silently;
     * tinyscript computes them exactly or throws a TypeError.
     */
    private TSValue bitwise(BinaryOperator op, TSValue left, TSValue right, BinaryExpression expr) {
    	String symbol = op.getLiteral();
    	long a = bitwiseOperand(symbol, expr.getLeft(), left, expr);
    	if (op == BinaryOperator.SHIFT_LEFT || op == BinaryOperator.SHIFT_RIGHT) {
    		if (!(right instanceof TSNumber))
    			bitwiseOperand(symbol, expr.getRight(), right, expr);
    		double n = right.asDouble();
    		if (!right.isMathematicalInteger() || n < 0 || n > 53)
    			throw new TinyscriptTypeError("'" + symbol + "' needs a shift count from 0 to 53, not " + right.asString(), expr);
    		if (op == BinaryOperator.SHIFT_RIGHT)
    			return TSValue.of((double) (a >> (int) n));
    		if (Math.abs((double) a) * Math.pow(2, n) > MAX_SAFE_INTEGER)
    			throw new TinyscriptTypeError("'<<' gives more than 53 bits: " + left.asString() + " << " + right.asString(), expr);
    		return TSValue.of((double) (a << (int) n));
    	}
    	long b = bitwiseOperand(symbol, expr.getRight(), right, expr);
    	return TSValue.of((double) switch (op) {
    		case BIT_AND -> a & b;
    		case BIT_OR -> a | b;
    		default -> a ^ b;
    	});
    }

    // An operand of a bitwise operator: an integer up to 2^53 (exclusive)
    private static long bitwiseOperand(String op, Expression expression, TSValue value, EObject node) {
    	if (value instanceof TSNumber number && value.isMathematicalInteger() && Math.abs(number.value()) <= MAX_SAFE_INTEGER)
    		return (long) number.value();
    	String what = value instanceof TSNumber ? value.asString() : describe(value);
    	throw new TinyscriptTypeError("'" + op + "' needs integers up to 2^53, but " + TinyscriptModelUtil.sourceText(expression) + " is " + what, node);
    }

    private TSValue arithmetic(BinaryOperator op, TSValue left, TSValue right, BinaryExpression expr) {
    	if (!(left instanceof TSNumber leftNumber && right instanceof TSNumber rightNumber)) {
    		// Name the operands that are no numbers
    		String wrong = left instanceof TSNumber ? operand(expr.getRight(), right)
    				: right instanceof TSNumber ? operand(expr.getLeft(), left)
    				: operand(expr.getLeft(), left) + " and " + operand(expr.getRight(), right);
    		throw new TinyscriptTypeError("'" + expr.getOp().getLiteral() + "' needs two numbers, but " + wrong, expr);
    	}
    	double l = leftNumber.value();
    	double r = rightNumber.value();
    	return TSValue.of(switch (op) {
    		case SUBTRACT -> l - r;
    		case MULTIPLY -> l * r;
    		case DIVIDE -> l / r;
    		default -> l % r;
    	});
    }

    private TSValue instanceOf(TSValue left, TSValue right) {
    	if (!(right instanceof Function constructor))
    		throw new TinyscriptTypeError("'instanceof' requires a function object as right-hand operand");
    	return TSValue.of(constructor.hasInstance(left));
    }

    public TSValue caseUnary(Unary expr) {
    	if (expr.getOp() == UnaryOperator.NOT)
    		return TSValue.of(!condition(expr.getExpr()));
    	if (expr.getOp() == UnaryOperator.DELETE)
    		return delete(expr);
    	TSValue value = execute(expr.getExpr());
    	return switch (expr.getOp()) {
    		case NEGATE -> {
    			if (!(value instanceof TSNumber number))
    				throw new TinyscriptTypeError("'-' needs a number, but " + operand(expr.getExpr(), value), expr);
    			yield TSValue.of(-number.value());
    		}
    		case BIT_NOT -> TSValue.of((double) ~bitwiseOperand("~", expr.getExpr(), value, expr));
    		case TYPEOF -> TSValue.of(value.typeOf());
    		case NOT -> TSValue.of(!value.asCondition());
    		case DELETE -> throw new IllegalStateException("handled above");
    	};
    }

    // delete o.key or delete o[key]: removes the property and gives true, as in Javascript
    // (the validator checks that the operand is a property)
    private TSValue delete(Unary expr) {
    	if (!(expr.getExpr() instanceof CallOrPropertyAccess access)
    			|| !(access.getSuffix() instanceof CallOrPropertyAccessSuffix suffix) || suffix.getCall() != null)
    		throw new TinyscriptTypeError("delete needs a property: delete o.key or delete o[key]", expr);
    	TSValue base = execute(access.getExpr());
    	TSValue key = evaluatePropertyKey(suffix.getProperty());
    	toObjectForPropertyAccess(base, "delete", suffix.getProperty(), key, access).delete(key.asString());
    	return TSValue.of(true);
    }

    public TSValue caseGroupingExpression(GroupingExpression expr) {
    	return execute(expr.getExpr());
    }

    public TSValue caseNewExpression(NewExpression expr) {
    	TSValue constructor = execute(expr.getExpr());
    	// new Foo(...): the call that follows constructs the object (see processFunctionCall)
    	if (expr.eContainer() instanceof CallOrPropertyAccess call && isConstructorCall(call))
    		return constructor;
    	// new Foo: like Javascript, construct without arguments
    	if (!(constructor instanceof Function function))
    		throw new TinyscriptTypeError("'new' requires a function", expr);
    	return construct(function, new TSValue[0]);
    }

    /**
     * new Foo(...) or new ns.Foo(...): a call right after "new"; like Javascript,
     * the called function (Foo or ns.Foo) is the constructor.
     */
    private static boolean isConstructorCall(CallOrPropertyAccess expr) {
    	if (!(expr.getExpr() instanceof NewExpression))
    		return false;
    	return expr.getSuffix() instanceof CallSuffix
    			|| (expr.getSuffix() instanceof CallOrPropertyAccessSuffix suffix && suffix.getCall() != null);
    }
    

    public TSValue caseCallOrPropertyAccess(CallOrPropertyAccess expr) {
    	try {
    		return evaluateCallOrPropertyAccess(expr);
    	}
    	catch (TSOptionalChainEnd end) {
    		// a?.b.c: an optional access on null or undefined skips the rest of the chain
    		if (expr.eContainer() instanceof CallOrPropertyAccess outer && outer.getExpr() == expr)
    			throw end;
    		return TSValue.UNDEFINED;
    	}
    }

    private TSValue evaluateCallOrPropertyAccess(CallOrPropertyAccess expr) {
    	TSValue base = execute(expr.getExpr());
    	EObject suffix = expr.getSuffix();
		if (suffix instanceof CallOrPropertyAccessSuffix callOrProp) {
			// object.property or object.method(...)
			if (isOptional(callOrProp.getProperty()) && (base == TSValue.UNDEFINED || base == TSValue.NULL))
				throw TSOptionalChainEnd.INSTANCE;
			// Like Javascript, the key is evaluated before the access fails
			TSValue key = evaluatePropertyKey(callOrProp.getProperty());
			TSObject object = toObjectForPropertyAccess(base, "read", callOrProp.getProperty(), key, expr);
			TSValue property = getProperty(object, key);
			if (callOrProp.getCall() == null)
				return property;
			if (!(property instanceof Function method)) {
				String type = typeName(object);
				throw new TinyscriptTypeError(property == TSValue.UNDEFINED
						? type + " has no method '" + key.asString() + "'" + arrayMethodHint(object, key)
						: "'" + key.asString() + "' of " + type + " is " + article(property) + ", not a function", expr);
			}
			return processFunctionCall(expr, method, object, callOrProp.getCall().getArguments());
		}
    	if (suffix instanceof CallSuffix call) {
    		// function(...)
    		if (!(base instanceof Function function)) {
    			throw new TinyscriptTypeError(expr.getExpr() instanceof Reference reference && !reference.isThis()
    					? "'" + reference.getId().getName() + "' is " + article(base) + ", not a function"
    					: "Only functions can be called, not " + base.typeOf(), expr);
    		}
    		return processFunctionCall(expr, function, null, call.getArguments());
    	}
    	return TSValue.UNDEFINED;
    }

    // a?.b or a?.[b]
    private static boolean isOptional(PropertyAccessSuffix suffix) {
    	return switch (suffix) {
    		case DotPropertyAccessSuffix dot -> dot.isOptional();
    		case ComputedPropertyAccessSuffix computed -> computed.isOptional();
    		default -> false;
    	};
    }

    /**
     * The name of an object's type for error messages: the name of its constructor,
     * e.g. String, Array, Map or a constructor function written in tinyscript.
     */
    // The name of the object's constructor (Point, Array), if it really made the object: not a
    // method that is only called constructor, as in { constructor() { … } }
    private static String typeName(TSObject object) {
    	if (object instanceof RangeObject)
    		return "range";
    	if (object.get("constructor") instanceof Function constructor && constructor.getName() != null && !constructor.getName().isEmpty()
    			&& constructor.get("prototype") == object.getPrototype())
    		return constructor.getName();
    	return "Object";
    }

    // A range has only some of the methods of arrays (map, forEach, reverse): for the others, a hint
    private String arrayMethodHint(TSObject object, TSValue key) {
    	if (!(object instanceof RangeObject))
    		return "";
    	TSObject arrayPrototype = (TSObject) getConstructor(ArrayConstructor.NAME).get("prototype");
    	return arrayPrototype.get(key.asString()) instanceof Function
    			? ": for the methods of arrays, make it an array with toArray(): range(…).toArray()." + key.asString() + "(…)"
    			: "";
    }

    // "a number", "an object", "undefined"
    private static String article(TSValue value) {
    	String type = value.typeOf();
    	if (value == TSValue.UNDEFINED || value == TSValue.NULL)
    		return value.asString();
    	return (type.startsWith("o") ? "an " : "a ") + type;
    }

    /**
     * Property access on a primitive value (e.g. a string) uses its wrapper object. A number only
     * gives access to its methods (x.toFixed(2)); unlike Javascript, other properties are an error,
     * so that n.length for an array n does not silently give undefined.
     */
    private TSObject toObjectForPropertyAccess(TSValue base, String action, PropertyAccessSuffix property, TSValue key, CallOrPropertyAccess expr) {
    	if (base instanceof TSObject object)
    		return object;
    	if (base instanceof TSString)
    		return TSObject.toObject(this, base);
    	if (base instanceof TSNumber number && action.equals("read") && numberPrototype.hasOwnProperty(key.asString()) && !key.asString().equals("constructor"))
    		return NumberFunctions.wrap(this, number, numberPrototype);
    	// e.g. "Cannot read 'length' of o.lst: it is undefined"
    	String access = "Cannot " + action + " " + keyText(property, key) + " of " + TinyscriptModelUtil.sourceText(expr.getExpr()) + ": ";
    	throw new TinyscriptTypeError(access + switch (base) {
    		case TSNumber n -> action.equals("read") ? "numbers only have the methods toFixed and toString" : "numbers cannot be changed";
    		case TSBoolean b -> "booleans have no properties";
    		default -> "it is " + base.asString();
    	}, expr);
    }

    // 'name' for o.name, [0] for a[0], ['key'] for o["key"]
    private static String keyText(PropertyAccessSuffix property, TSValue key) {
    	if (property instanceof DotPropertyAccessSuffix)
    		return "'" + key.asString() + "'";
    	return key instanceof TSString ? "['" + key.asString() + "']" : "[" + key.asString() + "]";
    }

    private static boolean isNaN(TSValue value) {
    	return value instanceof TSNumber number && Double.isNaN(number.value());
    }

    // "undefined", "null", "NaN", "a number", "an array", ... for error messages
    private static String describe(TSValue value) {
    	return switch (value) {
    		case TSUndefined u -> "undefined";
    		case TSNull n -> "null";
    		case TSNumber number when Double.isNaN(number.value()) -> "NaN";
    		case ArrayObject a -> "an array";
    		case Function f -> "a function";
    		default -> article(value);
    	};
    }

    // "count is a string": an operand and its type, for error messages
    private static String operand(Expression expression, TSValue value) {
    	return TinyscriptModelUtil.sourceText(expression) + " is " + describe(value);
    }

    /**
     * The value of a condition (if, while, ?:, !, &&, ||, assert): only a boolean; anything else is
     * a TypeError that names the expression and how to compare it.
     */
    private boolean condition(Expression expr) {
    	TSValue value = execute(expr);
    	if (value instanceof TSBoolean b)
    		return b.value();
    	String text = TinyscriptModelUtil.sourceText(expr);
    	String example = value instanceof TSNumber ? text + " > 0" : value instanceof TSString ? text + " != \"\"" : text + " != null";
    	throw new TinyscriptTypeError("The condition " + text + " is " + value.kindText() + ", not a boolean: compare it, e.g. " + example, expr);
    }

    // Arrays store numeric keys as items
    private TSValue getProperty(TSObject object, TSValue key) {
    	if (object instanceof ArrayObject arr && isArrayIndex(key))
    		return arr.item(key.asInt());
    	// Like Javascript, "abc"[1] is "b"
    	if (object instanceof StringObject string && isArrayIndex(key)) {
    		int index = key.asInt();
    		return index < string.getLength() ? TSValue.of(string.getValue().substring(index, index + 1)) : TSValue.UNDEFINED;
    	}
    	return object.get(key.asString());
    }

    private void putProperty(TSObject object, TSValue key, TSValue value) {
    	if (object instanceof ArrayObject arr && isArrayIndex(key))
    		arr.setItem(key.asInt(), value);
    	else
    		object.put(key.asString(), value);
    }

    // Like Javascript, only non-negative integers are array indexes; a[-1] or a[1.5] are properties
    private static boolean isArrayIndex(TSValue key) {
    	return key.isMathematicalInteger() && key.asDouble() >= 0 && key.asDouble() <= Integer.MAX_VALUE;
    }

    public TSValue casePropertyName(PropertyName expr) {
    	if (expr.getName() != null)
    		return TSValue.of(expr.getName());
    	return execute(expr.getExpr());
    }
    
    public TSValue caseIdentifier(Identifier expr) {
   		currentContext.create(expr.getName());
   		return TSValue.UNDEFINED;
    }
    
    public TSValue caseReference(Reference expr) {
		if (expr.isThis()) {
			// 'this' behaves as specified in Javascript strict mode.
			TSObject thisRef = currentContext.getThisRef();
			return (thisRef != null) ? thisRef : TSValue.UNDEFINED;
		}
		String name = expr.getId().getName();
		TSValue value = currentContext.lookup(name);
		// A function that runs before the let / const / class statement has run (as in Javascript;
		// the validator rejects the other uses)
		if (value == TSValue.UNDEFINED && TinyscriptModelUtil.isLexicalDeclaration(expr.getId()) && !currentContext.isDeclared(name))
			throw new TinyscriptReferenceError(name + " is used before its declaration (line "
					+ TinyscriptModelUtil.getLineOfASTNode(expr.getId()) + ")", expr);
		return value;
    }
    
    public TSValue caseBooleanLiteral(BooleanLiteral expr) {
    	return TSValue.of(expr.isValue()); 
    }
    
    public TSValue caseNumberLiteral(NumberLiteral expr) {
    	return TSValue.of(expr.getValue()); 
    }
    
    /**
     * `Hello ${name}, ${point.x}`: the texts, and the values of the names and paths in the text
     * form of String(x) and print.
     */
    public TSValue caseTemplateLiteral(TemplateLiteral expr) {
    	StringBuilder result = new StringBuilder();
    	for (de.mkbauer.tinyscript.Templates.Part part : de.mkbauer.tinyscript.Templates.parse(expr.getValue())) {
    		switch (part) {
    			case de.mkbauer.tinyscript.Templates.Text text -> result.append(text.text());
    			case de.mkbauer.tinyscript.Templates.Path path -> result.append(formatValue(path, pathValue(path, expr), expr));
    		}
    	}
    	String text = result.toString();
    	recordStringCreation(text);
    	return TSValue.of(text);
    }

    /**
     * The text of a value in a template: with a format (${price:>10.2f}) as Templates.Format
     * says, otherwise as String(x).
     */
    private String formatValue(de.mkbauer.tinyscript.Templates.Path path, TSValue value, TemplateLiteral expr) {
    	de.mkbauer.tinyscript.Templates.Format format = path.format();
    	if (format == null)
    		return TSObject.stringify(value);
    	boolean number = value instanceof TSNumber;
    	String text;
    	if (format.type() == 'f') {
    		if (!number)
    			throw new TinyscriptTypeError("The format " + format.text() + " needs a number, but " + path + " is " + value.kindText(), expr);
    		text = de.mkbauer.tinyscript.runtime.number.NumberFunctions.fixed(value.asDouble(), format.digits() >= 0 ? format.digits() : 6);
    	}
    	else if (format.type() == 'd') {
    		if (!value.isMathematicalInteger())
    			throw new TinyscriptTypeError("The format d needs an integer, but " + path + " is "
    					+ (number ? TSObject.stringify(value) : value.kindText()), expr);
    		text = TSObject.stringify(value);
    	}
    	else
    		text = TSObject.stringify(value);
    	int padding = format.width() - text.length();
    	if (format.zero()) {
    		if (!number)
    			throw new TinyscriptTypeError("The format " + format.text() + " pads numbers with zeros, but " + path + " is " + value.kindText(), expr);
    		if (padding > 0) {
    			int sign = text.startsWith("-") ? 1 : 0;
    			text = text.substring(0, sign) + "0".repeat(padding) + text.substring(sign);
    		}
    	}
    	else if (padding > 0) {
    		char align = format.align() != 0 ? format.align() : number ? '>' : '<';
    		text = align == '>' ? " ".repeat(padding) + text : text + " ".repeat(padding);
    	}
    	return text;
    }

    // The value of a path in a template: a variable (or this), then its properties
    private TSValue pathValue(de.mkbauer.tinyscript.Templates.Path path, TemplateLiteral expr) {
    	TSValue value;
    	if (path.first().equals("this")) {
    		TSObject thisRef = currentContext.getThisRef();
    		value = thisRef != null ? thisRef : TSValue.UNDEFINED;
    	}
    	else
    		value = currentContext.lookup(path.first());
    	String text = path.first();
    	for (String key : path.names().subList(1, path.names().size())) {
    		if (value == TSValue.UNDEFINED || value == TSValue.NULL)
    			throw new TinyscriptTypeError("Cannot read '" + key + "' of " + text + ": it is " + value.asString(), expr);
    		if (!(value instanceof TSObject) && !value.isString())
    			throw new TinyscriptTypeError("Cannot read '" + key + "' of " + text + ": " + value.kindText() + " has no properties", expr);
    		value = getProperty(TSObject.toObject(this, value), TSValue.of(key));
    		text = text + "." + key;
    	}
    	return value;
    }

    public TSValue caseStringLiteral(StringLiteral expr) {
    	String result = expr.getValue();
    	recordStringCreation(result);
    	return TSValue.of(result); 
    }
    
    public TSValue caseNullObject(NullObject expr) {
    	return TSValue.NULL;
    }
    
    public TSValue caseObjectInitializer(ObjectInitializer expr) {
    	TSObject obj = new TSObject(this, getDefaultPrototype()); 
    	for (PropertyAssignment assignment : expr.getPropertyassignments()) {
    		if (assignment.getShorthand() != null) {
    			// { row } is { row: row }
    			obj.put(assignment.getShorthand().getId().getName(), execute(assignment.getShorthand()));
    			continue;
    		}
    		String key = null;
    		TSValue keyValue = execute(assignment.getKey());
    		if (keyValue.isString() || keyValue.isNumber()) {
    			key = keyValue.asString();
    			obj.put(key, execute(assignment.getValue()));
    		}
    	}
    	return obj;
    }
    
    public TSValue caseArrayInitializer(ArrayInitializer expr) {
    	ArrayObject arr = (ArrayObject) getConstructor(ArrayConstructor.NAME).createObject(); 
    	int i = 0;
    	for (TSValue item : evaluateArguments(expr.getValues())) {
    		arr.put(String.valueOf(i), item);
    		i++;
    	}
    	return arr;
    }

    /**
     * The values of the arguments of a call or the elements of an array literal; ...items puts
     * in the items one by one (those that the for loop goes through).
     */
    private TSValue[] evaluateArguments(List<Expression> exprs) {
    	// Calls are frequent: without ... no list
    	for (Expression e : exprs) {
    		if (e instanceof SpreadElement)
    			return evaluateArgumentsWithSpread(exprs);
    	}
    	TSValue[] values = new TSValue[exprs.size()];
    	for (int i = 0; i < exprs.size(); i++)
    		values[i] = execute(exprs.get(i));
    	return values;
    }

    private TSValue[] evaluateArgumentsWithSpread(List<Expression> exprs) {
    	List<TSValue> values = new ArrayList<>();
    	for (Expression e : exprs) {
    		if (e instanceof SpreadElement spread) {
    			TSValue iterable = execute(spread.getExpr());
    			List<TSValue> items = iterableItems(iterable);
    			if (items == null)
    				throw new TinyscriptTypeError("... needs an array, a string, a Map, a Set or a range, but "
    						+ operand(spread.getExpr(), iterable), spread);
    			values.addAll(items);
    		}
    		else
    			values.add(execute(e));
    	}
    	return values.toArray(new TSValue[0]);
    }
    
    
    public TSValue assignValue(Expression left, TSValue value) {
    	
    	if (left instanceof Reference reference) {
    	    if (reference.isThis())
    	    	throw new TinyscriptReferenceError("Cannot assign a value to 'this'", left);
    		currentContext.store(reference.getId().getName(), value);
    		return value;
    	}
    	if (left instanceof Identifier identifier) {
    		// let x = value
    		declare(identifier, value);
    		return value;
    	}
    	if (left instanceof Pattern pattern) {
    		// let [a, b] = value or let { a, b } = value
    		declare(pattern, value);
    		return value;
    	}
    	if (left instanceof CallOrPropertyAccess expr) {
    		// Only object.property = value is a valid assignment target, not a call
    		if (!(expr.getSuffix() instanceof CallOrPropertyAccessSuffix callOrProp) || callOrProp.getCall() != null)
    			throw new TinyscriptTypeError("Invalid left-hand side expression", expr);
        	TSValue base = execute(expr.getExpr());
			TSValue key = evaluatePropertyKey(callOrProp.getProperty());
			putProperty(toObjectForPropertyAccess(base, "set", callOrProp.getProperty(), key, expr), key, value);
			return value;
    	}
    	return TSValue.UNDEFINED;
    }

    /**
     * Replaces the value of a variable or property with update(old value) and returns
     * the new value; the variable or property (e.g. a[f()]) is evaluated only once.
     */
    private TSValue updateValue(Expression target, java.util.function.UnaryOperator<TSValue> update) {
    	if (target instanceof Reference reference && !reference.isThis()) {
    		TSValue value = update.apply(caseReference(reference));
    		currentContext.store(reference.getId().getName(), value);
    		return value;
    	}
    	if (target instanceof CallOrPropertyAccess expr && expr.getSuffix() instanceof CallOrPropertyAccessSuffix callOrProp
    			&& callOrProp.getCall() == null) {
    		TSValue base = execute(expr.getExpr());
    		TSValue key = evaluatePropertyKey(callOrProp.getProperty());
    		TSObject object = toObjectForPropertyAccess(base, "read", callOrProp.getProperty(), key, expr);
    		TSValue value = update.apply(getProperty(object, key));
    		putProperty(object, key, value);
    		return value;
    	}
    	throw new TinyscriptTypeError("Invalid left-hand side expression", target);
    }

    // Creates the variable(s) of a declaration: an identifier or a pattern
    void declare(EObject target, TSValue value) {
    	switch (target) {
    		case Identifier identifier -> {
    			currentContext.create(identifier.getName());
    			currentContext.store(identifier.getName(), value);
    		}
    		case ArrayPattern pattern -> {
    			int count = pattern.getNames().size();
    			if (!(value instanceof ArrayObject array))
    				throw new TinyscriptTypeError(patternText(pattern) + " needs an array, not " + value.typeOf(), pattern);
    			// Stricter than Javascript, which would give undefined for the missing elements
    			if (array.getLength() < count)
    				throw new TinyscriptTypeError(patternText(pattern) + " needs an array with at least " + count
    						+ " elements, not " + array.getLength(), pattern);
    			for (int i = 0; i < count; i++)
    				declare(pattern.getNames().get(i), array.item(i));
    			// [first, ...rest]: the other elements, maybe none
    			if (pattern.getRest() != null) {
    				ArrayObject rest = (ArrayObject) getConstructor(ArrayConstructor.NAME).createObject();
    				for (int i = count; i < array.getLength(); i++)
    					rest.push(array.item(i));
    				declare(pattern.getRest(), rest);
    			}
    		}
    		case ObjectPattern pattern -> {
    			if (value == TSValue.NULL || value == TSValue.UNDEFINED)
    				throw new TinyscriptTypeError(patternText(pattern) + " needs an object, not " + value.asString(), pattern);
    			TSObject object = TSObject.toObject(this, value);
    			// Like o.x, a missing property gives undefined
    			for (Identifier name : pattern.getNames())
    				declare(name, getProperty(object, TSValue.of(name.getName())));
    		}
    		default -> throw new TinyscriptUnsupportedOperationError("Unsupported declaration", target);
    	}
    }

    // [a, b] or { a, b }, for error messages
    private static String patternText(Pattern pattern) {
    	String names = pattern.getNames().stream().map(Identifier::getName).collect(Collectors.joining(", "));
    	if (pattern instanceof ArrayPattern array && array.getRest() != null)
    		names = (names.isEmpty() ? "" : names + ", ") + "..." + array.getRest().getName();
    	return pattern instanceof ArrayPattern ? "[" + names + "]" : "{ " + names + " }";
    }

	private TSValue evaluatePropertyKey(PropertyAccessSuffix suffix) {
		return switch (suffix) {
			case DotPropertyAccessSuffix dot -> execute(dot.getKey());
			case ComputedPropertyAccessSuffix computed -> execute(computed.getKey());
			default -> throw new TinyscriptUnsupportedOperationError("Unsupported property access", suffix);
		};
	}
	
    public TSValue processFunctionCall(CallOrPropertyAccess expr, Function functionObject, TSObject self, List<Expression> argExprs) {
    	currentContext.currentExpression = expr;
		TSValue[] args = evaluateArguments(argExprs);
		// The arguments may hold calls of their own: errors of the number of arguments point here
		currentContext.currentExpression = expr;
		if (functionObject instanceof BuiltinFunction builtin)
			builtin.checkMaxArgs(args.length, expr);
		// (a class called without new is an error of its own)
		else if (functionObject instanceof InterpretedFunction interpreted && !inStandardLibrary(expr)
				&& (!(interpreted instanceof ClassObject) || isConstructorCall(expr)))
			interpreted.checkMaxArgs(args.length, expr);
		if (isConstructorCall(expr))
			return construct(functionObject, args);
		if (!isStandardLibraryFunction(functionObject) || inStandardLibrary(expr))
			return functionObject.apply(self, args);
		// An error inside the standard library (e.g. a wrong format for parse) is reported at
		// the call in the script, not at the throw inside std/string.tys
		try {
			return functionObject.apply(self, args);
		}
		catch (TinyscriptRuntimeException e) {
			if (e.getNode() == null || inStandardLibrary(e.getNode()))
				e.relocate(expr);
			throw e;
		}
    }

	private boolean isStandardLibraryFunction(Function function) {
		return function instanceof InterpretedFunction interpreted && interpreted.getAst() != null
				&& inStandardLibrary(interpreted.getAst());
	}

	// Per resource, since this runs for every call of an interpreted function
	private final Map<org.eclipse.emf.ecore.resource.Resource, Boolean> standardLibraryResources = new java.util.IdentityHashMap<>();

	private boolean inStandardLibrary(EObject node) {
		org.eclipse.emf.ecore.resource.Resource resource = node.eResource();
		if (resource == null)
			return false;
		return standardLibraryResources.computeIfAbsent(resource, r -> Modules.isStandardLibrary(r.getURI()));
	}

	/**
	 * Calls a function as a constructor: its this-reference points to a newly created
	 * object derived from the constructor's prototype property. Built-in constructors
	 * create their objects with their own createObject() instead.
	 */
	private TSObject construct(Function constructor, TSValue[] args) {
		// Like Javascript, after the arguments are evaluated
		if (!constructor.isConstructor())
			throw new TinyscriptTypeError("'new' needs a class or a constructor function, not " + constructor.kind());
		TSObject self;
		if (constructor instanceof BuiltinConstructor builtin) {
			self = builtin.createObject();
		}
		else {
			// Like Javascript: if the prototype property is not an object, use Object.prototype
			TSObject proto = constructor.get("prototype") instanceof TSObject p ? p : getDefaultPrototype();
			self = new TSObject(this, proto);
		}
		if (constructor instanceof ClassObject cls)
			cls.initialize(self, args);
		else if (constructor.apply(self, args) instanceof TSObject result && constructor instanceof BuiltinConstructor)
			// Like Javascript: a builtin constructor may give another object (new Object(o) is o)
			return result;
		return self;
	}
	
	private TSValue executeInBlockContext(String name, Block block) {
		return executeInBlockContext(name, block, null, null);
	}
	
	/**
	 * Executes a block in a new context; with a variable (an identifier or a pattern, as in
	 * for (const [key, value] : map)), that is declared in the context with the given value first.
	 */
	private TSValue executeInBlockContext(String name, Block block, EObject variable, TSValue value) {
    	LexicalEnvironment env = getLexicalEnvironment(block);
    	if ((variable == null) && env.getFunctionDeclarations().isEmpty() && env.getVariables().isEmpty())
    		return caseBlock(block);

		enterNewExecutionContext(name);
		// Leave the context however the block ends: normally, with an error,
		// or with a return/break that unwinds through it
		try {
			if (variable != null)
				declare(variable, value);
			hoistFunctionDeclarations(env);
			return caseBlock(block);
		}
		finally {
			leaveExecutionContext();
		}
	}

	/**
	 * Creates a variable for each function declared in the block, pointing to a new
	 * function object that closes over the current execution context.
	 */
	protected void hoistFunctionDeclarations(LexicalEnvironment env) {
		for (FunctionDefinition declaration : env.getFunctionDeclarations()) {
			String functionName = declaration.getId().getName();
			if (!currentContext.contains(functionName))
				currentContext.create(functionName);
			currentContext.store(functionName, caseFunctionDefinition(declaration));
		}
	}
	
	protected ExecutionContext enterNewExecutionContext(String name) {
		return enterNewExecutionContext(name, null);
	}
	
	protected ExecutionContext enterNewExecutionContext(String name, ExecutionContext outer) {
		contextStack.push(currentContext);
		TSObject thisRef = currentContext.getThisRef();
		if (outer == null) {
			currentContext = new ExecutionContext(name, currentContext);
		}
		else {
			currentContext = new ExecutionContext(name, outer);
		}
		currentContext.setThisRef(thisRef);
		return currentContext;
	}
	
	protected void leaveExecutionContext() {
		currentContext = contextStack.pop();
	}
	
	protected LexicalEnvironment getLexicalEnvironment(Block block) {
		LexicalEnvironment result = lexicalEnvironments.get(block);
		if (result != null)
			return result;
		result = new LexicalEnvironment(TinyscriptModelUtil.functionDeclarationsInBlock(block),
				TinyscriptModelUtil.declaredVariablesInBlock(block));
		lexicalEnvironments.put(block, result);
		return result;
	}
	
	/**
	 * Attaches the tinyscript call stack to an error, in the innermost function call
	 * (the callers that the error passes on its way up keep it). Of a deep stack (a deep
	 * recursion), only the innermost and outermost calls are kept.
	 *
	 * <p>Only the kept calls look up their line in the source: for a stack overflow, this runs
	 * at the end of a stack of some 500,000 calls with little room left, and looking up all
	 * lines took minutes (and could overflow again, which repeated the work in the caller).
	 */
	protected void attachStackTrace(TinyscriptRuntimeException e) {
		if (e.getTinyscriptStacktrace() != null)
			return;
		List<Call> calls = calls();
		int kept = TinyscriptRuntimeException.SHORTENED_STACKTRACE_CALLS;
		int omitted = calls.size() > 2 * kept + 1 ? calls.size() - 1 - 2 * kept : 0;
		List<TSStacktraceElement> stacktrace = new ArrayList<TSStacktraceElement>();
		// The innermost call: where the error happened
		Call innermost = calls.get(0);
		if (e.getNode() != null)
			stacktrace.add(new TSStacktraceElement(TinyscriptModelUtil.getFilenameOfASTNode(e.getNode()),
					innermost.name(), TinyscriptModelUtil.getLineOfASTNode(e.getNode())));
		else
			stacktrace.add(new TSStacktraceElement(innermost.name(), 0));
		// The callers: where they called
		for (int i = 1; i < calls.size(); i++) {
			if (omitted > 0 && i == kept + 1)
				i += omitted;
			stacktrace.add(calls.get(i).toStacktraceElement());
		}
		e.setTinyscriptStacktrace(stacktrace.toArray(new TSStacktraceElement[0]), omitted, kept + 1);
	}

	/**
	 * A call on the stack: the name of its function (or global, or the module) and the place of
	 * the call it is making, if any. Its line is looked up only for the stack trace.
	 */
	private record Call(String name, EObject callSite) {
		TSStacktraceElement toStacktraceElement() {
			return callSite != null
					? new TSStacktraceElement(TinyscriptModelUtil.getFilenameOfASTNode(callSite), name, TinyscriptModelUtil.getLineOfASTNode(callSite))
					: new TSStacktraceElement(name, 0);
		}
	}

	/**
	 * The calls on the stack, innermost first. Blocks with variables of their own run in
	 * contexts of their own (named if, for ...); they belong to the call they are in, and the
	 * innermost of them knows where the call is.
	 */
	private List<Call> calls() {
		List<Call> calls = new ArrayList<Call>();
		ExecutionContext innermostOfCall = null;
		// currentContext first, then the stack from the top (a Deque iterates from the last push)
		Iterator<ExecutionContext> stack = contextStack.iterator();
		for (ExecutionContext ctx = currentContext; ctx != null; ctx = stack.hasNext() ? stack.next() : null) {
			if (innermostOfCall == null)
				innermostOfCall = ctx;
			if (ctx.isFunctionContext() || ctx.isGlobal()) {
				calls.add(new Call(ctx.name, innermostOfCall.currentExpression));
				innermostOfCall = null;
			}
		}
		if (calls.isEmpty())
			calls.add(new Call(currentContext.name, null));
		return calls;
	}

	private void recordStatement() {
		checkInterrupt();
		if (resourceMonitor != null) 
			resourceMonitor.recordStatement();
	}

	/**
	 * Stops the running script (called from another thread, e.g. on Ctrl-C): it ends with a
	 * {@link TinyscriptInterruption} at its next statement, loop iteration or call. Without a
	 * running script, the next one is not affected.
	 */
	public void interrupt() {
		interruptRequested = true;
	}

	/**
	 * Ends the script with a {@link TinyscriptInterruption} if {@link #interrupt()} was called.
	 */
	protected void checkInterrupt() {
		if (interruptRequested) {
			interruptRequested = false;
			throw new TinyscriptInterruption();
		}
	}
	
	protected void recordObjectCreation(TSObject object) {
		if (resourceMonitor != null)
			resourceMonitor.recordObjectCreation(object);
	}
	
	protected void recordObjectSizeChange(TSObject object) {
		if (resourceMonitor != null)
			resourceMonitor.recordObjectSizeChange(object);
	}
	
	public void recordStringCreation(String str) {
		if (resourceMonitor != null)
			resourceMonitor.recordStringCreation(str);
	}

	/**
	 * Checks the object size limit before an object grows to {@code size} entries.
	 */
	public void checkObjectSize(int size) {
		if (resourceMonitor != null)
			resourceMonitor.checkObjectSize(size);
	}

	/**
	 * Checks the string length limit before a string of {@code length} characters is built.
	 */
	public void checkStringLength(long length) {
		if (resourceMonitor != null)
			resourceMonitor.checkStringLength(length);
	}

	public void recordOutput(int length) {
		if (resourceMonitor != null)
			resourceMonitor.recordOutput(length);
	}
	
	protected void checkMXCpuTimeAndMemory() {
		if (resourceMonitor != null)
			resourceMonitor.checkMXCpuTimeAndMemory();
	}
}
