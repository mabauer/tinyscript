package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * An assignment is a statement, as i++; is (TODO.md, language review of 2026-11-28): x = …;,
 * o.p += …;, a[i] = …; on their own, not as a value inside an expression. Changing is always a
 * statement, an expression only gives a value.
 */
public class AssignmentStatementTest extends TinyscriptTranspilerTestBase {

    private static final String STATEMENT = "An assignment is a statement of its own (x = …;), not part of an expression";

    private static final String CONDITION = "'=' assigns a value: to compare, write ==;"
            + " to assign, write the assignment as a statement of its own before it";

    private static final String ARROW = "An assignment is a statement: an arrow function that assigns needs a block, x => { … }";

    private String onlyError(String code) {
        List<String> errors = reportedErrors(code);
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0);
    }

    @Test
    public void testAnAssignmentInAConditionIsAnError() {
        assertEquals("2:7: " + CONDITION, onlyError("let x = 1;\nif (x = 2) { print(x); }"));
        assertEquals("2:10: " + CONDITION, onlyError("let x = 1;\nwhile (x = 0) { }"));
        // Also in parentheses (until now the way to assign in a condition); reported at the "("
        assertEquals("2:5: " + CONDITION, onlyError("let y;\nif ((y = 3) > 2) { print(y); }"));
        assertEquals("2:7: " + STATEMENT, onlyError("let x = 1;\nif (x += 1) { }"));
    }

    @Test
    public void testAnAssignmentAsAValueIsAnError() {
        assertEquals("2:7: " + STATEMENT, onlyError("let a; let b;\na = b = 3;"));
        assertEquals("2:11: " + STATEMENT, onlyError("let b;\nlet a = b = 1;"));
        assertEquals("2:9: " + STATEMENT, onlyError("let x;\nprint(x = 1);"));
        assertEquals("2:25: " + STATEMENT, onlyError("let x;\nfunction g() { return x = 1; }"));
        assertEquals("2:19: " + STATEMENT, onlyError("let b = 0;\ntrue ? print(1) : (b = 1);"));
        assertEquals("2:5: " + STATEMENT, onlyError("let a = []; let i = 0;\na[i += 1] = 2;"));
    }

    @Test
    public void testAnArrowFunctionThatAssignsNeedsABlock() {
        assertEquals("2:25: " + ARROW, onlyError("let sum = 0;\n[1, 2].forEach(x => sum += x);"));
        assertEquals("2:27: " + ARROW, onlyError("let count = 1;\nconst reset = () => count = 0;"));
    }

    @Test
    public void testAssignmentsAsStatements() {
        String code = "let x = 1;\nconst o = { p: 1 };\nconst a = [5, 6];\nconst i = 0;\n"
                + "x = 2;\nx += 3;\nx <<= 1;\no.p *= 4;\na[i] -= 1;\na[i + 1] = 7;\n"
                + "let sum = 0;\n[1, 2].forEach(v => { sum += v; });\n"
                + "const add = (n = 1) => n + 1;\nconst [first, second] = a;\n"
                + "let y;\nif (x > 2) {\n    y = x;\n}\n"
                + "print(x, o.p, a, sum, add(), first, second, y);";
        assertEquals(List.of(), reportedErrors(code));
        assertSameOutput("10 4 [4, 7] 3 2 4 7 10\n", code);
    }
}
