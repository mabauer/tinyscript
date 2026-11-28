package de.mkbauer.tinyscript.runtime.error;

import de.mkbauer.tinyscript.interpreter.BuiltinConstructor;
import de.mkbauer.tinyscript.interpreter.TinyscriptEngine;
import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;
import de.mkbauer.tinyscript.interpreter.TSObject;
import de.mkbauer.tinyscript.interpreter.TSString;
import de.mkbauer.tinyscript.interpreter.TSValue;

/**
 * Error(message), for throw new Error("..."): an object with a message, as in Javascript
 * (without the stack). TypeError(message) is the same with another name; its prototype inherits
 * from Error.prototype, and throw of one is a programming error that catch does not get.
 */
public class ErrorConstructor extends BuiltinConstructor {

	public static final String NAME = "Error";

	public static final String TYPE_ERROR = "TypeError";

	private final String name;

	public ErrorConstructor(TinyscriptEngine engine) {
		super(engine);
		name = NAME;
		setMaxArgs(1);
		TSObject errorPrototype = getPrototypeProperty().asObject();
		errorPrototype.defineDefaultProperty("constructor", this);
		errorPrototype.defineDefaultProperty("name", NAME);
		errorPrototype.defineDefaultProperty("message", "");
		errorPrototype.defineBuiltinMethod("toString", (self, args) -> TSValue.of(self.toString()), 0);
	}

	/**
	 * A kind of error with its own name (TypeError) whose prototype inherits from that of error.
	 */
	public ErrorConstructor(TinyscriptEngine engine, String name, ErrorConstructor error) {
		super(engine);
		this.name = name;
		setMaxArgs(1);
		// As in Javascript, TypeError inherits the members of Error
		setPrototype(error);
		TSObject prototype = getPrototypeProperty().asObject();
		prototype.setPrototype(error.getPrototypeProperty().asObject());
		prototype.defineDefaultProperty("name", name);
		prototype.defineDefaultProperty("message", "");
	}

	@Override
	public String getName() {
		return name;
	}

	/**
	 * Whether value was made by this constructor (or inherits from its prototype).
	 */
	public boolean isInstance(TSValue value) {
		TSObject prototype = getPrototypeProperty().asObject();
		for (TSObject p = value instanceof TSObject object ? object.getPrototype() : null; p != null; p = p.getPrototype()) {
			if (p == prototype)
				return true;
		}
		return false;
	}

	@Override
	public int getLength() {
		return 0;
	}

	@Override
	public TSObject createObject() {
		return new ErrorObject(engine, getPrototypeProperty().asObject());
	}

	// new Error(message); like Javascript, Error(message) without new works the same
	@Override
	public TSValue apply(TSObject self, TSValue[] args) {
		ErrorObject error = self instanceof ErrorObject e ? e : (ErrorObject) createObject();
		if (args.length > 0 && args[0] != TSValue.UNDEFINED) {
			if (!(args[0] instanceof TSString message))
				throw new TinyscriptTypeError(name + "() needs a string as message, not " + args[0].typeOf());
			error.defineDefaultProperty("message", message.value());
		}
		return error;
	}

}
