package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Template strings as in Javascript: `text ${expression} text`. The values are converted as
 * String(x) and print do (the one text form). No tagged templates. (TODO.md, language review of
 * 2026-11-28: with them, + no longer needs to convert.)
 */
public class TemplateStringTest extends TinyscriptTranspilerTestBase {

    @Test
    public void testValuesInText() {
        String code = "const name = \"Ada\";\nconst n = 3;\n"
                + "print(`Hello ${name}, you have ${n} new messages`);\n"
                + "print(`${n}`, `${n}${n + 1}`, `[${name.toUpperCase()}]`, ``, `no values`);";
        assertSameOutput("Hello Ada, you have 3 new messages\n3 34 [ADA]  no values\n", code);
    }

    @Test
    public void testTheTextFormOfValues() {
        // As String(x) and print: strings inside arrays and objects in quotes
        String code = "class P { constructor(x) { this.x = x; } }\nfunction add(a, b) { return a + b; }\n"
                + "print(`${[1, \"a\"]} ${{ x: 1 }} ${null} ${undefined} ${1.5} ${true} ${new P(2)} ${add} ${new Map([[1, 2]])}`);";
        assertSameOutput("[1, \"a\"] {x: 1} null undefined 1.5 true P {x: 2} [Function: add] Map {1 => 2}\n", code);
    }

    @Test
    public void testEscapesAndLines() {
        String code = "print(`a\\`b \\${x} \\\\ tab:\\t| \\u00e4`);\n"
                + "const two = `first\nsecond`;\nprint(two, two.length);";
        assertSameOutput("a`b ${x} \\ tab:\t| ä\nfirst\nsecond 12\n", code);
    }

    @Test
    public void testBracesAndTemplatesInsideValues() {
        String code = "const xs = [1, 2];\n"
                + "print(`${{ a: 1 }.a} ${xs.map(x => { return x * 2; })} ${`inner ${xs.length + 1}`} ${\"}\"} end`);";
        assertSameOutput("1 [2, 4] inner 3 } end\n", code);
    }

    @Test
    public void testBackticksInStringsAndComments() {
        String code = "const s = \"a`b\"; // a `comment`\n/* `another` */\nprint(s, `${s}`, '`');";
        assertSameOutput("a`b a`b `\n", code);
    }

    @Test
    public void testATemplateIsAString() {
        String code = "const t = `x`;\nprint(typeof t, t == \"x\", t.length, `${1}` + \"2\", [`a`, `b`].join(\"\"));";
        assertSameOutput("string true 1 12 ab\n", code);
        // The checks before the run know that a template is a string
        List<String> errors = reportedErrors("print(`a` - 1);");
        assertEquals(1, errors.size(), errors.toString());
        assertTrue(errors.get(0).contains("is a string"), errors.toString());
    }

    @Test
    public void testMistakes() {
        assertEquals(List.of("1:7: A template string needs a closing `"), reportedErrors("print(`abc);"));
        assertRejected("const x = 1;\nprint(`a ${x`);");
        assertRejected("print(`\\x41`);");
        assertRejected("function f(s) { return s; }\nprint(f`x`);");
    }
}
