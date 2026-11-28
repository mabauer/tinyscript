package de.mkbauer.tinyscript;

public class TinyscriptSyntaxError extends TinyscriptRuntimeException {
	
	private String filename = null;
	
	private int line = 0;

	private int column = 0;

	// The text of the file with the error, where it is not the one of the node (an imported module)
	private String source = null;
	
	public TinyscriptSyntaxError(String message) {
		super(message);
	}
	
	public TinyscriptSyntaxError(String message, String filename, int line) {
		this(message, filename, line, 0);
	}

	public TinyscriptSyntaxError(String message, String filename, int line, int column) {
		super(message);
		this.filename = filename;
		this.line = line;
		this.column = column;
	}

	/**
	 * An error in the file {@code filename} with the text {@code source}, e.g. an imported module:
	 * the excerpt shows its line, also when the error is reported at the import.
	 */
	public TinyscriptSyntaxError(String message, String filename, int line, int column, String source) {
		this(message, filename, line, column);
		this.source = source;
	}

	/**
	 * The text of the file with the error, or null if it is the one of the node.
	 */
	public String getSource() {
		return source;
	}

	public int getAffectedColumn() {
		return column;
	}
	
	@Override
	public String getAffectedFilename() {
		return filename;
	}
	
	@Override
	public int getAffectedLine() {
		return line;
	}
	
	@Override
	public String getLocation() {
		String result = " at (";
		if (filename != null) {
			result = result + filename;
		}
		else {
			result = result + "?";
		}
		result = result + ":" + line + (column > 0 ? ":" + column : "") + ")";
		return result;
	}
	

}
