package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * Template strings: `Hello ${name}, ${point.x}`. A ${…} holds a name or a path (a.b.c, this.x),
 * not any expression; the values are converted as String(x) and print do (the one text form).
 * No tagged templates.
 */
public class TemplateStringTest extends TinyscriptTranspilerTestBase {

    private String onlyError(String code) {
        List<String> errors = reportedErrors(code);
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0).replaceFirst("^\\d+:\\d+: ", "");
    }

    @Test
    public void testNamesAndPaths() {
        String code = "const name = \"Ada\";\nconst n = 3;\nconst p = { x: 1, inner: { y: 2 } };\n"
                + "print(`Hello ${name}, you have ${n} new messages`);\n"
                + "print(`${n}`, `${n}${n}`, `(${p.x}, ${p.inner.y})`, `${name.length}`, `${ name }`, ``, `no values`);\n"
                + "class Point { constructor(x) { this.x = x; } describe() { return `Point at ${this.x}`; } }\n"
                + "print(new Point(5).describe());";
        assertSameOutput("Hello Ada, you have 3 new messages\n3 33 (1, 2) 3 Ada  no values\nPoint at 5\n", code);
    }

    @Test
    public void testTheTextFormOfValues() {
        // As String(x) and print: strings inside arrays and objects in quotes
        String code = "class P { constructor(x) { this.x = x; } }\nfunction add(a, b) { return a + b; }\n"
                + "const a = [1, \"a\"], o = { x: 1 }, nothing = null, missing = undefined, half = 1.5, yes = true;\n"
                + "const p = new P(2), m = new Map([[1, 2]]);\n"
                + "print(`${a} ${o} ${nothing} ${missing} ${half} ${yes} ${p} ${add} ${m} ${o.y}`);";
        assertSameOutput("[1, \"a\"] {x: 1} null undefined 1.5 true P {x: 2} [Function: add] Map {1 => 2} undefined\n", code);
    }

    @Test
    public void testEscapesAndLines() {
        String code = "print(`a\\`b \\${x} \\\\ tab:\\t| \\u00e4 $5 {braces}`);\n"
                + "const two = `first\nsecond`;\nprint(two, two.length);";
        assertSameOutput("a`b ${x} \\ tab:\t| ä $5 {braces}\nfirst\nsecond 12\n", code);
    }

    @Test
    public void testNamesThatTheGeneratorRenames() {
        // A name that hides another one in a block, and one that only Javascript reserves
        String code = "const x = 1;\n{\n    const x = 2;\n    print(`inner ${x}`);\n}\nprint(`outer ${x}`);\n"
                + "const yield = 3;\nprint(`${yield}`);";
        assertSameOutput("inner 2\nouter 1\n3\n", code);
    }

    @Test
    public void testBackticksInStringsAndComments() {
        String code = "const s = \"a`b\"; // a `comment`\n/* `another` */\nprint(s, `${s}`, '`');";
        assertSameOutput("a`b a`b `\n", code);
    }

    @Test
    public void testATemplateIsAString() {
        String code = "const one = 1;\nconst t = `x`;\nprint(typeof t, t == \"x\", t.length, `${one}` + \"2\", [`a`, `b`].join(\"\"));";
        assertSameOutput("string true 1 12 ab\n", code);
        // The checks before the run know that a template is a string
        assertTrue(onlyError("print(`a` - 1);").contains("is a string"));
    }

    @Test
    public void testOnlyNamesAndPaths() {
        String expression = "${…} takes a name or a path (count, point.x, this.name), not %s: compute the value first, e.g. const value = …;";
        assertEquals(String.format(expression, "a + 1"), onlyError("const a = 1;\nprint(`${a + 1}`);"));
        assertEquals(String.format(expression, "f()"), onlyError("function f() { return 1; }\nprint(`${f()}`);"));
        assertEquals(String.format(expression, "xs[0]"), onlyError("const xs = [1];\nprint(`${xs[0]}`);"));
        assertEquals(String.format(expression, "nothing"), onlyError("print(`${}`);"));
        // A template inside ends the template at its backtick
        assertEquals(1, reportedErrors("const x = 1;\nprint(`a ${`b`}`);").size() > 0 ? 1 : 0);
        assertEquals("A ${ in a template string needs a closing }", onlyError("const x = 1;\nprint(`a ${x`);"));
    }

    @Test
    public void testNamesAreChecked() {
        assertEquals("Unknown name 'nme' in ${nme}", onlyError("const name = 1;\nprint(`${nme}`);"));
        assertEquals("Unknown name 'pt' in ${pt.x}", onlyError("print(`${pt.x}`);"));
        assertEquals("'this' is undefined outside a function (an arrow function takes 'this' from where it is written)",
                onlyError("print(`${this.x}`);"));
        // As o.x: a property of null is a TypeError, of a number too (numbers have no properties)
        assertSameFailure(TinyscriptTypeError.class, "const o = { a: null };\nprint(`${o.a.b}`);");
        assertSameFailure(TinyscriptTypeError.class, "const n = 5;\nprint(`${n.x}`);");
    }

    @Test
    public void testMistakes() {
        assertEquals("A template string needs a closing `", onlyError("print(`abc);"));
        assertRejected("print(`\\x41`);");
        assertEquals("Tagged templates (f`…`) are not supported: call the function with a template string, f(`…`)",
                onlyError("function f(s) { return s; }\nprint(f`x`);"));
    }
}
