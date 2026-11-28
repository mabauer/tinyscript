package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * Conditions accept only booleans (TODO.md, language review of 2026-11-28; reverses the decision
 * of 2026-11-22): if, while, assert, !, && / ||, ? : and the results of the callbacks of filter,
 * some, every, find … are true or false. null / undefined (false) and objects (true) let a
 * forgotten value through, e.g. a callback without return.
 */
public class BooleanConditionsTest extends TinyscriptTranspilerTestBase {

    private String onlyError(String code) {
        List<String> errors = reportedErrors(code);
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0).replaceFirst("^\\d+:\\d+: ", "");
    }

    private String typeError(String code) {
        return assertSameFailure(TinyscriptTypeError.class, code).getMessage();
    }

    @Test
    public void testNullUndefinedAndObjectsAreNoConditions() {
        assertEquals("The condition node is null, not a boolean: compare it, e.g. node != null",
                typeError("let node = null;\nwhile (node) { }"));
        assertEquals("The condition o.child is undefined, not a boolean: compare it, e.g. o.child != null",
                typeError("const o = {};\nif (o.child) { print(1); }"));
        assertEquals("The condition o is an object, not a boolean: compare it, e.g. o != null",
                typeError("const o = {};\nif (o) { print(1); }"));
        assertEquals("The condition items is an array, not a boolean: compare it, e.g. items != null",
                typeError("const items = [];\nprint(!items);"));
        assertEquals("The condition f is a function, not a boolean: compare it, e.g. f != null",
                typeError("const f = x => x;\nassert f;"));
        assertEquals("The condition left is an object, not a boolean: compare it, e.g. left != null",
                typeError("const left = {};\nconst right = {};\nconst node = left || right;"));
        assertEquals("The condition c is null, not a boolean: compare it, e.g. c != null",
                typeError("const c = null;\nprint(c ? 1 : 2);"));
    }

    @Test
    public void testACallbackWithoutReturn() {
        assertEquals("The callback of filter must return a boolean, not undefined (a block body needs return)",
                typeError("print([1, 2, 3].filter(x => { x > 1; }));"));
        assertEquals("The callback of some must return a boolean, not an object",
                typeError("const nodes = [{ child: {} }];\nprint(nodes.some(n => n.child));"));
        assertEquals("The callback of find must return a boolean, not null",
                typeError("print([1].find(x => null));"));
    }

    @Test
    public void testLiteralsThatCanNeverBeConditions() {
        assertEquals("The condition null is null, not a boolean", onlyError("if (null) { }"));
        assertEquals("The condition undefined is undefined, not a boolean", onlyError("while (undefined) { }"));
        assertEquals("The condition {} is an object, not a boolean", onlyError("print(!{});"));
        assertEquals("The condition [] is an array, not a boolean", onlyError("assert [];"));
        assertEquals("The condition new Map() is an object, not a boolean", onlyError("print(new Map() ? 1 : 2);"));
        // The Javascript idioms with && and || keep their own messages
        assertEquals("'||' gives true or false, not one of its operands: for a default value use ?? (e.g. options ?? {})",
                onlyError("let options;\nconst cfg = options || {};"));
    }

    @Test
    public void testBooleansAndComparisons() {
        String code = "let node = { value: 1, next: { value: 2, next: null } };\nlet sum = 0;\n"
                + "while (node != null) {\n    sum += node.value;\n    node = node.next;\n}\n"
                + "const o = {};\nconst done = false;\n"
                + "print(sum, o.child == null, !done, done || sum > 2, o != null && sum == 3, sum > 2 ? \"yes\" : \"no\");\n"
                + "print([1, 2, 3].filter(x => x > 1), [{ child: 1 }, {}].filter(n => n.child != null).length);\n"
                + "assert Array.isArray([]) && !(o instanceof Array);";
        assertEquals(List.of(), reportedErrors(code));
        assertSameOutput("3 true true true true yes\n[2, 3] 1\n", code);
    }
}
