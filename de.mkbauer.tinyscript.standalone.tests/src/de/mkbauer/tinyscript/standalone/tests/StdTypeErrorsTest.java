package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.mkbauer.tinyscript.TinyscriptSyntaxError;
import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * The std: modules report wrong arguments as programming errors, as the builtins do (TODO.md,
 * language review of 2026-11-28): a TypeError that catch does not get, with a message that names
 * the function (not its internals), reported at the call in the script; in both backends.
 */
public class StdTypeErrorsTest extends TinyscriptTranspilerTestBase {

    @TempDir
    Path dir;

    private static final String IMPORTS = "import sum, contains, reverse, min, max from \"std:array\";\n"
            + "import gcd, lcm from \"std:math\";\n"
            + "import isWhitespace, isDigit, words, integers, parse, findAll, blocks from \"std:string\";\n";

    // call ends the script with a TypeError with message, also inside try / catch, in both backends
    private void assertTypeError(String message, String call) throws IOException {
        assertTypeError(message, message, call);
    }

    // The same, where node's message is shorter (the messages of the backends differ, TODO.md phase 4)
    private void assertTypeError(String message, String nodeMessage, String call) throws IOException {
        Path main = Files.writeString(dir.resolve("main.tys"),
                IMPORTS + "try {\n    print(" + call + ");\n}\ncatch (e) {\n    print(\"caught\");\n}\n");
        TinyscriptTypeError e = assertThrows(TinyscriptTypeError.class, () -> runModule(main), call);
        assertEquals(message, e.getMessage(), call);
        // Reported at the call, not inside the module
        assertTrue(e.getNode().eResource().getURI().toString().endsWith("main.tys"), call + ": " + e.getNode().eResource().getURI());
        if (!nodeAvailable())
            return;
        NodeJsRunner.Result result = NodeJsRunner.execute(transpileModule(main), "");
        assertNotEquals(0, result.exitCode(), call + "\n" + result.stdout());
        assertFalse(result.stdout().contains("caught"), call + ": catch got the error in node");
        assertTrue(result.stderr().contains("TypeError: " + nodeMessage), call + "\n--- node stderr ---\n" + result.stderr());
    }

    @Test
    public void testStdArray() throws IOException {
        assertTypeError("sum needs numbers, not string", "sum([\"a\", \"b\"])");
        assertTypeError("sum needs numbers, not string", "sum([1, \"2\"])");
        assertTypeError("max: there are no elements", "max([])");
        assertTypeError("min: there are no elements", "min(new Set())");
        assertTypeError("min needs numbers or strings, all of one kind, not number and string", "min([1, \"a\"])");
        assertTypeError("max needs numbers or strings, all of one kind, not object", "max([[1], [2]])");
        // What the for loop cannot go through is its TypeError, with the call as the place
        String loop = "for needs an array, a string, a Map, a Set or a range";
        assertTypeError(loop + ", not number", loop, "sum(5)");
        assertTypeError(loop + ", not number", loop, "reverse(5)");
    }

    @Test
    public void testStdMath() throws IOException {
        assertTypeError("gcd needs two integers, not 1.5 and 2", "gcd(1.5, 2)");
        assertTypeError("gcd needs two integers, not a and 2", "gcd(\"a\", 2)");
        assertTypeError("lcm needs two integers, not 4 and undefined", "lcm(4, undefined)");
        // A missing argument is found when the module is loaded, as for a function of the script
        Path main = Files.writeString(dir.resolve("main.tys"), IMPORTS + "print(lcm(4));\n");
        assertEquals("lcm needs 2 arguments, not 1 in " + main + ":4:7",
                assertThrows(TinyscriptSyntaxError.class, () -> runModule(main)).getMessage());
    }

    @Test
    public void testStdString() throws IOException {
        assertTypeError("isDigit needs a character (a string), not number", "isDigit(5)");
        assertTypeError("isWhitespace needs a character (a string), not number", "isWhitespace(5)");
        assertTypeError("words: the text must be a string, not number", "words(5)");
        assertTypeError("integers: the text must be a string, not number", "integers(5)");
        assertTypeError("blocks: the text must be a string, not number", "blocks(5)");
        assertTypeError("parse: the format must be a string, not number", "parse(5, \"x\")");
        assertTypeError("parse: the text must be a string, not number", "parse(\"{:d}\", 5)");
        assertTypeError("findAll: the format must be a string, not undefined", "findAll(undefined, \"x\")");
        // The format is code, not data: a wrong one is a programming error
        assertTypeError("parse: a single } in \"a}\" (write }} for a brace)", "parse(\"a}\", \"a\")");
        assertTypeError("parse: the format is empty", "parse(\"\", \"\")");
        assertTypeError("findAll: {} needs text after it in \"{}\", to know where it ends", "findAll(\"{}\", \"x\")");
    }

    @Test
    public void testWhatStaysAllowed() throws IOException {
        // undefined and null are no characters (the end of a string), not an error
        Path main = Files.writeString(dir.resolve("ok.tys"), IMPORTS
                + "print(isDigit(undefined), isDigit(null), isWhitespace(\"abc\"[5]), isDigit(\"7\"), isWhitespace(\" \"));\n"
                + "print(sum([]), sum(range(4)), min(\"b\"), max([\"a\", \"c\"]), parse(\"{:d}\", \"x\"));");
        assertEquals("false false false true true\n0 6 b c null\n", runModule(main));
        assertSameOutputModule(main);
    }
}
