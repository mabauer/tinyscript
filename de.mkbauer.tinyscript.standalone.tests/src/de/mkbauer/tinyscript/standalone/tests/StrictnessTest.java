package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.TinyscriptRuntimeException;
import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * tinyscript is deliberately stricter than Javascript: no silent conversions
 * (see "Design decisions" in the README).
 */
public class StrictnessTest extends TinyscriptTranspilerTestBase {

    // =========================================================================
    // Operators only with matching types
    // =========================================================================

    @Test
    public void testArithmeticNeedsNumbers() {
        // With literals, these are errors before the run (LiteralChecksTest)
        assertSameFailure("const s = \"a\"; print(1 - s);");
        assertSameFailure("const t = true; print(1 * t);");
        assertSameFailure("const s = \"a\"; print(s * 2);");
        assertSameFailure("let u; print(u / 2);");
        assertSameFailure("const n = null; print(n % 2);");
    }

    @Test
    public void testArithmeticWithNaNStaysNaN() {
        String code = "let nan = 0 / 0; print(nan - 1); print(nan * 2); print(-nan); print(-(-3));";
        assertSameOutput("NaN\nNaN\nNaN\n3\n", code);
    }

    @Test
    public void testPlusNeedsMatchingTypes() {
        assertSameFailure("const t = true; print(1 + t);");
        assertSameFailure("const n = null; print(1 + n);");
        assertSameFailure("let u; print(u + 1);");
        assertSameFailure("const o = {}; print(o + 1);");
        String code = "let u; print(1 + 2); print(\"a\" + 1); print(1 + \"a\"); print(\"x\" + true); print(`x${u}`);";
        assertSameOutput("3\na1\n1a\nxtrue\nxundefined\n", code);
        // A string and undefined or null: a forgotten value (PlusMissingValueTest)
        assertSameFailure("let u; print(\"x\" + u);");
        assertSameFailure("const n = null; print(n + \"x\");");
    }

    @Test
    public void testUnaryMinusNeedsANumber() {
        TinyscriptRuntimeException e = assertSameFailure(TinyscriptTypeError.class, "const s = \"a\";\nprint(-s);");
        assertTrue(e.getMessage().contains("'-' needs a number, but s is a string"), e.getMessage());
    }

    // =========================================================================
    // undefined / null and string conversion as in Javascript
    // =========================================================================

    @Test
    public void testUndefinedAndNullAreSpelledLikeJavascript() {
        String code = "let u; print(u); print(null); print(String(u) + String(null));";
        assertSameOutput("undefined\nnull\nundefinednull\n", code);
    }

    @Test
    public void testStringConversionUsesAUserDefinedToString() {
        String code = "let o = { toString: function () { return \"O\"; } };\nprint(\"x\" + o); print(o + \"y\"); print(String(o));";
        assertSameOutput("xO\nOy\nO\n", code);
    }

    // =========================================================================
    // Reading characters of a string
    // =========================================================================

    @Test
    public void testStringsCanBeIndexed() {
        String code = "let s = \"abc\"; print(s[1]); print(s[0] + s[2]); print(s[3] == null); print(s[-1] == null);";
        assertSameOutput("b\nac\ntrue\ntrue\n", code);
    }

    @Test
    public void testStringsCannotBeChanged() {
        assertSameFailure("let s = \"abc\"; s[1] = \"x\";");
        assertSameFailure("let s = \"abc\"; s.x = 1;");
    }

    // =========================================================================
    // Builtins do not convert silently
    // =========================================================================

    @Test
    public void testBuiltinsNeedArgumentsOfTheRightType() {
        assertSameFailure("const s = \"4\"; print(Math.sqrt(s));");
        assertSameFailure("const s = \"3\"; print(Math.max(s, 1));");
        assertSameFailure("let u; print(Math.abs(u));");
        assertSameFailure("print(\"abc\".charAt(\"1\"));");
        assertSameFailure("print(\"abc\".substring(1.5));");
    }

    // =========================================================================
    // Conditions: a boolean, null / undefined (false) or an object (true)
    // =========================================================================

    @Test
    public void testConditionsAcceptOnlyBooleans() {
        // Since the language review of 2026-11-28 (BooleanConditionsTest): null / undefined and
        // objects are no conditions either; compare them with null
        String code = "function t(x) { if (x) { return \"t\"; } else { return \"f\"; } }\n"
                + "let node = { next: null };\n"
                + "print(t(true) + t(false));\n"
                + "let n = 0; while (node != null) { n = n + 1; node = node.next; } print(n);";
        assertSameOutput("tf\n1\n", code);
        assertSameFailure(TinyscriptTypeError.class, "function t(x) { if (x) { return 1; } return 0; }\nprint(t(null));");
        assertSameFailure(TinyscriptTypeError.class, "function t(x) { if (x) { return 1; } return 0; }\nprint(t({}));");
        assertSameFailure(TinyscriptTypeError.class, "let node = { next: null };\nwhile (node) { node = node.next; }");
        assertSameFailure(TinyscriptTypeError.class, "const o = {};\nprint(o && false);");
    }

    @Test
    public void testNumbersAndStringsAreNoConditions() {
        // With literals, these are errors before the run (LiteralChecksTest)
        assertSameFailure("const one = 1; if (one) { print(1); }");
        assertSameFailure("const empty = \"\"; if (empty) { print(1); }");
        assertSameFailure("let a = [1]; while (a.length) { a.pop(); }");
        assertSameFailure("const zero = 0; print(!zero);");
        assertSameFailure("const one = 1; print(true && one);");
        assertSameFailure("const a = \"a\"; print(a || true);");
        assertSameFailure("const one = 1; assert(one);");
        assertSameFailure("print([1, 2].filter(x => x - 1).length);");
        TinyscriptRuntimeException e = assertSameFailure(TinyscriptTypeError.class, "let count = 0;\nif (count) { print(1); }");
        assertTrue(e.getMessage().contains("The condition count is a number, not a boolean"), e.getMessage());
        assertEquals(2, e.getAffectedLine());
    }

    @Test
    public void testLogicalOperatorsShortCircuit() {
        // The right operand is not evaluated, so it is not checked either (as a literal, 1 or "x"
        // would be a compile-time error, see ErrorMessagesTest)
        assertSameOutput("false\ntrue\n", "const one = 1; const x = \"x\"; print(false && one); print(true || x);");
    }
}
