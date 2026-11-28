package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * Formats in template strings, a small part of Python's: ${value:[<|>][0][width][.digits][f|d]},
 * e.g. ${price:>10.2f}. f has a fixed number of digits after the point (as toFixed), d is an
 * integer; a width pads numbers on the left and other values on the right, unless < or > says
 * so; 0 pads numbers with zeros after the sign.
 */
public class TemplateFormatTest extends TinyscriptTranspilerTestBase {

    private String onlyError(String code) {
        List<String> errors = reportedErrors(code);
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0).replaceFirst("^\\d+:\\d+: ", "");
    }

    @Test
    public void testDigitsAfterThePoint() {
        String code = "const price = 1234.567, half = 2.5, pi = Math.PI, p = { price: 9.999 }, big = 1e21, minus = -0.001;\n"
                + "print(`Der Wert ist: ${price:.2f}`);\n"
                + "print(`${half:.0f} ${pi:f} ${p.price:.1f} ${big:.2f} ${minus:.2f} ${price:.10f}`);";
        assertSameOutput("Der Wert ist: 1234.57\n3 3.141593 10.0 1e+21 -0.00 1234.5670000000\n", code);
    }

    @Test
    public void testIntegers() {
        String code = "const n = 42, m = -7;\nprint(`${n:d} ${m:d} [${n:5d}] [${m:03d}]`);";
        assertSameOutput("42 -7 [   42] [-07]\n", code);
        assertEquals("The format d needs an integer, but x is 1.5",
                assertSameFailure(TinyscriptTypeError.class, "const x = 1.5;\nprint(`${x:d}`);").getMessage());
    }

    @Test
    public void testWidthAndAlignment() {
        String code = "const n = 42, s = \"ab\", price = 1234.567, long = \"abcdefgh\";\n"
                + "print(`[${n:5}] [${s:5}] [${s:>5}] [${n:<5}] [${price:>10.2f}] [${long:3}]`);\n"
                + "for (const [name, amount] : [[\"tea\", 3.5], [\"cake\", 12]]) {\n"
                + "    print(`${name:<6}${amount:>7.2f}`);\n"
                + "}";
        assertSameOutput("[   42] [ab   ] [   ab] [42   ] [   1234.57] [abcdefgh]\n"
                + "tea      3.50\ncake    12.00\n", code);
    }

    @Test
    public void testZeros() {
        String code = "const n = 42, m = -1.5;\nprint(`${n:05} ${m:08.2f} ${n:02}`);";
        assertSameOutput("00042 -0001.50 42\n", code);
    }

    @Test
    public void testFormatsNeedNumbers() {
        assertEquals("The format .2f needs a number, but name is a string",
                assertSameFailure(TinyscriptTypeError.class, "const name = \"x\";\nprint(`${name:.2f}`);").getMessage());
        assertEquals("The format 05 pads numbers with zeros, but name is a string",
                assertSameFailure(TinyscriptTypeError.class, "const name = \"x\";\nprint(`${name:05}`);").getMessage());
        assertSameFailure(TinyscriptTypeError.class, "let u;\nprint(`${u:.2f}`);");
    }

    @Test
    public void testUnknownFormats() {
        String message = "Unknown format %s in ${x:%s}: a format is [<|>][0][width][.digits][f|d], e.g. ${price:>10.2f}";
        assertEquals(String.format(message, ".2x", ".2x"), onlyError("const x = 1;\nprint(`${x:.2x}`);"));
        assertEquals(String.format(message, "", ""), onlyError("const x = 1;\nprint(`${x:}`);"));
        assertEquals("The format .2 needs f for digits after the point: .2f", onlyError("const x = 1;\nprint(`${x:.2}`);"));
        assertEquals("The format <05: 0 pads with zeros on the left, so it cannot go with <", onlyError("const x = 1;\nprint(`${x:<05}`);"));
        assertEquals("The format .101f: at most 100 digits after the point", onlyError("const x = 1;\nprint(`${x:.101f}`);"));
    }
}
