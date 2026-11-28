package de.mkbauer.tinyscript.interpreter;

public class TSPropertyDescriptor {
	
	private static final boolean DEFAULT_CONFIGURABLE = true;
	private static final boolean DEFAULT_WRITABLE = true;
	private static final boolean DEFAULT_ENUMERABLE = true;
	
	private boolean configurable;
	
	private boolean writable;
	
	private boolean enumerable;
	
	private TSValue value;
	
	public TSPropertyDescriptor() {
		initialize();
		this.value = TSValue.UNDEFINED;
	}
	
	public TSPropertyDescriptor(TSValue value) {
		initialize();
		this.value = value;
	}
	
	protected void initialize() {
		this.configurable = DEFAULT_CONFIGURABLE;
		this.writable = DEFAULT_WRITABLE;
		this.enumerable = DEFAULT_ENUMERABLE;
	}
	
	public boolean isConfigurable() {
		return configurable;
	}

	public void setConfigurable(boolean configurable) {
		this.configurable = configurable;
	}

	public boolean isWritable() {
		return writable;
	}

	public void setWritable(boolean writable) {
		this.writable = writable;
	}

	public boolean isEnumerable() {
		return enumerable;
	}

	public void setEnumerable(boolean enumerable) {
		this.enumerable = enumerable;
	}

	public TSValue getValue() {
		return value;
	}

	public void setValue(TSValue value) {
		this.value = value;
	}

	// In Javascript's order: value, writable, enumerable, configurable
	public TSObject toObject(TinyscriptEngine engine) {
		TSObject propertyDescObject = new TSObject(engine, engine.getDefaultPrototype());
		propertyDescObject.put("value", getValue());
		propertyDescObject.put("writable", TSValue.of(isWritable()));
		propertyDescObject.put("enumerable", TSValue.of(isEnumerable()));
		propertyDescObject.put("configurable", TSValue.of(isConfigurable()));
		return propertyDescObject;
	}

	/**
	 * The property that Object.defineProperty(o, key, descriptor) defines, where existing is the
	 * own property o already has (or null). As in Javascript, an attribute left out of the
	 * descriptor is false for a new property and stays as it is for an existing one. There are no
	 * getters and setters (as in classes and object literals): get / set is a TypeError.
	 */
	public static TSPropertyDescriptor fromObject(TSObject propertyDescObject, TSPropertyDescriptor existing) {
		if (propertyDescObject.contains("get") || propertyDescObject.contains("set"))
			throw new TinyscriptTypeError("Object.defineProperty has no getters and setters (as classes and object literals): write a method");
		TSPropertyDescriptor propertyDescriptor = new TSPropertyDescriptor();
		propertyDescriptor.setWritable(attribute(propertyDescObject, "writable", existing != null && existing.isWritable()));
		propertyDescriptor.setEnumerable(attribute(propertyDescObject, "enumerable", existing != null && existing.isEnumerable()));
		propertyDescriptor.setConfigurable(attribute(propertyDescObject, "configurable", existing != null && existing.isConfigurable()));
		propertyDescriptor.setValue(propertyDescObject.contains("value") ? propertyDescObject.get("value")
				: existing != null ? existing.getValue() : TSValue.UNDEFINED);
		return propertyDescriptor;
	}

	private static boolean attribute(TSObject propertyDescObject, String name, boolean otherwise) {
		return propertyDescObject.contains(name) ? propertyDescObject.get(name).asBoolean() : otherwise;
	}
	
	public String toString() {
		return "{ value: " + value.asString() + " }";
	}

}
