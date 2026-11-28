package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * TypeError, a builtin next to Error: throw new TypeError("…") is a programming error, as a
 * TypeError of a builtin; catch does not get it (catch gets what is thrown with new Error).
 * The std: modules use it for wrong arguments; scripts can do the same.
 */
public class TypeErrorTest extends TinyscriptTranspilerTestBase {

    @Test
    public void testAThrownTypeErrorIsNotCaught() {
        String code = "function area(w, h) {\n"
                + "    if (typeof w != \"number\") {\n"
                + "        throw new TypeError(\"area needs numbers, not \" + typeof w);\n"
                + "    }\n"
                + "    return w * h;\n"
                + "}\n"
                + "print(area(2, 3));\n"
                + "try {\n"
                + "    print(area(\"2\", 3));\n"
                + "}\n"
                + "catch (e) {\n"
                + "    print(\"caught\");\n"
                + "}";
        assertEquals("area needs numbers, not string", assertSameFailure(TinyscriptTypeError.class, code).getMessage());
        assertEquals("TypeError", interpreterFailure(code).name());
    }

    @Test
    public void testTypeErrorObjects() {
        String code = "const e = new TypeError(\"bad\");\n"
                + "print(e, e.name, e.message, e instanceof TypeError, e instanceof Error, TypeError(\"x\").name);\n"
                + "print(new TypeError(), String(new TypeError(\"m\")), new Error(\"n\") instanceof TypeError);";
        assertSameOutput("TypeError: bad TypeError bad true true TypeError\nTypeError TypeError: m false\n", code);
    }

    @Test
    public void testTheMessageIsAString() {
        assertSameFailure(TinyscriptTypeError.class, "print(new TypeError(5));");
    }

    @Test
    public void testAnErrorNamedTypeErrorIsStillCaught() {
        // Only an object made by TypeError ends the script, not an Error with that name
        String code = "try {\n    const e = new Error(\"m\");\n    e.name = \"TypeError\";\n    throw e;\n}\ncatch (e) {\n    print(\"caught\", e);\n}";
        assertSameOutput("caught TypeError: m\n", code);
    }

    @Test
    public void testTypeErrorIsFrozen() {
        assertSameFailure(TinyscriptTypeError.class, "const t = TypeError;\nt.x = 1;");
        // Its objects still get properties of their own
        assertSameOutput("changed\n", "const e = new TypeError();\ne.message = \"changed\";\nprint(e.message);");
    }
}
