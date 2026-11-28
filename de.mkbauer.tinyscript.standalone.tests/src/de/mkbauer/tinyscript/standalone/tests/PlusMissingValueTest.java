package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * + with a string and undefined or null is a TypeError (TODO.md, language review of 2026-11-28):
 * "v: " + undefined gave "v: undefined", a forgotten value that slipped through, as null /
 * undefined did in conditions. Numbers, booleans, objects and arrays keep converting; a missing
 * value is written on purpose with ?? or String(x) / ${x}.
 */
public class PlusMissingValueTest extends TinyscriptTranspilerTestBase {

    private String typeError(String code) {
        return assertSameFailure(TinyscriptTypeError.class, code).getMessage();
    }

    @Test
    public void testAMissingValueNextToAStringIsATypeError() {
        assertEquals("'+' joins a string with undefined (o.name is undefined): give a default with ??, e.g. o.name ?? \"\","
                + " or convert it on purpose with String(o.name)",
                typeError("const o = {};\nprint(\"name: \" + o.name);"));
        assertEquals("'+' joins a string with null (n is null): give a default with ??, e.g. n ?? \"\","
                + " or convert it on purpose with String(n)",
                typeError("const n = null;\nprint(n + \" items\");"));
        assertEquals("'+=' joins a string with undefined (u is undefined): give a default with ??, e.g. u ?? \"\","
                + " or convert it on purpose with String(u)",
                typeError("let s = \"a\";\nlet u;\ns += u;"));
        // Also in a callback, and for a property that is missing
        assertSameFailure(TinyscriptTypeError.class, "const people = [{ name: \"Ann\" }, {}];\nprint(people.map(p => \"Hi \" + p.name));");
    }

    @Test
    public void testLiteralsBeforeTheRun() {
        List<String> errors = reportedErrors("print(\"a\" + null);\nprint(undefined + \"b\");");
        assertEquals(2, errors.size(), errors.toString());
        assertEquals("1:7: '+' joins a string with null: write the text you mean", errors.get(0));
        assertEquals("2:7: '+' joins a string with undefined: write the text you mean", errors.get(1));
    }

    @Test
    public void testWhatStaysAllowed() {
        // Numbers, booleans, objects and arrays convert; a missing value on purpose with ??,
        // String(x) or a template string; print shows undefined and null
        String code = "const o = { n: 2 };\nlet u;\nconst nothing = null;\n"
                + "print(\"n = \" + o.n, \"ok: \" + true, \"o: \" + o, \"a: \" + [1, 2], 1 + \"x\");\n"
                + "print(\"name: \" + (o.name ?? \"none\"), \"u: \" + String(u), `nothing: ${nothing}`, u, nothing);\n"
                + "let s = \"\";\ns += 1;\ns += o.n;\nprint(s);";
        assertEquals(List.of(), reportedErrors(code));
        assertSameOutput("n = 2 ok: true o: {n: 2} a: [1, 2] 1x\nname: none u: undefined nothing: null undefined null\n12\n", code);
    }
}
