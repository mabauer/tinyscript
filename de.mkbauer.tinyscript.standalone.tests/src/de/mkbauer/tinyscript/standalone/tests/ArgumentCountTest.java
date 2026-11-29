package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.mkbauer.tinyscript.TinyscriptSyntaxError;
import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * Too few arguments (TODO.md, the number of arguments, 2026-11-29): a parameter without a
 * default that gets no argument is a TypeError, not undefined that fails later in the body (or
 * not at all). Before the run where the function is known (also an imported one), otherwise at
 * the call. A parameter that may be left out has a default (b = undefined). Callbacks of
 * builtins get their arguments as in Javascript (map: item, index, array), so a callback that
 * wants more fails too. Builtins report a missing argument as a TypeError in the same words.
 */
public class ArgumentCountTest extends TinyscriptTranspilerTestBase {

    @TempDir
    Path dir;

    private Path write(String name, String code) throws IOException {
        return Files.writeString(dir.resolve(name), code);
    }

    private String onlyError(String code) {
        List<String> errors = reportedErrors(code);
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0).replaceFirst("^\\d+:\\d+: ", "");
    }

    private String typeError(String code) {
        return assertSameFailure(TinyscriptTypeError.class, code).getMessage();
    }

    @Test
    public void testTooFewBeforeTheRun() {
        assertEquals("area needs 2 arguments, not 1", onlyError("function area(w, h) { return w * h; }\nprint(area(2));"));
        assertEquals("f needs 1 argument, not 0", onlyError("const f = (x) => x;\nprint(f());"));
        assertEquals("new P needs 2 arguments, not 1",
                onlyError("class P { constructor(x, y) { this.x = x; this.y = y; } }\nprint(new P(1));"));
        // A default may be left out, a rest parameter is never needed
        assertEquals(List.of(), reportedErrors("function f(a, b = 1, ...rest) { return a + b; }\nprint(f(1), f(1, 2, 3));"));
        // A pattern is a parameter without a default
        assertEquals("f needs 1 argument, not 0", onlyError("function f([a, b]) { return a; }\nprint(f());"));
    }

    @Test
    public void testTooFewAtTheCall() {
        // A function only known at run time: a method, a callback, a function in a let
        assertEquals("len needs 1 argument, not 0",
                typeError("class P { len(a) { return a; } }\nconst p = new P();\nprint(p.len());"));
        assertEquals("f needs 1 argument, not 0", typeError("const o = { f(a) { return a; } };\nprint(o.f());"));
        assertEquals("g needs 2 arguments, not 1", typeError("let g = (a, b) => a;\nprint(g(1));"));
        assertEquals("add needs 2 arguments, not 1",
                typeError("function apply(f) { return f(1); }\nfunction add(a, b) { return a + b; }\nprint(apply(add));"));
        assertEquals("The function needs 2 arguments, not 1",
                typeError("function apply(f) { return f(1); }\nprint(apply((a, b) => a));"));
        // An arrow function as a property, called as a method: node checks arrow functions at
        // plain calls (they have no arguments of their own), not at o.f() (a method written with
        // function or the shorthand checks itself)
        assertKnownGap(TinyscriptTypeError.class, "const o = { f: (a) => a };\nprint(o.f());");
        assertEquals("f needs 1 argument, not 0", typeError("const o = { f(a) { return a; } };\nconst g = o.f;\nprint(g());"));
        // Through call and apply
        assertSameFailure(TinyscriptTypeError.class, "function f(a) { return a; }\nconst g = f;\nprint(g.call(null));");
    }

    @Test
    public void testExplicitUndefinedIsAnArgument() {
        String code = "function f(a, b) { return b; }\nlet h = f;\nprint(f(1, undefined), h(1, undefined), [undefined].map((x) => x));";
        assertSameOutput("undefined undefined [undefined]\n", code);
    }

    @Test
    public void testCallbacksOfBuiltins() {
        // map gives (item, index, array): a callback may use fewer, not more
        String code = "const xs = [1, 2];\n"
                + "print(xs.map((x) => x * 2), xs.map((x, i, a) => a.length + i), xs.filter((x, i) => i == 0),"
                + " xs.reduce((sum, x, i, a) => sum + x, 0), [1, 2].sort((a, b) => b - a));\n"
                + "new Map([[1, 2]]).forEach((v, k, m) => print(v, k));\nnew Set([3]).forEach((v, w, s) => print(v, w));\n"
                + "range(2).forEach((i, n, r) => print(i));\nprint(range(2).map((i, n, r) => i));";
        assertSameOutput("[2, 4] [2, 3] [1] 3 [2, 1]\n2 1\n3 3\n0\n1\n[0, 1]\n", code);
        assertEquals("The function needs 4 arguments, not 3", typeError("print([1].map((x, i, a, extra) => x));"));
        assertSameFailure(TinyscriptTypeError.class, "print([1].filter((x, i, a, extra) => true));");
        assertSameFailure(TinyscriptTypeError.class, "print([1, 2].sort((a, b, c) => a - b));");
        assertSameFailure(TinyscriptTypeError.class, "print([1].reduce((s, x, i, a, more) => s, 0));");
        assertSameFailure(TinyscriptTypeError.class, "new Map([[1, 2]]).forEach((v, k, m, more) => print(v));");
        assertSameFailure(TinyscriptTypeError.class, "range(2).forEach((i, n, r, more) => print(i));");
        // Builtins as callbacks keep their optional arguments
        assertSameOutput("[1, 2] 12\n", "function apply(f) { return f(\"12\"); }\nprint([\"1\", \"2\"].map(Number), apply(parseInt));");
    }

    @Test
    public void testBuiltinsInTheSameWords() {
        assertEquals("startsWith() needs at least 1 argument, not 0", typeError("const s = \"abc\";\nprint(s.startsWith());"));
        assertSameFailure(TinyscriptTypeError.class, "const a = [1];\na.push();");
        assertSameFailure(TinyscriptTypeError.class, "const sqrt = Math.sqrt;\nsqrt();");
    }

    @Test
    public void testImportedFunctions() throws IOException {
        write("geometry.tys", "export function area(w, h) { return w * h; }\nexport const square = (s) => s * s;\n"
                + "export class Box { constructor(w) { this.w = w; } }\nexport function f(a, b = 1) { return a + b; }\n");
        Path few = write("few.tys", "import area from \"./geometry\";\nprint(\"before\");\nprint(area(2));\n");
        TinyscriptSyntaxError e = assertThrows(TinyscriptSyntaxError.class, () -> runModule(few));
        assertEquals("area needs 2 arguments, not 1 in " + few + ":3:7", e.getMessage());
        e = assertThrows(TinyscriptSyntaxError.class, () -> transpileModule(few));
        assertEquals("area needs 2 arguments, not 1 in " + few + ":3:7", e.getMessage());
        Path many = write("many.tys", "import square, Box from \"./geometry\";\nprint(square(1, 2), new Box(1, 2));\n");
        e = assertThrows(TinyscriptSyntaxError.class, () -> runModule(many));
        assertEquals("square takes 1 argument, not 2 in " + many + ":2:7", e.getMessage());
        Path box = write("box.tys", "import Box from \"./geometry\";\nprint(new Box());\n");
        e = assertThrows(TinyscriptSyntaxError.class, () -> transpileModule(box));
        assertEquals("new Box needs 1 argument, not 0 in " + box + ":2:7", e.getMessage());
        // Through a namespace too
        Path namespace = write("namespace.tys", "import * as geo from \"./geometry\";\nprint(geo.area(1));\n");
        e = assertThrows(TinyscriptSyntaxError.class, () -> runModule(namespace));
        assertEquals("area needs 2 arguments, not 1 in " + namespace + ":2:7", e.getMessage());
        Path fine = write("fine.tys", "import area, f from \"./geometry\";\nprint(area(2, 3), f(1), f(1, 2));\n");
        assertSameOutputModule(fine);
    }
}
